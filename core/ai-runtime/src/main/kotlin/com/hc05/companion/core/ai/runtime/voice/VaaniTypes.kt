package com.hc05.companion.core.ai.runtime.voice

/** A destination in the app that can be reached or described by voice. */
enum class VaaniScreen {
    HOME, TODAY, ASK, LEARN, DEVICE, EMERGENCY, OUTBOX, FAMILIES, FAMILY, PROFILE, PROTOCOLS, LANGUAGE,
    CALCULATORS, CARE, AI_MODEL
}

enum class VaaniFilter {
    ALL, PREGNANCY, NEWBORN, IMMUNISATION, HYPERTENSION, DIABETES, OVERDUE, URGENT, PENDING, COMPLETED
}

enum class VaaniVisitKind { PREGNANCY, NEWBORN, IMMUNISATION, FOLLOWUP, NUTRITION, POSTNATAL }

enum class VaaniSetting { DARK_THEME, LIGHT_THEME, BIG_TEXT, BIG_TEXT_OFF, BATTERY_SAVER, BATTERY_SAVER_OFF }

data class VaaniVisit(
    val id: String,
    val familyId: String,
    val familyName: String,
    val memberName: String,
    val kind: VaaniVisitKind,
    val urgent: Boolean,
    val done: Boolean,
    val overdue: Boolean,
    val hypertension: Boolean = false,
    val diabetes: Boolean = false,
    /** Moved to a later day, so not part of today's work. */
    val upcoming: Boolean = false
) {
    /** The one definition of each filter, shared by the voice commands and the screen chips. */
    fun matches(filter: VaaniFilter): Boolean = when (filter) {
        VaaniFilter.ALL -> true
        VaaniFilter.PREGNANCY -> kind == VaaniVisitKind.PREGNANCY
        VaaniFilter.NEWBORN -> kind == VaaniVisitKind.NEWBORN || kind == VaaniVisitKind.POSTNATAL
        VaaniFilter.IMMUNISATION -> kind == VaaniVisitKind.IMMUNISATION
        VaaniFilter.HYPERTENSION -> hypertension
        VaaniFilter.DIABETES -> diabetes
        VaaniFilter.OVERDUE -> overdue && !done
        VaaniFilter.URGENT -> urgent && !done
        VaaniFilter.PENDING -> !done && !upcoming
        VaaniFilter.COMPLETED -> done
    }
}

data class VaaniFamily(
    val id: String,
    val headName: String,
    val memberNames: List<String> = emptyList(),
    val highRisk: Boolean = false,
    val pregnant: Boolean = false,
    val infant: Boolean = false,
    val hypertension: Boolean = false,
    val diabetes: Boolean = false
) {
    fun matches(filter: VaaniFilter): Boolean = when (filter) {
        VaaniFilter.PREGNANCY -> pregnant
        VaaniFilter.NEWBORN, VaaniFilter.IMMUNISATION -> infant
        VaaniFilter.HYPERTENSION -> hypertension
        VaaniFilter.DIABETES -> diabetes
        VaaniFilter.URGENT -> highRisk
        else -> true
    }
}

/** What Sakhi says. The app turns each key into a sentence in the worker's language. */
enum class VaaniKey {
    OPENED, WENT_BACK, AT_START, SHOWING_VISITS, SHOWING_FAMILIES, FOUND_FAMILIES, FOUND_NONE,
    OPENED_FAMILY, NO_SUCH_ITEM, WHICH_FAMILY, SEVERAL_MATCHES, NO_PENDING_VISIT,
    CONFIRM_COMPLETE, COMPLETED, ASK_READING, CONFIRM_BP, CONFIRM_TEMP, SAVED, CONFIRM_SCHEDULE,
    CONFIRM_SCHEDULE_ON, SCHEDULED, ASK_NEW_DATE, CONFIRM_RESCHEDULE, RESCHEDULED, CONFIRM_LANGUAGE, LANGUAGE_CHANGED, LANGUAGE_ALREADY, WHICH_LANGUAGE, CONFIRM_SETTING, SETTING_CHANGED, COUNT_VISITS,
    COUNT_FAMILIES, DUE_DATE, ASK_LAST_PERIOD, DATE_NOT_USABLE, EXPLAIN, HELP, NOT_UNDERSTOOD,
    SAY_AGAIN, CANCELLED, NOTHING_SAVED, NOTHING_TO_CANCEL, SAY_YES_OR_NO, FAILED, DANGER, ASKING_BOOK,
    STOPPED, NOTHING_TO_REPEAT
}

data class VaaniDate(val epochMillis: Long)

/** [args] hold names, counts and the enums above; the app translates the enums. */
data class VaaniLine(val key: VaaniKey, val args: List<Any> = emptyList())

enum class VaaniStatus { DONE, CONFIRM, ASK_DETAIL, NOT_UNDERSTOOD, FAILED, EMERGENCY, CANCELLED, STOPPED }

data class VaaniReply(
    val status: VaaniStatus,
    val lines: List<VaaniLine>,
    val language: String,
    val actionId: String? = null
)

data class VaaniDueDate(val dueDateMillis: Long, val weeks: Int, val days: Int)

/**
 * Everything the voice layer may do to the app. Writes return true only after the app has read the
 * change back, so a failed save is never reported as done. There is no general database access.
 */
interface VaaniHost {
    val screen: VaaniScreen

    /** The household on screen, when one is open. */
    val openFamilyId: String?
    val language: String

    suspend fun open(screen: VaaniScreen)
    suspend fun back(): Boolean
    suspend fun visits(): List<VaaniVisit>
    suspend fun families(): List<VaaniFamily>
    suspend fun showVisits(filter: VaaniFilter)
    suspend fun showFamilies(filter: VaaniFilter, query: String)
    suspend fun openFamily(familyId: String)
    suspend fun completeVisit(visitId: String): Boolean
    suspend fun recordReading(visitId: String, bloodPressure: String, temperatureC: String): Boolean
    /** [daysAhead] is null for a follow-up today. */
    suspend fun scheduleFollowUp(familyId: String, memberName: String, daysAhead: Int?): Boolean
    suspend fun rescheduleVisit(visitId: String, daysAhead: Int): Boolean
    suspend fun setLanguage(code: String): Boolean
    suspend fun apply(setting: VaaniSetting): Boolean
    fun dueDate(lastPeriodMillis: Long): VaaniDueDate?

    /** Hands a question to the protocol book pipeline, which answers or refuses. */
    suspend fun askBook(question: String)
    suspend fun showDanger(heard: String, ruleId: String)

    /** As above, with the protocol sections the danger check named, for hosts that show a citation. */
    suspend fun showDanger(heard: String, ruleId: String, sections: List<String>) = showDanger(heard, ruleId)
}
