package com.karthik.batguard.audio

enum class GuardStatus {
    IDLE,
    TESTING_FREQUENCY,
    CALIBRATING,
    CALIBRATION_FAILED,
    GUARDING,
    MOTION_DETECTED,
    ALARM,
    COOLDOWN,
    ERROR
}

data class SignalPoint(
    val timestampMs: Long,
    val motionScore: Double,
    val threshold: Double,
    val baseline: Double
)

data class SignalTelemetry(
    val signalStrength: Double = 0.0,
    val noiseLevel: Double = 0.0,
    val snrDb: Double = 0.0,
    val motionScore: Double = 0.0,
    val rawScore: Double = 0.0,
    val baselineLevel: Double = 1.0,
    val threshold: Double = 3.5,
    val audioSourceUsed: String = "Not started",
    val sampleRateHz: Int = 48000,
    val disabledEffects: List<String> = emptyList(),
    val weakUltrasonicWarning: Boolean = false,
    val history: List<SignalPoint> = emptyList()
)

data class GuardRuntimeState(
    val status: GuardStatus = GuardStatus.IDLE,
    val selectedFrequencyHz: Int = 18500,
    val sweepProgress: Float = 0f,
    val sweepCurrentFreqHz: Int = 0,
    val calibrationRemainingSec: Int = 0,
    val cooldownRemainingSec: Int = 0,
    val errorMessage: String? = null,
    val calibrationWarning: String? = null,
    val telemetry: SignalTelemetry = SignalTelemetry()
)
