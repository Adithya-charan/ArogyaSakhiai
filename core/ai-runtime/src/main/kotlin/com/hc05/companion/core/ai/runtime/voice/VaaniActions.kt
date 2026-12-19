package com.hc05.companion.core.ai.runtime.voice

/** What an action does, for the help screen, the tests and the next developer. */
data class VaaniActionInfo(
    val id: String,
    val feature: String,
    val description: String,
    val parameters: List<String> = emptyList(),
    val confirms: Boolean = false
)

/** One voice capability. [score] is 0 when the words are not for this action; the highest wins. */
internal class VaaniAction(
    val info: VaaniActionInfo,
    val score: (VaaniUtterance) -> Int,
    val run: suspend VaaniTurn.() -> VaaniReply
)

internal enum class ListKind { VISITS, FAMILIES }

internal data class ShownList(val kind: ListKind, val ids: List<String>)

internal sealed interface Pending {
    val actionId: String
    val prompt: VaaniLine
    val language: String

    /** Waiting for yes or no. [amend] takes a correction such as "no, 130 over 80". */
    class Confirm(
        override val actionId: String,
        override val prompt: VaaniLine,
        override val language: String,
        val commit: suspend (language: String) -> VaaniReply,
        val amend: (suspend VaaniTurn.() -> VaaniReply?)? = null
    ) : Pending

    /** Waiting for a missing detail; [fill] returns null when the words do not supply it. */
    class Detail(
        override val actionId: String,
        override val prompt: VaaniLine,
        override val language: String,
        val fill: suspend VaaniTurn.() -> VaaniReply?
    ) : Pending
}

/** What was last shown or chosen, so "the second one" and "it" have a meaning. */
internal class VaaniMemory {
    var pending: Pending? = null
    var shown: ShownList? = null
    var familyId: String? = null
    var previousFamilyId: String? = null
    var visitId: String? = null

    fun clear() {
        pending = null
        shown = null
        familyId = null
        previousFamilyId = null
        visitId = null
    }
}

internal class VaaniTurn(
    val host: VaaniHost,
    val memory: VaaniMemory,
    val said: VaaniUtterance,
    val language: String,
    val nowMillis: Long,
    private val actionId: String
) {
    fun reply(status: VaaniStatus, vararg lines: VaaniLine) = VaaniReply(status, lines.toList(), language, actionId)

    fun done(key: VaaniKey, vararg args: Any) = reply(VaaniStatus.DONE, VaaniLine(key, args.toList()))

    fun failed() = reply(VaaniStatus.FAILED, VaaniLine(VaaniKey.FAILED))

    fun confirm(
        key: VaaniKey,
        vararg args: Any,
        amend: (suspend VaaniTurn.() -> VaaniReply?)? = null,
        commit: suspend VaaniTurn.() -> VaaniReply
    ): VaaniReply {
        val prompt = VaaniLine(key, args.toList())
        memory.pending = Pending.Confirm(
            actionId, prompt, language,
            commit = { replyLanguage ->
                VaaniTurn(host, memory, said, replyLanguage, nowMillis, actionId).commit()
            },
            amend = amend
        )
        return reply(VaaniStatus.CONFIRM, prompt)
    }

    fun ask(key: VaaniKey, vararg args: Any, fill: suspend VaaniTurn.() -> VaaniReply?): VaaniReply {
        val prompt = VaaniLine(key, args.toList())
        memory.pending = Pending.Detail(actionId, prompt, language, fill)
        return reply(VaaniStatus.ASK_DETAIL, prompt)
    }
}

private fun nameParts(vararg names: String) =
    names.flatMap { it.lowercase().split(' ', '-', '.') }.filter { it.isNotEmpty() }

private fun matchesName(words: List<String>, vararg names: String): Boolean {
    val parts = nameParts(*names)
    return words.isNotEmpty() && words.all { word -> parts.any { isNamed(word, it) } }
}

