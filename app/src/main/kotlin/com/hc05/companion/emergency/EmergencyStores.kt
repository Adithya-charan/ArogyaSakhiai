package com.hc05.companion.emergency

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

/*
 * Emergency records and contacts, in two small text files in the app's private folder. They are kept out of the Room
 * database on purpose: no schema change, so nothing that is already on a worker's phone has to migrate.
 */

private fun clean(field: String) = field.replace(Regex("""[\t\r\n]+"""), " ").trim()

/** How an attempt to tell someone went, as far as this phone can know. There is deliberately no "delivered". */
enum class AttemptOutcome {
    /** The dialer or the SMS app opened. What happened in it is unknown. */
    APP_OPENED,
    /** Android could not open a dialer or an SMS app at all. */
    COULD_NOT_OPEN,
    /** The worker said the call connected, or that they pressed send. */
    WORKER_SAYS_DONE,
    /** The worker said the call did not connect, or the message did not go. */
    WORKER_SAYS_FAILED,
    /** A referral was put in the queue for a paired phone. It goes at the next sync, not now. */
    QUEUED_FOR_SYNC,
}

enum class AttemptKind { CALL, SMS, PAIRED_PHONE }

/** [target] is a role such as "108" or "ANM", never a person's name or private number. [ref] is a referral id for [AttemptKind.PAIRED_PHONE]. */
data class EmergencyAttempt(val at: Long, val kind: AttemptKind, val target: String, val outcome: AttemptOutcome, val ref: String = "")

data class EmergencyEvent(
    val id: String,
    val createdAt: Long,
    val source: String,
    val sections: List<String>,
    val phoneLink: PhoneLink,
    val attempts: List<EmergencyAttempt>,
) {
    /** True only if the worker themselves said a call connected or a message was sent. */
    val someoneTold: Boolean get() = attempts.any { it.outcome == AttemptOutcome.WORKER_SAYS_DONE }
    val queuedForSync: EmergencyAttempt? get() = attempts.lastOrNull { it.outcome == AttemptOutcome.QUEUED_FOR_SYNC }
}

/** The newest call or message that was started and that the worker has not yet said anything about. */
fun EmergencyEvent.awaitingAnswer(): EmergencyAttempt? = attempts.withIndex().lastOrNull { (i, a) ->
    a.outcome == AttemptOutcome.APP_OPENED && attempts.drop(i + 1).none { it.kind == a.kind && it.target == a.target }
}?.value

/**
 * Append-only log. Each line is flushed to disk before the call returns, so a record survives the app being killed,
 * and a line that was cut off by a power failure is skipped without affecting the others.
 */
