package com.karthik.batguard.alerts

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.karthik.batguard.data.settings.BatGuardSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.sin

class AlertManager(private val context: Context) {
    companion object {
        private const val TAG = "BatGuardAlert"
        private const val ALARM_SAMPLE_RATE = 24000
    }

    private val _isAlarmActive = MutableStateFlow(false)
    val isAlarmActive: StateFlow<Boolean> = _isAlarmActive.asStateFlow()

    @Volatile
    private var alarmSoundRunning = false
    private var alarmThread: Thread? = null
    private var strobeJob: Job? = null
    private var autoStopJob: Job? = null
    private var torchCameraId: String? = null

    private val scope = CoroutineScope(Dispatchers.Default)

    fun triggerAlert(settings: BatGuardSettings, onAlarmStopped: () -> Unit = {}) {
        stopAlert()
        val hasActiveAlarm = settings.alarmSoundEnabled || settings.vibrationEnabled || settings.flashlightEnabled
        if (!hasActiveAlarm) {
            return
        }

        _isAlarmActive.value = true

        if (settings.alarmSoundEnabled) {
            startAlarmTone(settings.alarmVolume)
        }
        if (settings.vibrationEnabled) {
            startVibration()
        }
        if (settings.flashlightEnabled) {
            startFlashlightStrobe()
        }

        // Safety auto-silence after 20 seconds if unattended, user can also stop anytime
        autoStopJob = scope.launch {
            delay(20_000L)
            stopAlert()
            onAlarmStopped()
        }
    }

    fun stopAlert() {
        autoStopJob?.cancel()
        autoStopJob = null

        alarmSoundRunning = false
        try {
            alarmThread?.join(300)
        } catch (_: InterruptedException) {
        }
        alarmThread = null

        stopVibration()
        stopFlashlightStrobe()
        _isAlarmActive.value = false
    }

    private fun startAlarmTone(volume: Float) {
        alarmSoundRunning = true
        val clampedVol = volume.coerceIn(0.05f, 1.0f)
        alarmThread = Thread({
            val bufSamples = ALARM_SAMPLE_RATE / 10 // 100ms chunks
            val minBuf = AudioTrack.getMinBufferSize(
                ALARM_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferBytes = maxOf(minBuf, bufSamples * 2)
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(ALARM_SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                if (track.state != AudioTrack.STATE_INITIALIZED) {
                    track.release()
                    return@Thread
                }

                track.play()
                val pcm = ShortArray(bufSamples)
                var phase = 0.0
                var tick = 0
                while (alarmSoundRunning) {
                    val freq = if ((tick / 3) % 2 == 0) 920.0 else 680.0
                    val phaseInc = 2.0 * PI * freq / ALARM_SAMPLE_RATE
                    val amp = Short.MAX_VALUE * clampedVol * 0.85
                    for (i in pcm.indices) {
                        pcm[i] = (sin(phase) * amp).toInt().toShort()
                        phase += phaseInc
                        if (phase >= 2.0 * PI) phase -= 2.0 * PI
                    }
                    val written = track.write(pcm, 0, pcm.size)
                    if (written < 0) break
                    tick++
                }
            } catch (e: Exception) {
                Log.e(TAG, "Alarm tone error", e)
            } finally {
                try {
                    track?.pause()
                    track?.flush()
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }, "BatGuard-Alarm").apply { start() }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun startVibration() {
        try {
            val vibrator = getVibrator() ?: return
            if (!vibrator.hasVibrator()) return
            val pattern = longArrayOf(0, 350, 200, 350, 250)
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } catch (e: Exception) {
            Log.w(TAG, "Vibration failed", e)
        }
    }

    private fun stopVibration() {
        try {
            getVibrator()?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun startFlashlightStrobe() {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val camId = findTorchCameraId(cameraManager) ?: return
        torchCameraId = camId

        strobeJob = scope.launch {
            var on = false
            try {
                while (isActive && _isAlarmActive.value) {
                    on = !on
                    cameraManager.setTorchMode(camId, on)
                    delay(240L)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Flashlight strobe unavailable: ${e.message}")
            } finally {
                try {
                    cameraManager.setTorchMode(camId, false)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun stopFlashlightStrobe() {
        strobeJob?.cancel()
        strobeJob = null
        val camId = torchCameraId ?: return
        try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            cameraManager?.setTorchMode(camId, false)
        } catch (_: Exception) {
        }
    }

    private fun findTorchCameraId(cameraManager: CameraManager): String? {
        return try {
            cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val lens = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && lens == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) {
            null
        }
    }
}