/** The item at a spoken position: 1 is the first, -1 the last. */
private fun <T> List<T>.at(position: Int): T? = if (position < 0) lastOrNull() else getOrNull(position - 1)

private fun String.numberPart() = filter { it.isDigit() }

/** The visit(s) the words point at. Null when they point at none, so the worker is asked. */
private suspend fun VaaniTurn.visitTargets(): List<VaaniVisit>? {
    val open = host.visits().filter { !it.done }
    val listed = memory.shown?.takeIf { it.kind == ListKind.VISITS }
    val ordinal = said.ordinal
    if (ordinal != null && listed != null) {
        val id = listed.ids.at(ordinal)
        return host.visits().filter { it.id == id && !it.done }
    }
    said.familyNumber?.let { number -> return open.filter { it.familyId.numberPart() == number } }
    val named = said.nameWords
    if (named.isNotEmpty()) {
        val found = open.filter { matchesName(named, it.familyName, it.memberName) }
        // A name that matches nothing must never fall through to whatever was selected before.
        if (found.isNotEmpty() || !said.has(Concept.THAT)) return found.ifEmpty { null }
    }
    // A visit chosen earlier must not outrank the household the worker is now looking at.
    val onScreen = host.openFamilyId
    memory.visitId?.let { id ->
        open.filter { it.id == id && (onScreen == null || it.familyId == onScreen) }
            .takeIf { it.isNotEmpty() }?.let { return it }
    }
    val family = onScreen ?: memory.familyId ?: return null
    return open.filter { it.familyId == family }
}

/** Narrows to one visit, asking which when there are several, then hands it to [use]. */
private suspend fun VaaniTurn.withVisit(use: suspend VaaniTurn.(VaaniVisit) -> VaaniReply): VaaniReply {
    val targets = visitTargets()
    return when {
        targets == null -> ask(VaaniKey.WHICH_FAMILY) { if (hasTarget()) withVisit(use) else null }
        targets.isEmpty() -> done(VaaniKey.NO_PENDING_VISIT)
        targets.size == 1 -> {
            memory.visitId = targets.single().id
            use(targets.single())
        }
        else -> {
            memory.shown = ShownList(ListKind.VISITS, targets.map { it.id })
            ask(VaaniKey.SEVERAL_MATCHES, targets.joinToString(", ") { it.memberName }) {
                if (hasTarget()) withVisit(use) else null
            }
        }
    }
}

private fun VaaniTurn.hasTarget() =
    said.ordinal != null || said.familyNumber != null || said.nameWords.isNotEmpty()

private suspend fun VaaniTurn.familyTargets(): List<VaaniFamily>? {
    val all = host.families()
    val ordinal = said.ordinal
    val listed = memory.shown
    if (ordinal != null && listed != null) {
        val id = listed.ids.at(ordinal)
        val familyId = if (listed.kind == ListKind.VISITS) host.visits().firstOrNull { it.id == id }?.familyId else id
        return all.filter { it.id == familyId }
    }
    said.familyNumber?.let { number -> return all.filter { it.id.numberPart() == number } }
    val named = said.nameWords
    if (named.isNotEmpty()) {
        val byHead = all.filter { matchesName(named, it.headName) }
        val found = byHead.ifEmpty { all.filter { family -> family.memberNames.any { matchesName(named, it) } } }
        if (found.isNotEmpty() || !said.has(Concept.THAT)) return found.ifEmpty { null }
    }
    val chosen = host.openFamilyId ?: memory.familyId ?: return null
    return all.filter { it.id == chosen }.ifEmpty { null }
}