class EmergencyEventStore(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val state = MutableStateFlow(read())
    /** Newest first. */
    val events: StateFlow<List<EmergencyEvent>> = state.asStateFlow()

    fun get(id: String): EmergencyEvent? = state.value.firstOrNull { it.id == id }

    /**
     * A reference number that no saved emergency already has. The numbers are short enough to read out, so they can
     * repeat, and [begin] would take a repeated one for the earlier emergency: nothing saved, and its calls shown as made.
     */
    fun newId(candidate: () -> String = EmergencyMessage::newEventId): String =
        generateSequence(candidate).first { get(it) == null }

    /** Saves the start of an emergency. Calling it again with the same [id] changes nothing. */
    @Synchronized
    fun begin(id: String, source: String, sections: List<String>, link: PhoneLink): Boolean {
        if (get(id) != null) return true
        return append(listOf("E", clean(id), clock().toString(), clean(source), sections.joinToString(",") { clean(it) }, link.name))
    }

    @Synchronized
    fun record(id: String, kind: AttemptKind, target: String, outcome: AttemptOutcome, ref: String = ""): Boolean =
        append(listOf("A", clean(id), clock().toString(), kind.name, clean(target), outcome.name, clean(ref)))

    private fun append(fields: List<String>): Boolean {
        val ok = runCatching {
            file.parentFile?.mkdirs()
            val needsBreak = file.length() > 0 && file.inputStream().use { it.skip(file.length() - 1); it.read() != '\n'.code }
            FileOutputStream(file, true).use { out ->
                out.write(((if (needsBreak) "\n" else "") + fields.joinToString("\t") + "\t.\n").toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
        }.isSuccess
        state.value = read()
        return ok
    }

    private fun read(): List<EmergencyEvent> {
        if (!file.exists()) return emptyList()
        val events = LinkedHashMap<String, EmergencyEvent>()
        val lines = runCatching { file.readText(Charsets.UTF_8).split('\n') }.getOrDefault(emptyList())
        for (line in lines) {
            val f = line.split('\t')
            if (f.last() != ".") continue // cut off before it was fully written
            runCatching {
                when (f[0]) {
                    "E" -> if (f.size == 7 && f[1] !in events) {
                        events[f[1]] = EmergencyEvent(f[1], f[2].toLong(), f[3], f[4].split(',').filter { it.isNotEmpty() }, PhoneLink.valueOf(f[5]), emptyList())
                    }
                    "A" -> if (f.size == 8) events[f[1]]?.let {
                        events[f[1]] = it.copy(attempts = it.attempts + EmergencyAttempt(f[2].toLong(), AttemptKind.valueOf(f[3]), f[4], AttemptOutcome.valueOf(f[5]), f[6]))
                    }
                }
            }
        }
        return events.values.sortedByDescending { it.createdAt }
    }
}

enum class ContactRole { ANM, MEDICAL_OFFICER, PHC, HOSPITAL }

/** A number or place the worker or their supervisor entered on this phone. The app ships with none of these filled in. */
data class EmergencyContact(val role: ContactRole, val name: String, val number: String, val place: String, val savedAt: Long) {
    val dialable: Boolean get() = number.isNotEmpty()
}

class EmergencyContactsStore(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val state = MutableStateFlow(read())
    val contacts: StateFlow<List<EmergencyContact>> = state.asStateFlow()

    enum class SaveResult { SAVED, BAD_NUMBER, EMPTY, STORAGE_FAILED }

    @Synchronized
    fun save(role: ContactRole, name: String, number: String, place: String): SaveResult {
        val typed = number.trim()
        val dial = typed.filter { it.isDigit() || it == '+' }
        if (typed.isNotEmpty() && (typed.any { !it.isDigit() && it !in "+ -()" } || dial.count { it.isDigit() } !in 3..15 || dial.lastIndexOf('+') > 0)) return SaveResult.BAD_NUMBER
        val contact = EmergencyContact(role, clean(name), dial, clean(place), clock())
        if (contact.name.isEmpty() && contact.number.isEmpty() && contact.place.isEmpty()) return SaveResult.EMPTY
        return write(state.value.filterNot { it.role == role } + contact)
    }

    @Synchronized
    fun remove(role: ContactRole): SaveResult = write(state.value.filterNot { it.role == role })

    private fun write(list: List<EmergencyContact>): SaveResult {
        val ok = runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            FileOutputStream(tmp).use { out ->
                out.write(list.joinToString("") { "${it.role.name}\t${it.name}\t${it.number}\t${it.place}\t${it.savedAt}\n" }.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            // On Android a rename replaces the old file in one step; the second try is for file systems that refuse that.
            if (!tmp.renameTo(file)) { file.delete(); check(tmp.renameTo(file)) }
        }.isSuccess
        state.value = read()
        return if (ok) SaveResult.SAVED else SaveResult.STORAGE_FAILED
    }

    private fun read(): List<EmergencyContact> {
        if (!file.exists()) return emptyList()
        return runCatching { file.readLines(Charsets.UTF_8) }.getOrDefault(emptyList()).mapNotNull { line ->
            val f = line.split('\t')
            if (f.size != 5) return@mapNotNull null
            runCatching { EmergencyContact(ContactRole.valueOf(f[0]), f[1], f[2], f[3], f[4].toLong()) }.getOrNull()
        }.distinctBy { it.role }.sortedBy { it.role.ordinal }
    }
}
