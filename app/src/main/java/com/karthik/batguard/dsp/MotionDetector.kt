package com.karthik.batguard.dsp

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class BaselineProfile(
    val meanMagnitude: Double,
    val magStdDev: Double,
    val phaseDeltaStdDev: Double,
    val baselineScore: Double
)

sealed interface CalibrationOutcome {
    data class Success(val profile: BaselineProfile) : CalibrationOutcome
    data class TooMuchMovement(val observedVariation: Double) : CalibrationOutcome
    data object NoSignal : CalibrationOutcome
}

data class MotionFrameOutput(
    val rawScore: Double,
    val smoothedScore: Double,
    val baselineScore: Double,
    val threshold: Double,
    val isAboveThreshold: Boolean,
    val motionConfirmed: Boolean,
    val inCooldown: Boolean,
    val cooldownRemainingMs: Long
)

class MotionDetector(
    private val expectedPhaseStepRad: Double,
    private val smoothingAlpha: Double = 0.25,
    var confirmationWindowMs: Long = 400L,
    var cooldownDurationMs: Long = 10_000L,
    var sensitivity: Float = 0.6f
) {
    private val calibrationMagnitudes = mutableListOf<Double>()
    private val calibrationPhaseDeltas = mutableListOf<Double>()
    private var prevPhaseRad: Double? = null

    var baseline: BaselineProfile? = null
        private set

    private var smoothedScore: Double = 0.0
    private var aboveThresholdSinceMs: Long? = null
    private var cooldownUntilMs: Long = 0L

    fun resetCalibration() {
        calibrationMagnitudes.clear()
        calibrationPhaseDeltas.clear()
        prevPhaseRad = null
        baseline = null
        smoothedScore = 0.0
        aboveThresholdSinceMs = null
        cooldownUntilMs = 0L
    }

    fun addCalibrationSample(result: GoertzelResult) {
        calibrationMagnitudes.add(result.magnitude)
        val prev = prevPhaseRad
        if (prev != null) {
            val delta = abs(GoertzelAnalyzer.wrapAngle(result.phaseRad - prev - expectedPhaseStepRad))
            calibrationPhaseDeltas.add(delta)
        }
        prevPhaseRad = result.phaseRad
    }

    fun finishCalibration(): CalibrationOutcome {
        if (calibrationMagnitudes.size < 5) {
            return CalibrationOutcome.NoSignal
        }
        val meanMag = calibrationMagnitudes.average()
        if (meanMag < 1e-5) {
            return CalibrationOutcome.NoSignal
        }

        val magVariance = calibrationMagnitudes
            .map { (it - meanMag) * (it - meanMag) }
            .average()
        val magStd = sqrt(magVariance)

        val phaseStd = if (calibrationPhaseDeltas.isNotEmpty()) {
            val meanPhaseDelta = calibrationPhaseDeltas.average()
            val pVar = calibrationPhaseDeltas
                .map { (it - meanPhaseDelta) * (it - meanPhaseDelta) }
                .average()
            sqrt(pVar).coerceAtLeast(meanPhaseDelta)
        } else {
            0.05
        }

        val relativeMagVariation = magStd / meanMag
        if (relativeMagVariation > 0.28 || phaseStd > 0.90) {
            return CalibrationOutcome.TooMuchMovement(
                observedVariation = max(relativeMagVariation, phaseStd)
            )
        }

        val safeMagStd = max(magStd, meanMag * 0.015)
        val safePhaseStd = max(phaseStd, 0.05)

        // Compute baseline score across calibration frames so baselineScore reflects natural room floor
        var calPrevPhase: Double? = null
        val calScores = mutableListOf<Double>()
        for (i in calibrationMagnitudes.indices) {
            val magDev = abs(calibrationMagnitudes[i] - meanMag) / safeMagStd
            val phaseDev = if (i > 0 && i - 1 < calibrationPhaseDeltas.size) {
                calibrationPhaseDeltas[i - 1] / safePhaseStd
            } else {
                0.0
            }
            calScores.add(0.55 * magDev + 0.45 * phaseDev)
        }
        val baseScore = (calScores.average()).coerceIn(0.4, 2.0)

        val profile = BaselineProfile(
            meanMagnitude = meanMag,
            magStdDev = safeMagStd,
            phaseDeltaStdDev = safePhaseStd,
            baselineScore = baseScore
        )
        baseline = profile
        smoothedScore = baseScore
        aboveThresholdSinceMs = null
        return CalibrationOutcome.Success(profile)
    }

    fun setBaselineForTest(profile: BaselineProfile) {
        baseline = profile
        smoothedScore = profile.baselineScore
        aboveThresholdSinceMs = null
    }

    fun currentThreshold(): Double {
        val base = baseline?.baselineScore ?: 1.0
        return computeThreshold(base, sensitivity)
    }

    fun processFrame(result: GoertzelResult, timestampMs: Long): MotionFrameOutput {
        val profile = baseline ?: BaselineProfile(
            meanMagnitude = result.magnitude.coerceAtLeast(1e-4),
            magStdDev = (result.magnitude * 0.02).coerceAtLeast(1e-5),
            phaseDeltaStdDev = 0.06,
            baselineScore = 1.0
        )

        val magDev = abs(result.magnitude - profile.meanMagnitude) / profile.magStdDev
        val prev = prevPhaseRad
        val phaseDev = if (prev != null) {
            val delta = abs(GoertzelAnalyzer.wrapAngle(result.phaseRad - prev - expectedPhaseStepRad))
            delta / profile.phaseDeltaStdDev
        } else {
            0.0
        }
        prevPhaseRad = result.phaseRad

        val rawScore = (0.55 * magDev + 0.45 * phaseDev).coerceAtMost(25.0)
        smoothedScore = smoothingAlpha * rawScore + (1.0 - smoothingAlpha) * smoothedScore

        val threshold = computeThreshold(profile.baselineScore, sensitivity)
        val inCooldown = timestampMs < cooldownUntilMs
        val cooldownRemaining = if (inCooldown) cooldownUntilMs - timestampMs else 0L

        val isAbove = smoothedScore >= threshold
        var confirmed = false

        if (inCooldown) {
            aboveThresholdSinceMs = null
        } else if (isAbove) {
            val since = aboveThresholdSinceMs
            if (since == null) {
                aboveThresholdSinceMs = timestampMs
            } else if (timestampMs - since >= confirmationWindowMs) {
                confirmed = true
                cooldownUntilMs = timestampMs + cooldownDurationMs
                aboveThresholdSinceMs = null
            }
        } else {
            aboveThresholdSinceMs = null
        }

        return MotionFrameOutput(
            rawScore = rawScore,
            smoothedScore = smoothedScore,
            baselineScore = profile.baselineScore,
            threshold = threshold,
            isAboveThreshold = isAbove,
            motionConfirmed = confirmed,
            inCooldown = inCooldown,
            cooldownRemainingMs = cooldownRemaining
        )
    }

    fun clearCooldown() {
        cooldownUntilMs = 0L
        aboveThresholdSinceMs = null
    }

    companion object {
        /**
         * Higher sensitivity (closer to 1.0) produces a lower multiplier so smaller disturbances trigger.
         * Sensitivity 1.0 -> 2.0x baseline; Sensitivity 0.5 -> 4.0x; Sensitivity 0.1 -> 7.2x.
         */
        fun sensitivityToMultiplier(sensitivity: Float): Double {
            val clamped = sensitivity.coerceIn(0.05f, 1.0f).toDouble()
            return 2.0 + (1.0 - clamped) * 5.8
        }

        fun computeThreshold(baselineScore: Double, sensitivity: Float): Double {
            return baselineScore * sensitivityToMultiplier(sensitivity)
        }
    }
}
