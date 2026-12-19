package com.hc05.companion.ui.vaani

import android.content.Context
import android.content.res.Configuration
import com.hc05.companion.core.ai.runtime.voice.VaaniDate
import com.hc05.companion.core.ai.runtime.voice.VaaniFilter
import com.hc05.companion.core.ai.runtime.voice.VaaniKey
import com.hc05.companion.core.ai.runtime.voice.VaaniLanguageName
import com.hc05.companion.core.ai.runtime.voice.VaaniLine
import com.hc05.companion.core.ai.runtime.voice.VaaniReply
import com.hc05.companion.core.ai.runtime.voice.VaaniScreen
import com.hc05.companion.core.ai.runtime.voice.VaaniSetting
import com.hc05.companion.core.ai.runtime.voice.VaaniVisitKind
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import com.hc05.companion.core.localization.R as LocR

/** The app context in the language a reply was asked in, which may not be the screen language. */
internal fun Context.inLanguage(code: String): Context {
    val config = Configuration(resources.configuration)
    config.setLocale(Locale.forLanguageTag(code))
    return createConfigurationContext(config)
}

internal fun VaaniReply.render(context: Context): String {
    val localized = context.inLanguage(language)
    return lines.joinToString(" ") { line -> line.render(localized, language).replaceFirstChar { it.uppercase() } }
}

private fun VaaniLine.render(context: Context, language: String): String {
    val setting = args.firstOrNull() as? VaaniSetting
    val switchesOff = setting == VaaniSetting.BIG_TEXT_OFF || setting == VaaniSetting.BATTERY_SAVER_OFF
    val template = when (key) {
        VaaniKey.OPENED -> LocR.string.vn_r_opened
        VaaniKey.WENT_BACK -> LocR.string.vn_r_went_back
        VaaniKey.AT_START -> LocR.string.vn_r_at_start
        VaaniKey.SHOWING_VISITS -> LocR.string.vn_r_showing_visits
        VaaniKey.SHOWING_FAMILIES -> LocR.string.vn_r_showing_families
        VaaniKey.FOUND_FAMILIES -> LocR.string.vn_r_found_families
        VaaniKey.FOUND_NONE -> LocR.string.vn_r_found_none
        VaaniKey.OPENED_FAMILY -> LocR.string.vn_r_opened_family
        VaaniKey.NO_SUCH_ITEM -> LocR.string.vn_r_no_such_item
        VaaniKey.WHICH_FAMILY -> LocR.string.vn_r_which_family
        VaaniKey.SEVERAL_MATCHES -> LocR.string.vn_r_several
        VaaniKey.NO_PENDING_VISIT -> LocR.string.vn_r_no_pending_visit
        VaaniKey.CONFIRM_COMPLETE -> LocR.string.vn_r_confirm_complete
        VaaniKey.COMPLETED -> LocR.string.vn_r_completed
        VaaniKey.ASK_READING -> LocR.string.vn_r_ask_reading
        VaaniKey.CONFIRM_BP -> LocR.string.vn_r_confirm_bp
        VaaniKey.CONFIRM_TEMP -> LocR.string.vn_r_confirm_temp
        VaaniKey.SAVED -> LocR.string.vn_r_saved
        VaaniKey.CONFIRM_SCHEDULE -> LocR.string.vn_r_confirm_schedule
        VaaniKey.CONFIRM_SCHEDULE_ON -> LocR.string.vn_r_confirm_schedule_on
        VaaniKey.SCHEDULED -> LocR.string.vn_r_scheduled
        VaaniKey.ASK_NEW_DATE -> LocR.string.vn_r_ask_new_date
        VaaniKey.CONFIRM_RESCHEDULE -> LocR.string.vn_r_confirm_reschedule
        VaaniKey.RESCHEDULED -> LocR.string.vn_r_rescheduled
        VaaniKey.CONFIRM_LANGUAGE -> LocR.string.vn_r_confirm_language
        VaaniKey.LANGUAGE_CHANGED -> LocR.string.vn_r_language_changed
        VaaniKey.LANGUAGE_ALREADY -> LocR.string.vn_r_language_already
        VaaniKey.WHICH_LANGUAGE -> LocR.string.vn_r_which_language
        VaaniKey.CONFIRM_SETTING ->
            if (switchesOff) LocR.string.vn_r_confirm_setting_off else LocR.string.vn_r_confirm_setting
        VaaniKey.SETTING_CHANGED ->
            if (switchesOff) LocR.string.vn_r_setting_off else LocR.string.vn_r_setting_changed
        VaaniKey.COUNT_VISITS -> LocR.string.vn_r_count_visits
        VaaniKey.COUNT_FAMILIES -> LocR.string.vn_r_count_families
        VaaniKey.DUE_DATE -> LocR.string.vn_r_due_date
        VaaniKey.ASK_LAST_PERIOD -> LocR.string.vn_r_ask_last_period
        VaaniKey.DATE_NOT_USABLE -> LocR.string.vn_r_date_not_usable
        VaaniKey.EXPLAIN -> LocR.string.vn_r_explain
        VaaniKey.HELP -> LocR.string.vn_r_help
        VaaniKey.NOT_UNDERSTOOD -> LocR.string.vn_r_not_understood
        VaaniKey.SAY_AGAIN -> LocR.string.vn_r_say_again
        VaaniKey.CANCELLED -> LocR.string.vn_r_cancelled
        VaaniKey.NOTHING_SAVED -> LocR.string.vn_r_nothing_saved
        VaaniKey.NOTHING_TO_CANCEL -> LocR.string.vn_r_nothing_to_cancel
        VaaniKey.SAY_YES_OR_NO -> LocR.string.vn_r_yes_or_no
        VaaniKey.FAILED -> LocR.string.vn_r_failed
        VaaniKey.DANGER -> LocR.string.vn_r_danger
        VaaniKey.ASKING_BOOK -> LocR.string.vn_r_asking_book
        VaaniKey.STOPPED -> LocR.string.vn_r_stopped
        VaaniKey.NOTHING_TO_REPEAT -> LocR.string.vn_r_nothing_to_repeat
    }
    // "This is X." is followed by what can be done on X.
    val shown: List<Any> = if (key == VaaniKey.EXPLAIN) {
        val screen = args.first() as VaaniScreen
        listOf(context.getString(screen.nameRes), context.getString(screen.helpRes))
    } else {
        args.map { arg ->
            when (arg) {
                is VaaniScreen -> context.getString(arg.nameRes)
                is VaaniFilter -> context.getString(arg.nameRes)
                is VaaniVisitKind -> context.getString(arg.nameRes)
                is VaaniSetting -> context.getString(arg.nameRes)
                is VaaniLanguageName -> context.getString(languageNameRes(arg.code))
                is VaaniDate -> DateFormat.getDateInstance(DateFormat.LONG, Locale.forLanguageTag(language))
                    .format(Date(arg.epochMillis))
                else -> arg
            }
        }
    }
    return context.getString(template, *shown.toTypedArray())
}

