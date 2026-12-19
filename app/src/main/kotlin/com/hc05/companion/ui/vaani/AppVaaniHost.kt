package com.hc05.companion.ui.vaani

import com.hc05.companion.AppContainer
import com.hc05.companion.core.ai.runtime.voice.VaaniDueDate
import com.hc05.companion.core.ai.runtime.voice.VaaniFamily
import com.hc05.companion.core.ai.runtime.voice.VaaniFilter
import com.hc05.companion.core.ai.runtime.voice.VaaniHost
import com.hc05.companion.core.ai.runtime.voice.VaaniScreen
import com.hc05.companion.core.ai.runtime.voice.VaaniSetting
import com.hc05.companion.core.ai.runtime.voice.VaaniVisit
import com.hc05.companion.core.model.AppLanguage
import com.hc05.companion.core.model.ThemePreference
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.VisitType
import com.hc05.companion.core.model.localEpochDay
import com.hc05.companion.ui.sakhi.dueDateLabel
import com.hc05.companion.ui.sakhi.pregnancyFromLastPeriod
import com.hc05.companion.ui.sakhi.visitScreenOrder
import kotlinx.coroutines.flow.first
import com.hc05.companion.core.localization.R as LocR

/** What only the navigation host can do. */
internal interface VaaniNavigator {
    val screen: VaaniScreen
    val openFamilyId: String?
    fun open(screen: VaaniScreen)
    fun back(): Boolean
    fun openFamily(familyId: String)
    fun showVisits(filter: VaaniFilter)
    fun showFamilies(filter: VaaniFilter, query: String)
    fun askBook(question: String)
    fun showDanger(heard: String, ruleId: String)
    fun showDanger(heard: String, ruleId: String, sections: List<String>) = showDanger(heard, ruleId)
}

/** Connects Sakhi's actions to the real database and screens. Every write is read back. */
internal class AppVaaniHost(
    private val container: AppContainer,
    private val navigator: VaaniNavigator
) : VaaniHost {
    private val repository = container.repository

    override val screen get() = navigator.screen
    override val openFamilyId get() = navigator.openFamilyId
    override val language get() = container.languageManager.currentLanguage.value.code

    override suspend fun open(screen: VaaniScreen) = navigator.open(screen)
    override suspend fun back() = navigator.back()

    private suspend fun storedVisits() = repository.observeVisits().first()
    private suspend fun storedVisit(id: String) = storedVisits().firstOrNull { it.id == id }

    override suspend fun visits(): List<VaaniVisit> {
        val members = repository.observeMembers().first().groupBy { it.householdId }
        return visitScreenOrder(storedVisits()).map { it.toVaani(members[it.householdId].orEmpty()) }
    }

    override suspend fun families(): List<VaaniFamily> {
        val members = repository.observeMembers().first().groupBy { it.householdId }
        return repository.observeHouseholds().first().map { it.toVaani(members[it.id].orEmpty()) }
    }

    override suspend fun showVisits(filter: VaaniFilter) = navigator.showVisits(filter)
    override suspend fun showFamilies(filter: VaaniFilter, query: String) = navigator.showFamilies(filter, query)
    override suspend fun openFamily(familyId: String) = navigator.openFamily(familyId)

    override suspend fun completeVisit(visitId: String): Boolean {
        val visit = storedVisit(visitId) ?: return false
        repository.completeOrUpdateVisit(
            visitId, VisitStatus.COMPLETED, visit.recordedBp, visit.recordedTempC, visit.clinicalNotes
        )
        return storedVisit(visitId)?.status == VisitStatus.COMPLETED
    }

    override suspend fun recordReading(visitId: String, bloodPressure: String, temperatureC: String): Boolean {
        val visit = storedVisit(visitId) ?: return false
        val pressure = bloodPressure.ifEmpty { visit.recordedBp }
        val temperature = temperatureC.ifEmpty { visit.recordedTempC }
        repository.completeOrUpdateVisit(visitId, visit.status, pressure, temperature, visit.clinicalNotes)
        val saved = storedVisit(visitId)
        return saved?.recordedBp == pressure && saved.recordedTempC == temperature
    }

    override suspend fun scheduleFollowUp(familyId: String, memberName: String, daysAhead: Int?): Boolean {
        val family = repository.observeHouseholds().first().firstOrNull { it.id == familyId } ?: return false
        val before = storedVisits().count { it.householdId == familyId }
        val day = daysAhead?.let { localEpochDay() + it }
        repository.createVisit(
            householdId = family.id,
            householdHeadName = family.headName,
            memberName = memberName,
            visitType = VisitType.GENERAL_FOLLOWUP,
            priority = VisitPriority.SCHEDULED,
            reasonSummary = container.appContext.inLanguage(language).getString(LocR.string.vn_followup_reason),
            dueEpochDay = day,
            dueLabel = daysAhead?.let { dueDateLabel(System.currentTimeMillis() + it * 86_400_000L) } ?: "Today"
        )
        val after = storedVisits().filter { it.householdId == familyId }
        return after.size > before && (day == null || after.any { it.dueEpochDay == day })
    }

    override suspend fun rescheduleVisit(visitId: String, daysAhead: Int): Boolean {
        val day = localEpochDay() + daysAhead
        val label = dueDateLabel(System.currentTimeMillis() + daysAhead * 86_400_000L)
        val reason = container.appContext.inLanguage(language).getString(LocR.string.vn_rescheduled_reason)
        repository.rescheduleVisit(visitId, day, label, reason)
        return storedVisit(visitId)?.dueEpochDay == day
    }

    override suspend fun setLanguage(code: String): Boolean {
        container.languageManager.setLanguage(AppLanguage.fromCode(code))
        return container.languageManager.currentLanguage.value.code == code
    }

    override suspend fun apply(setting: VaaniSetting): Boolean {
        val theme = container.themePreferences
        val field = container.fieldPreferences
        return when (setting) {
            VaaniSetting.DARK_THEME -> {
                theme.setThemePreference(ThemePreference.DARK)
                theme.themePreference.value == ThemePreference.DARK
            }
            VaaniSetting.LIGHT_THEME -> {
                theme.setThemePreference(ThemePreference.LIGHT)
                theme.themePreference.value == ThemePreference.LIGHT
            }
            VaaniSetting.BIG_TEXT, VaaniSetting.BIG_TEXT_OFF -> {
                val on = setting == VaaniSetting.BIG_TEXT
                field.setBigText(on)
                field.bigText.value == on
            }
            VaaniSetting.BATTERY_SAVER, VaaniSetting.BATTERY_SAVER_OFF -> {
                val on = setting == VaaniSetting.BATTERY_SAVER
                field.setBatterySaver(on)
                field.batterySaver.value == on
            }
        }
    }

    override fun dueDate(lastPeriodMillis: Long): VaaniDueDate? =
        pregnancyFromLastPeriod(lastPeriodMillis, System.currentTimeMillis())
            ?.let { VaaniDueDate(it.dueDateMillis, it.weeks, it.days) }

    override suspend fun askBook(question: String) = navigator.askBook(question)
    override suspend fun showDanger(heard: String, ruleId: String) = navigator.showDanger(heard, ruleId)
    override suspend fun showDanger(heard: String, ruleId: String, sections: List<String>) = navigator.showDanger(heard, ruleId, sections)
}
