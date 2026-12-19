package com.hc05.companion.emergency

/*
 * The parts of the emergency workflow that do not need Android: which protocol sections apply, what may go into a
 * message, and what the phone's state means. Nothing here uses the network, so all of it works with no signal.
 */

/** Which ESC sections a danger sign belongs to, and which lines of ESC-1.1 and ESC-1.3 are relevant to it. */
object EscGuide {
    const val REFER_IMMEDIATELY = "ESC-1.1"
    const val WHILE_WAITING = "ESC-1.3"

    private val sectionPrefix = Regex("""^(\d+\.\d+)-""")
    private val sectionId = Regex("""^ESC-\d+\.\d+$""")

    /** H5 rule ids start with their section number ("2.1-bleeding-pregnancy"). Other ids carry no section. */
    fun sectionOfRule(ruleId: String): String? = sectionPrefix.find(ruleId)?.let { "ESC-${it.groupValues[1]}" }

    /**
     * The ESC sections to cite. [known] are sections the detector already named; rule ids fill in the rest.
     * A sign from the older rules may match no section, and then the general rule "refer immediately" is cited.
     */
    fun citations(known: List<String?>, ruleIds: List<String> = emptyList()): List<String> {
        val found = (known.filterNotNull() + ruleIds.mapNotNull(::sectionOfRule)).filter { sectionId.matches(it) }.distinct()
        val specific = found.filterNot { it == REFER_IMMEDIATELY || it == WHILE_WAITING }
        return specific.take(4).ifEmpty { listOf(REFER_IMMEDIATELY) }
    }

    private fun chapter(section: String) = section.removePrefix("ESC-").substringBefore('.')

    /** ESC-1.3 gives a first-aid line for newborns. Shown only when the danger sign is a newborn one. */
    fun isNewborn(sections: List<String>, babyHint: Boolean) = babyHint || sections.any { chapter(it) == "4" }

    /** ESC-1.3 and ESC-6.3: sugar, misri or a toffee for low blood sugar, only if awake and able to swallow. */
    fun isLowSugar(sections: List<String>) = "ESC-6.3" in sections

    /**
     * ESC-1.1: 102 is for pregnant women and sick infants. One sign from the pregnancy, after-delivery, newborn or child
     * chapters is enough to offer it: a pregnant woman with fits also matches the general ESC-1.4. It is left off the
     * screen only when the emergency is adult (ESC-6) or general (ESC-1.4) and nothing else.
     */
    fun offers102(sections: List<String>) =
        sections.any { chapter(it) in setOf("2", "3", "4", "5") } || sections.none { chapter(it) == "6" || it == "ESC-1.4" }

    /** ESC-1.1 names a special unit for two groups. */
    fun namesSncu(sections: List<String>) = sections.any { chapter(it) == "4" }
    fun namesNrc(sections: List<String>) = "ESC-5.5" in sections
}

/** The referral text message. Built only from codes, so a name or a spoken sentence cannot end up in an SMS. */
object EmergencyMessage {
    private val safeCode = Regex("""[^A-Za-z0-9-]""")

    /** A short reference that can be read out over the phone. */
    fun newEventId(): String = "EMG-" + java.util.UUID.randomUUID().toString().take(6).uppercase(java.util.Locale.ROOT)

    /** What the danger sign is called in a message: section numbers only. */
    fun reason(sections: List<String>): String = "Danger sign " + sections.joinToString(", ")

    fun body(eventId: String, sections: List<String>, workerCode: String): String {
        val from = workerCode.replace(safeCode, "").take(24)
        return buildString {
            append("AarogyaMitra emergency referral. ${reason(sections)}. Please call back. Ref $eventId")
            if (from.isNotEmpty()) append(". From $from")
        }
    }
}

/**
 * What the phone says about its own mobile network. [SERVICE_SEEN] only means the phone is registered with an operator:
 * it is never a promise that a call or a message will go through.
 */
enum class PhoneLink {
    SERVICE_SEEN, NO_SERVICE, NO_SIM, AIRPLANE_MODE, NO_TELEPHONY, UNKNOWN;

    /** True when the screen must warn that calling may not work. */
    val warns: Boolean get() = this != SERVICE_SEEN && this != UNKNOWN

    companion object {
        // Values of android.telephony.TelephonyManager.SIM_STATE_*, repeated here so this stays plain Kotlin.
        const val SIM_ABSENT = 1
        const val SIM_READY = 5

        fun classify(hasTelephony: Boolean, airplaneMode: Boolean, simStates: List<Int>, operator: String?): PhoneLink = when {
            !hasTelephony -> NO_TELEPHONY
            airplaneMode -> AIRPLANE_MODE
            simStates.isEmpty() -> UNKNOWN
            simStates.all { it == SIM_ABSENT } -> NO_SIM
            simStates.none { it == SIM_READY } -> NO_SERVICE
            operator.isNullOrBlank() -> NO_SERVICE
            else -> SERVICE_SEEN
        }
    }
}