private suspend fun VaaniTurn.withFamily(use: suspend VaaniTurn.(VaaniFamily) -> VaaniReply): VaaniReply {
    val targets = familyTargets()
    return when {
        targets.isNullOrEmpty() -> ask(VaaniKey.WHICH_FAMILY) { if (hasTarget()) withFamily(use) else null }
        targets.size == 1 -> {
            memory.familyId = targets.single().id
            use(targets.single())
        }
        else -> {
            memory.shown = ShownList(ListKind.FAMILIES, targets.map { it.id })
            ask(VaaniKey.SEVERAL_MATCHES, targets.take(5).joinToString(", ") { "${it.headName} ${it.id}" }) {
                if (hasTarget()) withFamily(use) else null
            }
        }
    }
}

private suspend fun VaaniTurn.confirmComplete(): VaaniReply = withVisit { visit ->
    confirm(
        VaaniKey.CONFIRM_COMPLETE, visit.memberName, visit.familyName, visit.kind,
        amend = { if (said.nameWords.isNotEmpty() || said.familyNumber != null) confirmComplete() else null }
    ) {
        val saved = host.completeVisit(visit.id) && host.visits().any { it.id == visit.id && it.done }
        if (saved) done(VaaniKey.COMPLETED, visit.memberName) else failed()
    }
}

private fun VaaniTurn.confirmReading(visit: VaaniVisit, pressure: String, temperature: String): VaaniReply {
    val key = if (pressure.isNotEmpty()) VaaniKey.CONFIRM_BP else VaaniKey.CONFIRM_TEMP
    return confirm(
        key, pressure.ifEmpty { temperature }, visit.memberName,
        amend = {
            val newPressure = said.bloodPressure?.let { "${it.first}/${it.second}" }.orEmpty()
            val newTemperature = said.temperatureC?.toString().orEmpty()
            if (newPressure.isEmpty() && newTemperature.isEmpty()) null
            else confirmReading(visit, newPressure, newTemperature)
        }
    ) {
        if (host.recordReading(visit.id, pressure, temperature)) done(VaaniKey.SAVED, visit.memberName) else failed()
    }
}

private suspend fun VaaniTurn.record(pressure: String, temperature: String): VaaniReply = withVisit { visit ->
    if (pressure.isNotEmpty() || temperature.isNotEmpty()) {
        confirmReading(visit, pressure, temperature)
    } else {
        ask(VaaniKey.ASK_READING) {
            val bp = said.bloodPressure?.let { "${it.first}/${it.second}" }.orEmpty()
            val temp = said.temperatureC?.toString().orEmpty()
            if (bp.isEmpty() && temp.isEmpty()) null else confirmReading(visit, bp, temp)
        }
    }
}

/** [days] is null when no day was said; the follow-up is then for today. */
private fun VaaniTurn.confirmSchedule(family: VaaniFamily, days: Int?): VaaniReply {
    val commit: suspend VaaniTurn.() -> VaaniReply = {
        val before = host.visits().count { it.familyId == family.id }
        val saved = host.scheduleFollowUp(family.id, family.headName, days) &&
            host.visits().count { it.familyId == family.id } > before
        if (saved) done(VaaniKey.SCHEDULED, family.headName) else failed()
    }
    val amend: suspend VaaniTurn.() -> VaaniReply? = { said.daysAhead?.let { confirmSchedule(family, it) } }
    return if (days == null) {
        confirm(VaaniKey.CONFIRM_SCHEDULE, family.headName, family.id, amend = amend, commit = commit)
    } else {
        val date = VaaniDate(nowMillis + days * 86_400_000L)
        confirm(VaaniKey.CONFIRM_SCHEDULE_ON, family.headName, family.id, date, amend = amend, commit = commit)
    }
}

private suspend fun VaaniTurn.reschedule(): VaaniReply = withVisit { visit -> askNewDate(visit, said.daysAhead) }

private fun VaaniTurn.askNewDate(visit: VaaniVisit, days: Int?): VaaniReply {
    if (days == null) {
        return ask(VaaniKey.ASK_NEW_DATE) { said.daysAhead?.let { askNewDate(visit, it) } }
    }
    return confirm(
        VaaniKey.CONFIRM_RESCHEDULE, visit.memberName, VaaniDate(nowMillis + days * 86_400_000L),
        amend = { said.daysAhead?.let { askNewDate(visit, it) } }
    ) {
        val saved = host.rescheduleVisit(visit.id, days) &&
            host.visits().any { it.id == visit.id && it.upcoming }
        if (saved) done(VaaniKey.RESCHEDULED, visit.memberName) else failed()
    }
}

