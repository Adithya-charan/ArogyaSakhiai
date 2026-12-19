package com.hc05.companion.anm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.hc05.companion.core.database.HcDatabase
import com.hc05.companion.network.NetworkController
import kotlinx.coroutines.flow.MutableStateFlow

/** Glue between the stored referrals, the ledger, the alarm service and the screens. */
object AnmAlarms {
    const val CHANNEL_ALARM = "anm_emergency_alarm"; const val CHANNEL_LINK = "anm_link"; const val CHANNEL_QUIET = "anm_followups"
    const val ALARM_NOTIFICATION = 7101; const val LINK_NOTIFICATION = 7102; const val QUIET_NOTIFICATION = 7103; const val ESCALATION_NOTIFICATION = 7104
    val events = MutableStateFlow<List<AlertEvent>>(emptyList())

    fun ledger(c: Context) = AlarmLedger(PrefsKv(c, "events"))
    fun publish(c: Context) { events.value = ledger(c).events() }

    fun ensureChannels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val m = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        m.createNotificationChannel(NotificationChannel(CHANNEL_ALARM, "Emergency alarm", NotificationManager.IMPORTANCE_HIGH).apply { description = "Critical ASHA emergencies awaiting acknowledgement"; setSound(null, null); enableVibration(false) })
        m.createNotificationChannel(NotificationChannel(CHANNEL_LINK, "ASHA link", NotificationManager.IMPORTANCE_LOW))
        m.createNotificationChannel(NotificationChannel(CHANNEL_QUIET, "Follow-ups and escalation", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** Reads referrals addressed to this ANM and records the new ones. Safe to call repeatedly: a referral id is recorded once. */
    fun scan(c: Context) {
        val me = AccountStore.workerId.value.ifEmpty { return }
        val dao = HcDatabase.getInstance(c).networkDao()
        val onDuty = AccountStore.isOnDuty(c); val ledger = ledger(c); var alarm = false; var quiet = false
        dao.referrals().filter { it.recipientWorkerId == me }.sortedBy { it.createdAt }.forEach { r ->
            when (ledger.record(r.referralId, r.memberRef, r.protocolSection, r.reason, r.creatorWorkerId, r.urgent, r.updatedAt, onDuty)) { Recorded.NEW_ALARM -> alarm = true; Recorded.NEW_QUIET -> quiet = true; Recorded.DUPLICATE -> {} }
            if (r.status == "ACKNOWLEDGED" || r.status == "REVIEWED") ledger.syncAcknowledged(r.referralId, r.updatedAt)
        }
        publish(c)
        if (quiet) notifyQuiet(c, ledger)
        if (alarm || ledger.alarming().isNotEmpty()) EmergencyAlarmService.evaluate(c)
    }

    /** Generic text only: a confidential follow-up never names its subject or reason in a notification. */
    private fun notifyQuiet(c: Context, ledger: AlarmLedger) {
        ensureChannels(c)
        val pending = ledger.events().filter { it.state == AlertState.AWAITING && !it.alarmed }
        if (pending.isEmpty()) return
        val offDutyEmergency = pending.any { it.category == AlertCategory.EMERGENCY }
        val text = if (offDutyEmergency) "An emergency referral arrived while you are not on duty. Open the app." else "A new referral is waiting in the app."
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(QUIET_NOTIFICATION,
            NotificationCompat.Builder(c, CHANNEL_QUIET).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("AarogyaMitra").setContentText(text).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).build())
    }

    /** Only called from the ANM's own ACKNOWLEDGE button. Stops this emergency's alarm and queues the encrypted acknowledgement for the ASHA. */
    fun acknowledge(c: Context, emergencyId: String) {
        val ledger = ledger(c)
        val event = ledger.events().firstOrNull { it.emergencyId == emergencyId } ?: return
        if (ledger.acknowledge(emergencyId, System.currentTimeMillis())) NetworkController.shared(c).acknowledge(event.referralId)
        publish(c); EmergencyAlarmService.evaluate(c)
    }

    /** Records that the configured wait passed. The emergency stays pending and the alarm keeps sounding until a valid acknowledgement. */
    fun escalateDue(c: Context) {
        val ledger = ledger(c); val now = System.currentTimeMillis()
        val due = ledger.dueForEscalation(now, AccountStore.escalateAfterMinutes(c) * 60_000L)
        if (due.isEmpty()) return
        ensureChannels(c)
        due.forEach { ledger.markEscalated(it.emergencyId, now) }
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ESCALATION_NOTIFICATION,
            NotificationCompat.Builder(c, CHANNEL_QUIET).setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle("Escalation due").setContentText("${due.size} emergency alert(s) not acknowledged. Contact the backup ANM or Medical Officer.").setPriority(NotificationCompat.PRIORITY_HIGH).build())
    }
}
