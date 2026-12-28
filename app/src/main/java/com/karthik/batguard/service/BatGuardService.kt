package com.karthik.batguard.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.karthik.batguard.BatGuardApp
import com.karthik.batguard.MainActivity
import com.karthik.batguard.R
import com.karthik.batguard.audio.GuardRuntimeState
import com.karthik.batguard.audio.GuardStatus
import com.karthik.batguard.audio.UltrasonicEngine
import com.karthik.batguard.camera.PhotoCaptureManager
import com.karthik.batguard.data.db.MotionEventEntity
import com.karthik.batguard.data.settings.BatGuardSettings
import com.karthik.batguard.dsp.FrequencySelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BatGuardService : LifecycleService() {

    companion object {
        private const val TAG = "BatGuardService"
        const val CHANNEL_GUARD = "batguard_guarding"
        const val CHANNEL_ALERT = "batguard_alerts"
        const val NOTIF_ID_GUARD = 1001
        const val NOTIF_ID_ALERT = 1002

        const val ACTION_START = "com.karthik.batguard.action.START"
        const val ACTION_START_SWEEP = "com.karthik.batguard.action.START_SWEEP"
        const val ACTION_STOP = "com.karthik.batguard.action.STOP"
        const val ACTION_RECALIBRATE = "com.karthik.batguard.action.RECALIBRATE"
        const val ACTION_STOP_ALARM = "com.karthik.batguard.action.STOP_ALARM"

        fun startGuard(context: Context, forceSweep: Boolean = false) {
            val intent = Intent(context, BatGuardService::class.java).apply {
                action = if (forceSweep) ACTION_START_SWEEP else ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopGuard(context: Context) {
            val intent = Intent(context, BatGuardService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun recalibrate(context: Context) {
            val intent = Intent(context, BatGuardService::class.java).apply {
                action = ACTION_RECALIBRATE
            }
            context.startService(intent)
        }

        fun stopAlarm(context: Context) {
            val intent = Intent(context, BatGuardService::class.java).apply {
                action = ACTION_STOP_ALARM
            }
            context.startService(intent)
        }
    }

    private lateinit var app: BatGuardApp
    private lateinit var engine: UltrasonicEngine
    private lateinit var photoCaptureManager: PhotoCaptureManager
    private lateinit var audioManager: AudioManager

    private var wakeLock: PowerManager.WakeLock? = null
    private var focusRequest: AudioFocusRequest? = null
    private var currentSettings = BatGuardSettings()
    private var lastNotificationStatus: GuardStatus? = null
    private var isStarted = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (isStarted) {
                    Log.w(TAG, "Audio focus lost ($change); stopping guard gracefully")
                    stopGuardingWithError("Audio focus interrupted (incoming call or another audio app active).")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        app = application as BatGuardApp
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        photoCaptureManager = PhotoCaptureManager(this)
        createNotificationChannels()

        engine = UltrasonicEngine(
            context = this,
            onFrequencySelected = { result ->
                lifecycleScope.launch(Dispatchers.IO) {
                    app.settingsRepository.saveSelectedFrequency(
                        freqHz = result.selectedFrequencyHz,
                        weakWarning = result.isWeakUltrasonicSupport
                    )
                }
            },
            onMotionConfirmed = { score, freqHz ->
                handleMotionConfirmed(score, freqHz)
            }
        )
        app.activeEngine = engine

        lifecycleScope.launch {
            app.settingsRepository.settings.collect { settings ->
                currentSettings = settings
                engine.updateSettings(
                    toneVolume = settings.toneVolume,
                    sensitivity = settings.sensitivity,
                    calibrationDurationSec = settings.calibrationDurationSec,
                    cooldownDurationSec = settings.cooldownDurationSec
                )
            }
        }

        lifecycleScope.launch {
            engine.state.collect { state ->
                app.publishGuardState(state)
                if (isStarted && state.status != lastNotificationStatus) {
                    lastNotificationStatus = state.status
                    updateForegroundNotification(state)
                }
                if (state.status == GuardStatus.ERROR) {
                    isStarted = false
                    releaseWakeLockAndFocus()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> startGuarding(forceSweep = false)
            ACTION_START_SWEEP -> {
                if (isStarted) {
                    engine.requestFrequencySweep()
                } else {
                    startGuarding(forceSweep = true)
                }
            }
            ACTION_RECALIBRATE -> {
                if (isStarted) {
                    app.alertManager.stopAlert()
                    engine.setAlarmActive(false)
                    engine.requestRecalibrate()
                } else {
                    startGuarding(forceSweep = false)
                }
            }
            ACTION_STOP_ALARM -> {
                app.alertManager.stopAlert()
                engine.setAlarmActive(false)
            }
            ACTION_STOP -> {
                stopGuarding()
            }
        }
        return START_NOT_STICKY
    }

    private fun startGuarding(forceSweep: Boolean) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            app.publishGuardState(
                GuardRuntimeState(
                    status = GuardStatus.ERROR,
                    errorMessage = "Microphone permission is required to start ultrasonic guarding."
                )
            )
            stopSelf()
            return
        }

        val notification = buildGuardNotification(app.guardState.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID_GUARD,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIF_ID_GUARD, notification)
        }

        if (isStarted) {
            if (forceSweep) engine.requestFrequencySweep()
            return
        }

        isStarted = true
        acquireWakeLockAndFocus()

        lifecycleScope.launch {
            val settings = app.settingsRepository.settings.first()
            currentSettings = settings
            engine.updateSettings(
                toneVolume = settings.toneVolume,
                sensitivity = settings.sensitivity,
                calibrationDurationSec = settings.calibrationDurationSec,
                cooldownDurationSec = settings.cooldownDurationSec
            )
            engine.start(
                savedFrequencyHz = settings.selectedFrequencyHz,
                forceSweep = forceSweep
            )
        }
    }

    private fun stopGuarding() {
        isStarted = false
        app.alertManager.stopAlert()
        engine.stop(reasonError = null)
        releaseWakeLockAndFocus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopGuardingWithError(message: String) {
        isStarted = false
        app.alertManager.stopAlert()
        engine.stop(reasonError = message)
        releaseWakeLockAndFocus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleMotionConfirmed(score: Double, frequencyHz: Int) {
        val settingsSnapshot = currentSettings
        val timestampMs = System.currentTimeMillis()

        lifecycleScope.launch(Dispatchers.IO) {
            var photoPath: String? = null
            if (settingsSnapshot.photoCaptureEnabled &&
                ContextCompat.checkSelfPermission(this@BatGuardService, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
            ) {
                photoPath = photoCaptureManager.captureEventPhoto(
                    lifecycleOwner = this@BatGuardService,
                    useFrontCamera = settingsSnapshot.useFrontCamera,
                    timestampMs = timestampMs
                )
            }

            app.database.motionEventDao().insert(
                MotionEventEntity(
                    timestampMs = timestampMs,
                    motionScore = score,
                    frequencyHz = frequencyHz,
                    sensitivity = settingsSnapshot.sensitivity,
                    photoPath = photoPath
                )
            )

            // Trigger alerts after CameraX unbinds so flashlight torch doesn't conflict
            val hasActiveAlarm = settingsSnapshot.alarmSoundEnabled ||
                settingsSnapshot.vibrationEnabled ||
                settingsSnapshot.flashlightEnabled

            if (hasActiveAlarm) {
                engine.setAlarmActive(true)
                app.alertManager.triggerAlert(settingsSnapshot) {
                    engine.setAlarmActive(false)
                }
            }

            if (settingsSnapshot.silentNotificationEnabled || hasActiveAlarm) {
                postMotionNotification(timestampMs, score, frequencyHz)
            }
        }
    }

    private fun acquireWakeLockAndFocus() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BatGuard::UltrasonicGuard")
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L) // 4-hour safety timeout
            }
        } catch (e: Exception) {
            Log.w(TAG, "WakeLock acquire failed", e)
        }

        try {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus request failed", e)
        }
    }

    private fun releaseWakeLockAndFocus() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        try {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } catch (_: Exception) {
        }
        focusRequest = null
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val guardChannel = NotificationChannel(
            CHANNEL_GUARD,
            "BatGuard Active Monitoring",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent status while BatGuard is monitoring the room."
            setShowBadge(false)
        }
        val alertChannel = NotificationChannel(
            CHANNEL_ALERT,
            "Motion Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications when ultrasonic motion is detected."
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(guardChannel)
        nm.createNotificationChannel(alertChannel)
    }

    private fun updateForegroundNotification(state: GuardRuntimeState) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID_GUARD, buildGuardNotification(state))
    }

    private fun buildGuardNotification(state: GuardRuntimeState): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BatGuardService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val freqText = FrequencySelector.formatKhz(state.selectedFrequencyHz)
        val statusText = when (state.status) {
            GuardStatus.TESTING_FREQUENCY -> "Testing ultrasonic frequencies..."
            GuardStatus.CALIBRATING -> "Calibrating room baseline (${state.calibrationRemainingSec}s)"
            GuardStatus.CALIBRATION_FAILED -> "Calibration needs retry"
            GuardStatus.GUARDING -> "Guarding room at $freqText"
            GuardStatus.MOTION_DETECTED -> "Motion detected at $freqText"
            GuardStatus.ALARM -> "ALARM ACTIVE — Motion detected"
            GuardStatus.COOLDOWN -> "Cooldown (${state.cooldownRemainingSec}s)"
            else -> "Preparing ultrasonic guard..."
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_sonar_notification)
            .setContentTitle("BatGuard")
            .setContentText(statusText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Stop Guard", stopIntent)

        if (state.status == GuardStatus.ALARM || app.alertManager.isAlarmActive.value) {
            val stopAlarmIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, BatGuardService::class.java).apply { action = ACTION_STOP_ALARM },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Stop Alarm", stopAlarmIntent)
        }

        return builder.build()
    }

    private fun postMotionNotification(timestampMs: Long, score: Double, frequencyHz: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openIntent = PendingIntent.getActivity(
            this,
            3,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_sonar_notification)
            .setContentTitle("Motion Detected")
            .setContentText(
                String.format(
                    Locale.US,
                    "At %s • Score %.2f • %s",
                    timeStr,
                    score,
                    FrequencySelector.formatKhz(frequencyHz)
                )
            )
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID_ALERT, notif)
    }

    override fun onDestroy() {
        isStarted = false
        app.alertManager.stopAlert()
        engine.stop()
        photoCaptureManager.release()
        releaseWakeLockAndFocus()
        app.activeEngine = null
        super.onDestroy()
    }
}
