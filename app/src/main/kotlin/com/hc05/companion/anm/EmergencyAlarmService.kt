package com.hc05.companion.anm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.hc05.companion.MainActivity
import kotlin.math.PI
import kotlin.math.sin

/** A two-tone rising siren generated in code: no audio asset, plays on the ALARM stream, repeats until stopped. */
class SirenPlayer(private val context: Context) {
    private var track: AudioTrack? = null
    private var vibrator: Vibrator? = null
    val playing get() = track != null

    fun start() {
        if (track != null) return
        val rate = 22050; val seconds = 1.6; val n = (rate * seconds).toInt(); val pcm = ShortArray(n); var phase = 0.0
        for (i in 0 until n) { val t = i / n.toDouble(); val freq = 650.0 + 700.0 * (if (t < 0.5) t * 2 else 2 - t * 2); phase += 2 * PI * freq / rate; pcm[i] = (sin(phase) * 0.95 * Short.MAX_VALUE).toInt().toShort() }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val fmt = AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val t = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(fmt).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
        t.write(pcm, 0, n); t.setLoopPoints(0, n, -1)
        // Raise the alarm stream to its maximum for the duration; Android does not allow overriding Do Not Disturb or a muted ringer policy.
        (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).let { am -> runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) } }
        t.play(); track = t
        vibrator = if (Build.VERSION.SDK_INT >= 31) (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
        runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 400), 0), attrs) }
    }

    fun stop() { runCatching { track?.stop(); track?.release() }; track = null; runCatching { vibrator?.cancel() }; vibrator = null }
}

/**
 * Foreground service that owns the alarm. It reads the persistent ledger, so after a process restart it resumes any
 * emergency still awaiting acknowledgement (when Android lets the service start). It does not survive a force stop or a power-off.
 */
class EmergencyAlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var siren: SirenPlayer
    private val tick = object : Runnable { override fun run() { evaluate(); handler.postDelayed(this, 15_000) } }

    override fun onCreate() { super.onCreate(); siren = SirenPlayer(this); AnmAlarms.ensureChannels(this) }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val first = AnmAlarms.ledger(this).alarming()
        startForegroundCompat(notification(first.size))
        handler.removeCallbacks(tick); tick.run()
        return START_STICKY
    }

    private fun evaluate() {
        val ledger = AnmAlarms.ledger(this)
        AnmAlarms.escalateDue(this)
        val awaiting = ledger.alarming()
        if (awaiting.isEmpty()) { siren.stop(); handler.removeCallbacks(tick); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return }
        siren.start()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(AnmAlarms.ALARM_NOTIFICATION, notification(awaiting.size))
        AnmAlarms.publish(this)
    }

    private fun notification(count: Int): Notification {
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("anm_open_alerts", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, AnmAlarms.CHANNEL_ALARM).setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("CRITICAL EMERGENCY ALERT").setContentText(if (count <= 1) "Awaiting ANM acknowledgement" else "$count emergencies awaiting acknowledgement")
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setContentIntent(open).build()
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= 29) startForeground(AnmAlarms.ALARM_NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(AnmAlarms.ALARM_NOTIFICATION, n)
    }

    override fun onDestroy() { handler.removeCallbacks(tick); siren.stop(); super.onDestroy() }

    companion object { fun evaluate(c: Context) { ContextCompat.startForegroundService(c, Intent(c, EmergencyAlarmService::class.java)) } }
}

/** Keeps the receiving server alive while the ANM app is in the background so a referral can still arrive. */
class AnmLinkService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AnmAlarms.ensureChannels(this)
        val n = NotificationCompat.Builder(this, AnmAlarms.CHANNEL_LINK).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("ANM link is listening").setContentText("Waiting for ASHA referrals over the direct Wi-Fi link").setOngoing(true).setPriority(NotificationCompat.PRIORITY_LOW).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(AnmAlarms.LINK_NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) else startForeground(AnmAlarms.LINK_NOTIFICATION, n)
        val ctx = applicationContext
        com.hc05.companion.network.NetworkController.shared(ctx).startServing { AnmAlarms.scan(ctx) }
        return START_STICKY
    }
    override fun onDestroy() { com.hc05.companion.network.NetworkController.shared(applicationContext).stopLanServer(); super.onDestroy() }
    companion object { fun start(c: Context) { ContextCompat.startForegroundService(c, Intent(c, AnmLinkService::class.java)) }; fun stop(c: Context) { c.stopService(Intent(c, AnmLinkService::class.java)) } }
}
