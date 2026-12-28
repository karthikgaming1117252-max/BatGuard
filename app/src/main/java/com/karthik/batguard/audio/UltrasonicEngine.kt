package com.karthik.batguard.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.util.Log
import com.karthik.batguard.dsp.CalibrationOutcome
import com.karthik.batguard.dsp.FrequencyCandidateResult
import com.karthik.batguard.dsp.FrequencySelectionResult
import com.karthik.batguard.dsp.FrequencySelector
import com.karthik.batguard.dsp.GoertzelAnalyzer
import com.karthik.batguard.dsp.MotionDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.ArrayDeque
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.sin

class UltrasonicEngine(
    private val context: Context,
    private val onFrequencySelected: (FrequencySelectionResult) -> Unit,
    private val onMotionConfirmed: (motionScore: Double, frequencyHz: Int) -> Unit
) {
    companion object {
        private const val TAG = "BatGuardUltrasonic"
        private const val FRAME_SIZE = 2048
        private const val HISTORY_CAPACITY = 90
    }

    private val _state = MutableStateFlow(GuardRuntimeState())
    val state: StateFlow<GuardRuntimeState> = _state.asStateFlow()

    @Volatile
    private var running = false

    @Volatile
    private var currentFreqHz: Double = 18500.0

    @Volatile
    private var toneVolume: Float = 0.35f

    @Volatile
    private var sensitivity: Float = 0.6f

    @Volatile
    private var calibrationDurationMs: Long = 5000L

    @Volatile
    private var cooldownDurationMs: Long = 10_000L

    @Volatile
    private var triggerRecalibrate = false

    @Volatile
    private var triggerFrequencySweep = false

    @Volatile
    private var alarmActive = false

    private var txThread: Thread? = null
    private var rxThread: Thread? = null

    private var audioTrack: AudioTrack? = null
    private var audioRecord: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    private val historyBuffer = ArrayDeque<SignalPoint>(HISTORY_CAPACITY)

    fun updateSettings(
        toneVolume: Float,
        sensitivity: Float,
        calibrationDurationSec: Int,
        cooldownDurationSec: Int
    ) {
        this.toneVolume = toneVolume.coerceIn(0.05f, 0.9f)
        this.sensitivity = sensitivity.coerceIn(0.05f, 1.0f)
        this.calibrationDurationMs = (calibrationDurationSec.coerceIn(3, 15)) * 1000L
        this.cooldownDurationMs = (cooldownDurationSec.coerceIn(3, 60)) * 1000L
    }

    fun setAlarmActive(active: Boolean) {
        alarmActive = active
        if (!active && running) {
            _state.update {
                if (it.status == GuardStatus.ALARM || it.status == GuardStatus.MOTION_DETECTED) {
                    it.copy(status = if (it.cooldownRemainingSec > 0) GuardStatus.COOLDOWN else GuardStatus.GUARDING)
                } else it
            }
        }
    }

    fun requestRecalibrate() {
        triggerRecalibrate = true
    }

    fun requestFrequencySweep() {
        triggerFrequencySweep = true
    }

    fun start(
        savedFrequencyHz: Int?,
        forceSweep: Boolean = false
    ) {
        if (running) return
        running = true
        historyBuffer.clear()

        val sampleRate = selectSampleRate()
        val initialFreq = savedFrequencyHz ?: 18500
        currentFreqHz = initialFreq.toDouble()
        triggerFrequencySweep = forceSweep || savedFrequencyHz == null
        triggerRecalibrate = false

        val rxResult = createAudioRecord(sampleRate)
        if (rxResult == null) {
            running = false
            _state.update {
                it.copy(
                    status = GuardStatus.ERROR,
                    errorMessage = "Unable to initialize microphone for ultrasonic capture."
                )
            }
            return
        }

        val (record, sourceName, disabledEffects) = rxResult
        val track = createAudioTrack(sampleRate)
        if (track == null) {
            releaseAudioResources(record, null)
            running = false
            _state.update {
                it.copy(
                    status = GuardStatus.ERROR,
                    errorMessage = "Unable to initialize speaker output for ultrasonic tone."
                )
            }
            return
        }

        this.audioRecord = record
        this.audioTrack = track

        _state.update {
            it.copy(
                status = if (triggerFrequencySweep) GuardStatus.TESTING_FREQUENCY else GuardStatus.CALIBRATING,
                selectedFrequencyHz = initialFreq,
                errorMessage = null,
                calibrationWarning = null,
                telemetry = it.telemetry.copy(
                    audioSourceUsed = sourceName,
                    sampleRateHz = sampleRate,
                    disabledEffects = disabledEffects,
                    history = emptyList()
                )
            )
        }

        startThreads(sampleRate, track, record)
    }

    fun stop(reasonError: String? = null) {
        running = false
        alarmActive = false
        try {
            txThread?.join(500)
        } catch (_: InterruptedException) {
        }
        try {
            rxThread?.join(500)
        } catch (_: InterruptedException) {
        }
        txThread = null
        rxThread = null
        releaseAudioResources(audioRecord, audioTrack)
        audioRecord = null
        audioTrack = null

        _state.update {
            if (reasonError != null) {
                it.copy(status = GuardStatus.ERROR, errorMessage = reasonError)
            } else {
                it.copy(
                    status = GuardStatus.IDLE,
                    calibrationRemainingSec = 0,
                    cooldownRemainingSec = 0,
                    errorMessage = null,
                    calibrationWarning = null
                )
            }
        }
    }

    private fun selectSampleRate(): Int {
        val minTrack48 = AudioTrack.getMinBufferSize(
            48000,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val minRec48 = AudioRecord.getMinBufferSize(
            48000,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        return if (minTrack48 > 0 && minRec48 > 0) 48000 else 44100
    }

    private fun createAudioTrack(sampleRate: Int): AudioTrack? {
        return try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return null
            val bufferBytes = maxOf(minBuf, FRAME_SIZE * 4)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                null
            } else {
                track
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create AudioTrack", e)
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(sampleRate: Int): Triple<AudioRecord, String, List<String>>? {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val supportsUnprocessed = audioManager
            ?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"

        val sourcesToTry = if (supportsUnprocessed) {
            listOf(
                MediaRecorder.AudioSource.UNPROCESSED to "UNPROCESSED",
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION"
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION"
            )
        }

        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return null
        val bufferBytes = maxOf(minBuf * 2, FRAME_SIZE * 4)

        for ((source, name) in sourcesToTry) {
            try {
                val record = AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
                if (record.state == AudioRecord.STATE_INITIALIZED) {
                    val disabled = disableAudioEffects(record.audioSessionId)
                    Log.i(TAG, "AudioRecord initialized: source=$name, rate=$sampleRate, disabledEffects=$disabled")
                    return Triple(record, name, disabled)
                } else {
                    record.release()
                }
            } catch (e: Exception) {
                Log.w(TAG, "AudioSource $name failed, trying fallback", e)
            }
        }
        return null
    }

    private fun disableAudioEffects(sessionId: Int): List<String> {
        val disabled = mutableListOf<String>()
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(sessionId)?.also {
                    if (it.enabled) {
                        it.enabled = false
                    }
                    disabled.add("AcousticEchoCanceler (disabled)")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not disable AEC", e)
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(sessionId)?.also {
                    if (it.enabled) {
                        it.enabled = false
                    }
                    disabled.add("NoiseSuppressor (disabled)")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not disable NS", e)
        }
        try {
            if (AutomaticGainControl.isAvailable()) {
                agc = AutomaticGainControl.create(sessionId)?.also {
                    if (it.enabled) {
                        it.enabled = false
                    }
                    disabled.add("AutomaticGainControl (disabled)")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not disable AGC", e)
        }
        if (disabled.isEmpty()) {
            disabled.add("No hardware effects active")
        }
        return disabled
    }

    private fun startThreads(sampleRate: Int, track: AudioTrack, record: AudioRecord) {
        txThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val buffer = ShortArray(FRAME_SIZE)
            var phase = 0.0
            try {
                track.play()
                while (running) {
                    val freq = currentFreqHz
                    val vol = toneVolume
                    val phaseInc = 2.0 * PI * freq / sampleRate
                    val amp = (Short.MAX_VALUE * vol).toDouble()
                    for (i in buffer.indices) {
                        buffer[i] = (sin(phase) * amp).toInt().toShort()
                        phase += phaseInc
                        if (phase >= 2.0 * PI) phase -= 2.0 * PI
                    }
                    val written = track.write(buffer, 0, buffer.size)
                    if (written < 0) {
                        Log.e(TAG, "AudioTrack write error: $written")
                        break
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "TX thread error", e)
            }
        }, "BatGuard-TX").apply { start() }

        rxThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val pcmBuffer = ShortArray(FRAME_SIZE)
            val floatBuffer = FloatArray(FRAME_SIZE)

            try {
                record.startRecording()
            } catch (e: Exception) {
                Log.e(TAG, "AudioRecord startRecording failed", e)
                stop("Simultaneous playback and recording is not supported or microphone is busy.")
                return@Thread
            }

            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                stop("Microphone failed to start recording. Another app may be using it.")
                return@Thread
            }

            var zeroReadStreak = 0
            var goertzel = GoertzelAnalyzer(sampleRate, currentFreqHz, FRAME_SIZE)
            var detector = MotionDetector(
                expectedPhaseStepRad = goertzel.expectedPhaseStepRad,
                sensitivity = sensitivity,
                cooldownDurationMs = cooldownDurationMs
            )

            while (running) {
                if (triggerFrequencySweep) {
                    triggerFrequencySweep = false
                    val sweepResult = runFrequencySweep(sampleRate, record, pcmBuffer, floatBuffer)
                    if (!running) break
                    if (sweepResult != null) {
                        currentFreqHz = sweepResult.selectedFrequencyHz.toDouble()
                        onFrequencySelected(sweepResult)
                        goertzel = GoertzelAnalyzer(sampleRate, currentFreqHz, FRAME_SIZE)
                        detector = MotionDetector(
                            expectedPhaseStepRad = goertzel.expectedPhaseStepRad,
                            sensitivity = sensitivity,
                            cooldownDurationMs = cooldownDurationMs
                        )
                        _state.update {
                            it.copy(
                                selectedFrequencyHz = sweepResult.selectedFrequencyHz,
                                telemetry = it.telemetry.copy(
                                    snrDb = sweepResult.bestSnrDb,
                                    weakUltrasonicWarning = sweepResult.isWeakUltrasonicSupport
                                )
                            )
                        }
                        triggerRecalibrate = true
                    }
                }

                if (triggerRecalibrate || detector.baseline == null) {
                    triggerRecalibrate = false
                    val ok = runCalibration(sampleRate, record, pcmBuffer, floatBuffer, goertzel, detector)
                    if (!running) break
                    if (!ok) {
                        // Wait in CALIBRATION_FAILED until user clicks Retry or stops
                        while (running && !triggerRecalibrate && !triggerFrequencySweep) {
                            Thread.sleep(100)
                        }
                        continue
                    }
                }

                val read = readFullFrame(record, pcmBuffer, floatBuffer)
                if (read <= 0) {
                    zeroReadStreak++
                    if (zeroReadStreak > 15) {
                        stop("Microphone stream interrupted (another app or call took audio focus).")
                        break
                    }
                    Thread.sleep(20)
                    continue
                }
                zeroReadStreak = 0

                val nowMs = System.currentTimeMillis()
                detector.sensitivity = sensitivity
                detector.cooldownDurationMs = cooldownDurationMs

                val res = goertzel.analyze(floatBuffer)
                val noise = GoertzelAnalyzer.computeNoiseFloor(floatBuffer, sampleRate, currentFreqHz, FRAME_SIZE)
                val snr = GoertzelAnalyzer.computeSnrDb(res.magnitude, noise)
                val frameOut = detector.processFrame(res, nowMs)

                synchronized(historyBuffer) {
                    if (historyBuffer.size >= HISTORY_CAPACITY) {
                        historyBuffer.removeFirst()
                    }
                    historyBuffer.addLast(
                        SignalPoint(
                            timestampMs = nowMs,
                            motionScore = frameOut.smoothedScore,
                            threshold = frameOut.threshold,
                            baseline = frameOut.baselineScore
                        )
                    )
                }

                if (frameOut.motionConfirmed) {
                    onMotionConfirmed(frameOut.smoothedScore, currentFreqHz.toInt())
                }

                val nextStatus = when {
                    alarmActive -> GuardStatus.ALARM
                    frameOut.motionConfirmed -> GuardStatus.MOTION_DETECTED
                    frameOut.inCooldown -> GuardStatus.COOLDOWN
                    else -> GuardStatus.GUARDING
                }

                val cooldownSec = ((frameOut.cooldownRemainingMs + 999L) / 1000L).toInt()
                val snapshotHistory = synchronized(historyBuffer) { historyBuffer.toList() }

                _state.update {
                    it.copy(
                        status = nextStatus,
                        cooldownRemainingSec = cooldownSec,
                        telemetry = it.telemetry.copy(
                            signalStrength = res.magnitude,
                            noiseLevel = noise,
                            snrDb = snr,
                            motionScore = frameOut.smoothedScore,
                            rawScore = frameOut.rawScore,
                            baselineLevel = frameOut.baselineScore,
                            threshold = frameOut.threshold,
                            history = snapshotHistory
                        )
                    )
                }
            }
        }, "BatGuard-RX").apply { start() }
    }

    private fun runFrequencySweep(
        sampleRate: Int,
        record: AudioRecord,
        pcmBuffer: ShortArray,
        floatBuffer: FloatArray
    ): FrequencySelectionResult? {
        val candidates = FrequencySelector.candidateFrequencies()
        val results = mutableListOf<FrequencyCandidateResult>()

        for ((index, freq) in candidates.withIndex()) {
            if (!running) return null
            currentFreqHz = freq.toDouble()
            _state.update {
                it.copy(
                    status = GuardStatus.TESTING_FREQUENCY,
                    sweepProgress = (index + 1).toFloat() / candidates.size.toFloat(),
                    sweepCurrentFreqHz = freq
                )
            }

            // Settle 100ms (read and discard 2 frames)
            repeat(2) {
                if (!running) return null
                readFullFrame(record, pcmBuffer, floatBuffer)
            }

            val analyzer = GoertzelAnalyzer(sampleRate, freq.toDouble(), FRAME_SIZE)
            var sigSum = 0.0
            var noiseSum = 0.0
            val measureFrames = 3
            for (m in 0 until measureFrames) {
                if (!running) return null
                val read = readFullFrame(record, pcmBuffer, floatBuffer)
                if (read <= 0) return null
                sigSum += analyzer.analyze(floatBuffer).magnitude
                noiseSum += GoertzelAnalyzer.computeNoiseFloor(
                    floatBuffer,
                    sampleRate,
                    freq.toDouble(),
                    FRAME_SIZE
                )
            }
            val avgSig = sigSum / measureFrames
            val avgNoise = noiseSum / measureFrames
            val snrDb = GoertzelAnalyzer.computeSnrDb(avgSig, avgNoise)
            results.add(
                FrequencyCandidateResult(
                    frequencyHz = freq,
                    signalMagnitude = avgSig,
                    noiseMagnitude = avgNoise,
                    snrDb = snrDb
                )
            )
        }

        return if (results.isNotEmpty()) FrequencySelector.selectBest(results) else null
    }

    private fun runCalibration(
        sampleRate: Int,
        record: AudioRecord,
        pcmBuffer: ShortArray,
        floatBuffer: FloatArray,
        goertzel: GoertzelAnalyzer,
        detector: MotionDetector
    ): Boolean {
        detector.resetCalibration()
        val startMs = System.currentTimeMillis()
        val duration = calibrationDurationMs

        // Discard 2 initial frames so tone stabilizes
        repeat(2) {
            if (!running) return false
            readFullFrame(record, pcmBuffer, floatBuffer)
        }

        while (running) {
            val elapsed = System.currentTimeMillis() - startMs
            if (elapsed >= duration) break

            val remainingSec = (((duration - elapsed) + 999L) / 1000L).toInt().coerceAtLeast(1)
            val read = readFullFrame(record, pcmBuffer, floatBuffer)
            if (read <= 0) {
                _state.update {
                    it.copy(
                        status = GuardStatus.CALIBRATION_FAILED,
                        calibrationWarning = "Microphone did not return audio frames during calibration."
                    )
                }
                return false
            }

            val res = goertzel.analyze(floatBuffer)
            val noise = GoertzelAnalyzer.computeNoiseFloor(floatBuffer, sampleRate, currentFreqHz, FRAME_SIZE)
            val snr = GoertzelAnalyzer.computeSnrDb(res.magnitude, noise)
            detector.addCalibrationSample(res)

            _state.update {
                it.copy(
                    status = GuardStatus.CALIBRATING,
                    calibrationRemainingSec = remainingSec,
                    calibrationWarning = null,
                    telemetry = it.telemetry.copy(
                        signalStrength = res.magnitude,
                        noiseLevel = noise,
                        snrDb = snr
                    )
                )
            }
        }

        if (!running) return false

        return when (val outcome = detector.finishCalibration()) {
            is CalibrationOutcome.Success -> {
                _state.update {
                    it.copy(
                        status = GuardStatus.GUARDING,
                        calibrationRemainingSec = 0,
                        calibrationWarning = null,
                        telemetry = it.telemetry.copy(
                            baselineLevel = outcome.profile.baselineScore,
                            threshold = detector.currentThreshold()
                        )
                    )
                }
                true
            }

            is CalibrationOutcome.TooMuchMovement -> {
                _state.update {
                    it.copy(
                        status = GuardStatus.CALIBRATION_FAILED,
                        calibrationRemainingSec = 0,
                        calibrationWarning = "Too much movement or acoustic disturbance detected during calibration. Keep the room still and retry."
                    )
                }
                false
            }

            CalibrationOutcome.NoSignal -> {
                _state.update {
                    it.copy(
                        status = GuardStatus.CALIBRATION_FAILED,
                        calibrationRemainingSec = 0,
                        calibrationWarning = "Ultrasonic echo could not be measured. Check speaker volume and microphone access."
                    )
                }
                false
            }
        }
    }

    private fun readFullFrame(
        record: AudioRecord,
        pcmBuffer: ShortArray,
        floatBuffer: FloatArray
    ): Int {
        var totalRead = 0
        while (running && totalRead < pcmBuffer.size) {
            val r = record.read(pcmBuffer, totalRead, pcmBuffer.size - totalRead)
            if (r <= 0) return r
            totalRead += r
        }
        for (i in 0 until totalRead) {
            floatBuffer[i] = pcmBuffer[i] / 32768.0f
        }
        return totalRead
    }

    private fun releaseAudioResources(record: AudioRecord?, track: AudioTrack?) {
        try {
            aec?.release()
        } catch (_: Exception) {
        }
        try {
            ns?.release()
        } catch (_: Exception) {
        }
        try {
            agc?.release()
        } catch (_: Exception) {
        }
        aec = null
        ns = null
        agc = null

        try {
            record?.stop()
        } catch (_: Exception) {
        }
        try {
            record?.release()
        } catch (_: Exception) {
        }
        try {
            track?.pause()
            track?.flush()
        } catch (_: Exception) {
        }
        try {
            track?.release()
        } catch (_: Exception) {
        }
    }
}