private val VaaniScreen.nameRes: Int
    get() = when (this) {
        VaaniScreen.HOME -> LocR.string.vn_s_home
        VaaniScreen.TODAY -> LocR.string.vn_s_today
        VaaniScreen.ASK -> LocR.string.vn_s_ask
        VaaniScreen.LEARN -> LocR.string.vn_s_learn
        VaaniScreen.DEVICE -> LocR.string.vn_s_device
        VaaniScreen.EMERGENCY -> LocR.string.vn_s_emergency
        VaaniScreen.OUTBOX -> LocR.string.vn_s_outbox
        VaaniScreen.FAMILIES -> LocR.string.vn_s_families
        VaaniScreen.FAMILY -> LocR.string.vn_s_family
        VaaniScreen.PROFILE -> LocR.string.vn_s_profile
        VaaniScreen.PROTOCOLS -> LocR.string.vn_s_protocols
        VaaniScreen.LANGUAGE -> LocR.string.vn_s_language
        VaaniScreen.CALCULATORS -> LocR.string.vn_s_calculators
        VaaniScreen.CARE -> LocR.string.vn_s_care
        VaaniScreen.AI_MODEL -> LocR.string.vn_s_ai_model
    }

private val VaaniScreen.helpRes: Int
    get() = when (this) {
        VaaniScreen.HOME -> LocR.string.vn_h_home
        VaaniScreen.TODAY -> LocR.string.vn_h_today
        VaaniScreen.ASK -> LocR.string.vn_h_ask
        VaaniScreen.LEARN -> LocR.string.vn_h_learn
        VaaniScreen.DEVICE -> LocR.string.vn_h_device
        VaaniScreen.EMERGENCY -> LocR.string.vn_h_emergency
        VaaniScreen.OUTBOX -> LocR.string.vn_h_outbox
        VaaniScreen.FAMILIES -> LocR.string.vn_h_families
        VaaniScreen.FAMILY -> LocR.string.vn_h_family
        else -> LocR.string.vn_h_other
    }

internal val VaaniFilter.nameRes: Int
    get() = when (this) {
        VaaniFilter.ALL -> LocR.string.vn_f_all
        VaaniFilter.PREGNANCY -> LocR.string.vn_f_pregnancy
        VaaniFilter.NEWBORN -> LocR.string.vn_f_newborn
        VaaniFilter.IMMUNISATION -> LocR.string.vn_f_immunisation
        VaaniFilter.HYPERTENSION -> LocR.string.vn_f_hypertension
        VaaniFilter.DIABETES -> LocR.string.vn_f_diabetes
        VaaniFilter.OVERDUE -> LocR.string.vn_f_overdue
        VaaniFilter.URGENT -> LocR.string.vn_f_urgent
        VaaniFilter.PENDING -> LocR.string.vn_f_pending
        VaaniFilter.COMPLETED -> LocR.string.vn_f_completed
    }

private val VaaniVisitKind.nameRes: Int
    get() = when (this) {
        VaaniVisitKind.PREGNANCY -> LocR.string.vn_k_pregnancy
        VaaniVisitKind.NEWBORN -> LocR.string.vn_k_newborn
        VaaniVisitKind.IMMUNISATION -> LocR.string.vn_k_immunisation
        VaaniVisitKind.FOLLOWUP -> LocR.string.vn_k_followup
        VaaniVisitKind.NUTRITION -> LocR.string.vn_k_nutrition
        VaaniVisitKind.POSTNATAL -> LocR.string.vn_k_postnatal
    }

private val VaaniSetting.nameRes: Int
    get() = when (this) {
        VaaniSetting.DARK_THEME -> LocR.string.vn_t_dark
        VaaniSetting.LIGHT_THEME -> LocR.string.vn_t_light
        VaaniSetting.BIG_TEXT, VaaniSetting.BIG_TEXT_OFF -> LocR.string.vn_t_big_text
        VaaniSetting.BATTERY_SAVER, VaaniSetting.BATTERY_SAVER_OFF -> LocR.string.vn_t_battery
    }

internal fun languageNameRes(code: String): Int = when (code) {
    "te" -> LocR.string.vn_l_te
    "hi" -> LocR.string.vn_l_hi
    else -> LocR.string.vn_l_en
}