private suspend fun VaaniTurn.dueDate(): VaaniReply {
    val lastPeriod = said.pastDate(nowMillis) ?: return ask(VaaniKey.ASK_LAST_PERIOD) {
        if (said.pastDate(nowMillis) == null) null else dueDate()
    }
    val dates = host.dueDate(lastPeriod) ?: return done(VaaniKey.DATE_NOT_USABLE)
    return done(VaaniKey.DUE_DATE, VaaniDate(dates.dueDateMillis), dates.weeks, dates.days)
}

private suspend fun VaaniTurn.showList(filter: VaaniFilter): VaaniReply {
    val peopleFilter = filter == VaaniFilter.PREGNANCY || filter == VaaniFilter.NEWBORN ||
        filter == VaaniFilter.IMMUNISATION || filter == VaaniFilter.HYPERTENSION || filter == VaaniFilter.DIABETES
    val kind = when {
        said.hasAny(Concept.VISITS, Concept.TODAY) -> ListKind.VISITS
        said.has(Concept.FAMILIES) -> ListKind.FAMILIES
        host.screen == VaaniScreen.TODAY -> ListKind.VISITS
        host.screen == VaaniScreen.FAMILIES -> ListKind.FAMILIES
        else -> memory.shown?.kind ?: if (peopleFilter) ListKind.FAMILIES else ListKind.VISITS
    }
    return if (kind == ListKind.VISITS) {
        val matching = host.visits().filter { it.matches(filter) }
        host.showVisits(filter)
        memory.shown = ShownList(kind, matching.map { it.id })
        done(VaaniKey.SHOWING_VISITS, filter, matching.size)
    } else {
        val matching = host.families().filter { it.matches(filter) }
        host.showFamilies(filter, "")
        memory.shown = ShownList(kind, matching.map { it.id })
        done(VaaniKey.SHOWING_FAMILIES, filter, matching.size)
    }
}

private suspend fun VaaniTurn.openFamily(family: VaaniFamily): VaaniReply {
    val leaving = host.openFamilyId ?: memory.familyId
    if (leaving != null && leaving != family.id) memory.previousFamilyId = leaving
    host.openFamily(family.id)
    memory.familyId = family.id
    memory.visitId = null
    return done(VaaniKey.OPENED_FAMILY, family.headName, family.id)
}

private suspend fun VaaniTurn.openItem(): VaaniReply {
    val ordinal = said.ordinal
    if (said.has(Concept.PREVIOUS)) {
        val previous = host.families().firstOrNull { it.id == memory.previousFamilyId }
            ?: return ask(VaaniKey.WHICH_FAMILY) { if (hasTarget()) withFamily { openFamily(it) } else null }
        return openFamily(previous)
    }
    if (ordinal == null) {
        val chosen = host.families().firstOrNull { it.id == memory.familyId }
            ?: return ask(VaaniKey.WHICH_FAMILY) { if (hasTarget()) withFamily { openFamily(it) } else null }
        return openFamily(chosen)
    }
    val list = memory.shown ?: when (host.screen) {
        VaaniScreen.TODAY -> ShownList(ListKind.VISITS, host.visits().map { it.id })
        VaaniScreen.FAMILIES -> ShownList(ListKind.FAMILIES, host.families().map { it.id })
        else -> null
    }
    val id = list?.ids?.at(ordinal) ?: return done(VaaniKey.NO_SUCH_ITEM, ordinal)
    val visit = if (list.kind == ListKind.VISITS) host.visits().firstOrNull { it.id == id } else null
    val familyId = visit?.familyId ?: id
    val family = host.families().firstOrNull { it.id == familyId } ?: return done(VaaniKey.NO_SUCH_ITEM, ordinal)
    val reply = openFamily(family)
    memory.visitId = visit?.id
    return reply
}

