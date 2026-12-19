package com.hc05.companion.emergency

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

/** Reads what Android tells any app without asking for a permission. It never places a call and never sends anything. */
fun Context.readPhoneLink(): PhoneLink = runCatching {
    val manager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    val hasTelephony = manager != null && packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
    if (manager == null || !hasTelephony) return@runCatching PhoneLink.NO_TELEPHONY

    val airplane = Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    val sims = if (Build.VERSION.SDK_INT >= 26) {
        @Suppress("DEPRECATION")
        (0 until manager.phoneCount.coerceAtLeast(1)).map { manager.getSimState(it) }
    } else {
        listOf(manager.simState)
    }
    // On a two-SIM phone the operator that matters is the one calls go out on.
    val voice = SubscriptionManager.getDefaultVoiceSubscriptionId()
    val operator = (if (voice != SubscriptionManager.INVALID_SUBSCRIPTION_ID) manager.createForSubscriptionId(voice) else manager).networkOperator
    PhoneLink.classify(true, airplane, sims, operator)
}.getOrDefault(PhoneLink.UNKNOWN)
