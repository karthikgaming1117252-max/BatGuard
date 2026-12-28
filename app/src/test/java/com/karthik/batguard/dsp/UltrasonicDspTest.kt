package com.karthik.batguard.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class UltrasonicDspTest {

    @Test
    fun goertzelMeasuresGeneratedSineWaveMagnitudeAccurately() {
        val sampleRate = 48000
        val freqHz = 18500.0
        val frameSize = 2048
        val amplitude = 0.65f

        val samples = FloatArray(frameSize) { n ->
            (amplitude * sin(2.0 * PI * freqHz * n / sampleRate)).toFloat()
        }

        val onTarget = GoertzelAnalyzer(sampleRate, freqHz, frameSize).analyze(samples)
        val offTarget = GoertzelAnalyzer(sampleRate, 17250.0, frameSize).analyze(samples)

        assertEquals(amplitude.toDouble(), onTarget.magnitude, 0.03)
        assertTrue("Off-target magnitude should be much smaller", offTarget.magnitude < 0.02)

        val noise = GoertzelAnalyzer.computeNoiseFloor(samples, sampleRate, freqHz, frameSize)
        val snr = GoertzelAnalyzer.computeSnrDb(onTarget.magnitude, noise)
        assertTrue("Pure tone SNR should exceed 30 dB, was $snr", snr > 30.0)
    }

    @Test
    fun baselineThresholdCalculationAndCalibrationValidation() {
        val detector = MotionDetector(
            expectedPhaseStepRad = 0.5,
            sensitivity = 0.6f
        )

        // Quiet room calibration: steady magnitude ~0.50 with tiny noise
        repeat(40) { i ->
            val mag = 0.50 + if (i % 2 == 0) 0.002 else -0.002
            val phase = GoertzelAnalyzer.wrapAngle(i * 0.5)
            detector.addCalibrationSample(GoertzelResult(mag, phase, 0.0, 0.0))
        }

        val outcome = detector.finishCalibration()
        assertTrue(outcome is CalibrationOutcome.Success)
        val profile = (outcome as CalibrationOutcome.Success).profile

        val highSensThreshold = MotionDetector.computeThreshold(profile.baselineScore, 0.9f)
        val lowSensThreshold = MotionDetector.computeThreshold(profile.baselineScore, 0.2f)
        assertTrue(
            "Higher sensitivity must yield a lower threshold",
            highSensThreshold < lowSensThreshold
        )

        // Disturbed calibration: huge magnitude swings should fail
        val noisyDetector = MotionDetector(expectedPhaseStepRad = 0.5)
        repeat(30) { i ->
            val mag = if (i % 2 == 0) 0.20 else 0.85
            noisyDetector.addCalibrationSample(GoertzelResult(mag, 0.0, 0.0, 0.0))
        }
        val noisyOutcome = noisyDetector.finishCalibration()
        assertTrue(noisyOutcome is CalibrationOutcome.TooMuchMovement)
    }

    @Test
    fun motionConfirmationWindowIgnoresSingleFrameSpikeAndConfirmsSustainedMotion() {
        val step = 0.4
        val detector = MotionDetector(
            expectedPhaseStepRad = step,
            smoothingAlpha = 0.5,
            confirmationWindowMs = 400L,
            cooldownDurationMs = 10_000L,
            sensitivity = 0.7f
        )
        detector.setBaselineForTest(
            BaselineProfile(
                meanMagnitude = 0.50,
                magStdDev = 0.01,
                phaseDeltaStdDev = 0.05,
                baselineScore = 1.0
            )
        )

        // Single noisy spike at t=1000ms, then back to normal at t=1050ms -> must NOT confirm
        val spikeOut = detector.processFrame(GoertzelResult(0.95, 1.5, 0.0, 0.0), 1000L)
        assertFalse(spikeOut.motionConfirmed)
        val recoverOut = detector.processFrame(GoertzelResult(0.50, 0.4, 0.0, 0.0), 1050L)
        assertFalse(recoverOut.motionConfirmed)

        // Sustained disturbance from t=2000ms to t=2500ms (>= 400ms) -> MUST confirm
        var confirmed = false
        var t = 2000L
        while (t <= 2600L) {
            val out = detector.processFrame(
                GoertzelResult(0.90, GoertzelAnalyzer.wrapAngle(t * 0.01), 0.0, 0.0),
                t
            )
            if (out.motionConfirmed) {
                confirmed = true
                break
            }
            t += 50L
        }
        assertTrue("Sustained motion over confirmation window should confirm", confirmed)
    }

    @Test
    fun cooldownPreventsRepeatedAlertsUntilCooldownExpires() {
        val detector = MotionDetector(
            expectedPhaseStepRad = 0.0,
            smoothingAlpha = 0.8,
            confirmationWindowMs = 300L,
            cooldownDurationMs = 10_000L,
            sensitivity = 0.8f
        )
        detector.setBaselineForTest(
            BaselineProfile(
                meanMagnitude = 0.40,
                magStdDev = 0.01,
                phaseDeltaStdDev = 0.05,
                baselineScore = 1.0
            )
        )

        // Trigger first alert around t=1350ms
        var firstTriggerTime = -1L
        var t = 1000L
        while (t <= 2000L) {
            val out = detector.processFrame(GoertzelResult(0.90, 1.2, 0.0, 0.0), t)
            if (out.motionConfirmed) {
                firstTriggerTime = t
                break
            }
            t += 50L
        }
        assertTrue(firstTriggerTime > 0L)

        // During cooldown (e.g. +3000ms), continued disturbance must NOT confirm
        var triggeredDuringCooldown = false
        var ct = firstTriggerTime + 100L
        while (ct < firstTriggerTime + 9500L) {
            val out = detector.processFrame(GoertzelResult(0.95, 2.0, 0.0, 0.0), ct)
            assertTrue(out.inCooldown)
            if (out.motionConfirmed) triggeredDuringCooldown = true
            ct += 200L
        }
        assertFalse("Should not trigger during cooldown", triggeredDuringCooldown)

        // After cooldown expires (+10000ms), sustained motion triggers again
        var triggeredAfterCooldown = false
        var at = firstTriggerTime + 10_100L
        while (at <= firstTriggerTime + 11_000L) {
            val out = detector.processFrame(GoertzelResult(0.95, 2.5, 0.0, 0.0), at)
            if (out.motionConfirmed) {
                triggeredAfterCooldown = true
                break
            }
            at += 100L
        }
        assertTrue("Should trigger again after cooldown expires", triggeredAfterCooldown)
    }

    @Test
    fun frequencySelectionPicksBestSnrAndFlagsWeakSupport() {
        val strongCandidates = listOf(
            FrequencyCandidateResult(17500, 0.20, 0.04, 13.9),
            FrequencyCandidateResult(18750, 0.48, 0.03, 24.1),
            FrequencyCandidateResult(19750, 0.12, 0.05, 7.6)
        )
        val strongResult = FrequencySelector.selectBest(strongCandidates)
        assertEquals(18750, strongResult.selectedFrequencyHz)
        assertFalse(strongResult.isWeakUltrasonicSupport)

        val weakCandidates = listOf(
            FrequencyCandidateResult(17000, 0.04, 0.025, 4.1),
            FrequencyCandidateResult(18000, 0.03, 0.028, 0.6),
            FrequencyCandidateResult(19500, 0.02, 0.025, -1.9)
        )
        val weakResult = FrequencySelector.selectBest(weakCandidates)
        assertEquals(17000, weakResult.selectedFrequencyHz)
        assertTrue(weakResult.isWeakUltrasonicSupport)
    }
}