private suspend fun VaaniTurn.searchFamilies(): VaaniReply {
    val query = said.familyNumber ?: said.nameWords.joinToString(" ")
    if (query.isEmpty()) return ask(VaaniKey.WHICH_FAMILY) { if (hasTarget()) searchFamilies() else null }
    val found = familyTargets().orEmpty()
    return when {
        found.isEmpty() -> done(VaaniKey.FOUND_NONE, query)
        found.size == 1 -> openFamily(found.single())
        else -> {
            // The screen searches the stored spelling, which may differ from the spoken script.
            val stored = nameParts(found.first().headName).firstOrNull { part -> said.nameWords.any { isNamed(it, part) } }
            host.showFamilies(VaaniFilter.ALL, stored ?: query)
            memory.shown = ShownList(ListKind.FAMILIES, found.map { it.id })
            done(VaaniKey.FOUND_FAMILIES, query, found.size)
        }
    }
}

private val CLINICAL_WORDS = setOf(
    "fever", "bleeding", "diarrhoea", "diarrhea", "ors", "zinc", "cough", "feed", "feeding", "breastfeeding",
    "cord", "malaria", "anaemia", "anemia", "iron", "ifa", "diet", "nutrition", "dose", "bukhar", "jwaram",
    "बुखार", "दस्त", "జ్వరం", "విరేచనాలు"
)

internal fun VaaniUtterance.hasClinicalWord() = tokens.any { it in CLINICAL_WORDS }

/** Words that name part of the app, as opposed to a health question that shares a word. */
private fun VaaniUtterance.pointsAtApp() =
    hasAny(Concept.SHOW, Concept.OPEN, Concept.VISITS, Concept.FAMILIES, Concept.TODAY, Concept.SEARCH)

/** Changes the app language and answers in the new one, so the reply is shown and spoken in it. */
private suspend fun VaaniTurn.switchLanguage(code: String): VaaniReply {
    val key = if (host.language == code) VaaniKey.LANGUAGE_ALREADY else VaaniKey.LANGUAGE_CHANGED
    if (key == VaaniKey.LANGUAGE_CHANGED && !host.setLanguage(code)) return failed()
    return VaaniReply(VaaniStatus.DONE, listOf(VaaniLine(key, listOf(VaaniLanguageName(code)))), code, "settings.language")
}

private fun VaaniUtterance.settingAsked(): VaaniSetting? = when {
    has(Concept.DARK) -> VaaniSetting.DARK_THEME
    has(Concept.LIGHT) -> VaaniSetting.LIGHT_THEME
    has(Concept.BIG_TEXT) -> if (has(Concept.SWITCH_OFF)) VaaniSetting.BIG_TEXT_OFF else VaaniSetting.BIG_TEXT
    has(Concept.BATTERY_SAVER) ->
        if (has(Concept.SWITCH_OFF)) VaaniSetting.BATTERY_SAVER_OFF else VaaniSetting.BATTERY_SAVER
    else -> null
}

private fun action(
    info: VaaniActionInfo,
    score: (VaaniUtterance) -> Int,
    run: suspend VaaniTurn.() -> VaaniReply
) = VaaniAction(info, score, run)

private fun score(points: Int, matches: Boolean) = if (matches) points else 0

/** Every capability Sakhi has. A new feature adds its entry here. */
internal val VAANI_ACTIONS: List<VaaniAction> = listOf(
    action(
        VaaniActionInfo("voice.stop", "voice", "Stop speaking"),
        // "battery saver band karo" is a setting, not "be quiet".
        { score(100, it.has(Concept.STOP) && it.tokens.size <= 4 && it.settingAsked() == null) }
    ) { reply(VaaniStatus.STOPPED, VaaniLine(VaaniKey.STOPPED)) },
    action(
        VaaniActionInfo("voice.cancel", "voice", "Cancel when nothing is waiting"),
        { score(95, it.has(Concept.CANCEL)) }
    ) { done(VaaniKey.NOTHING_TO_CANCEL) },
    action(
        VaaniActionInfo("voice.help", "voice", "Say what can be done"),
        { score(90, it.has(Concept.HELP)) }
    ) { done(VaaniKey.HELP) },
    action(
        VaaniActionInfo("screen.explain", "screen", "Explain the current screen"),
        { score(90, it.has(Concept.EXPLAIN)) }
    ) { done(VaaniKey.EXPLAIN, host.screen) },
    action(
        VaaniActionInfo("visit.complete", "visits", "Mark a visit as done", listOf("visit"), confirms = true),
        {
            val finishes = it.has(Concept.MARK_DONE) ||
                (it.has(Concept.VISITS) && (it.has(Concept.FINISH) || it.tokens.takeLast(2) == listOf("is", "complete")))
            score(82, finishes && !it.hasAny(Concept.SHOW, Concept.COUNT, Concept.OPEN) && !it.isQuestion)
        }
    ) { confirmComplete() },
    action(
        VaaniActionInfo(
            "visit.record", "visits", "Record blood pressure or temperature",
            listOf("visit", "bloodPressure or temperatureC"), confirms = true
        ),
        {
            val hasValue = it.bloodPressure != null ||
                (it.temperatureC != null && it.hasAny(Concept.TEMPERATURE, Concept.RECORD))
            val asks = it.has(Concept.RECORD) && it.hasAny(Concept.BLOOD_PRESSURE, Concept.TEMPERATURE)
            score(85, (hasValue || asks) && !it.isQuestion)
        }
    ) {
        record(
            said.bloodPressure?.let { "${it.first}/${it.second}" }.orEmpty(),
            said.temperatureC?.toString().orEmpty()
        )
    },
    action(
        VaaniActionInfo("visit.reschedule", "visits", "Move a missed visit", listOf("visit", "daysAhead"), confirms = true),
        {
            // "Kavitha ki visit kal karo": a visit and a new day, without a word for "move".
            val newDay = it.has(Concept.VISITS) && it.daysAhead != null && it.nameWords.isNotEmpty() &&
                !it.hasAny(Concept.SHOW, Concept.OPEN, Concept.COUNT, Concept.SCHEDULE, Concept.ADD)
            score(84, (it.has(Concept.RESCHEDULE) || newDay) && !it.isQuestion)
        }
    ) { reschedule() },
    action(
        VaaniActionInfo("visit.schedule", "visits", "Add a follow-up visit", listOf("household"), confirms = true),
        {
            val adds = it.has(Concept.SCHEDULE) || (it.has(Concept.ADD) && it.has(Concept.VISITS))
            score(80, adds && !it.isQuestion && !it.has(Concept.F_IMMUNISATION))
        }
    ) {
        val days = said.daysAhead
        withFamily { family -> confirmSchedule(family, days) }
    },
    action(
        VaaniActionInfo("calc.dueDate", "calculators", "Due date from the last period", listOf("lastPeriod")),
        { score(78, it.has(Concept.DUE_DATE)) }
    ) { dueDate() },
    action(
        VaaniActionInfo("settings.language", "settings", "Change the language", listOf("language")),
        { score(76, LanguageCommands.parse(it) != LanguageCommand.None) }
    ) {
        // A clear command changes the language at once and answers in it; only "language Hindi" is checked first.
        when (val command = LanguageCommands.parse(said)) {
            is LanguageCommand.Switch -> switchLanguage(command.code)
            is LanguageCommand.Maybe ->
                confirm(VaaniKey.CONFIRM_LANGUAGE, VaaniLanguageName(command.code)) { switchLanguage(command.code) }
            else -> ask(VaaniKey.WHICH_LANGUAGE) { LanguageCommands.bareLanguage(said)?.let { switchLanguage(it) } }
        }
    },
    action(
        VaaniActionInfo("settings.toggle", "settings", "Theme, big text or battery saver", listOf("setting"), confirms = true),
        { score(75, it.settingAsked() != null) }
    ) {
        val setting = said.settingAsked()!!
        confirm(VaaniKey.CONFIRM_SETTING, setting) {
            if (host.apply(setting)) done(VaaniKey.SETTING_CHANGED, setting) else failed()
        }
    },
    action(
        VaaniActionInfo("list.count", "records", "Count visits or households", listOf("filter")),
        {
            val aboutRecords = it.hasAny(Concept.VISITS, Concept.TODAY, Concept.FAMILIES) || it.filter != null
            score(74, it.has(Concept.COUNT) && aboutRecords)
        }
    ) {
        val filter = said.filter
        if (said.has(Concept.FAMILIES) && !said.has(Concept.VISITS)) {
            val shown = filter ?: VaaniFilter.ALL
            done(VaaniKey.COUNT_FAMILIES, shown, host.families().count { it.matches(shown) })
        } else {
            val shown = filter ?: VaaniFilter.PENDING
            done(VaaniKey.COUNT_VISITS, shown, host.visits().count { it.matches(shown) })
        }
    },
    action(
        VaaniActionInfo("list.openItem", "records", "Open the first, second... item or the one just mentioned", listOf("position")),
        {
            score(72, (it.ordinal != null && (it.nameWords.isEmpty() || it.has(Concept.OPEN))) ||
                it.has(Concept.PREVIOUS) && it.screen == null ||
                (it.has(Concept.THAT) && it.has(Concept.OPEN) && it.screen == null && it.nameWords.isEmpty()))
        }
    ) { openItem() },
    action(
        VaaniActionInfo("nav.back", "navigation", "Go back"),
        { score(65, it.has(Concept.BACK)) }
    ) {
        val moved = host.back()
        if (said.filter == VaaniFilter.ALL) showList(VaaniFilter.ALL)
        else done(if (moved) VaaniKey.WENT_BACK else VaaniKey.AT_START)
    },
    action(
        VaaniActionInfo("households.search", "records", "Find a household by name or number", listOf("name or number")),
        {
            val named = it.nameWords.isNotEmpty() && it.filter == null && !it.isQuestion &&
                it.hasAny(Concept.OPEN, Concept.SHOW) && (it.screen == null || it.screen == VaaniScreen.FAMILIES)
            score(60, it.has(Concept.SEARCH) || it.familyNumber != null || named)
        }
    ) { searchFamilies() },
    action(
        VaaniActionInfo("list.filter", "records", "Show a filtered list of visits or households", listOf("filter")),
        {
            val aCommand = it.pointsAtApp() || (it.tokens.size <= 5 && !it.hasClinicalWord())
            score(55, it.filter != null && !it.isQuestion && aCommand)
        }
    ) { showList(said.filter!!) },
    action(
        VaaniActionInfo("nav.open", "navigation", "Open any screen", listOf("screen")),
        {
            val aCommand = it.pointsAtApp() ||
                ((it.tokens.size <= 5 || it.nameWords.isEmpty()) && !it.hasClinicalWord() && !it.isQuestion)
            score(50, it.screen != null && aCommand)
        }
    ) {
        val screen = said.screen!!
        when (screen) {
            VaaniScreen.TODAY -> {
                host.showVisits(VaaniFilter.ALL)
                memory.shown = ShownList(ListKind.VISITS, host.visits().map { it.id })
            }
            VaaniScreen.FAMILIES -> {
                host.showFamilies(VaaniFilter.ALL, "")
                memory.shown = ShownList(ListKind.FAMILIES, host.families().map { it.id })
            }
            else -> host.open(screen)
        }
        done(VaaniKey.OPENED, screen)
    }
)
