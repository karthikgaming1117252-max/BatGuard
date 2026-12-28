package com.karthik.batguard.dsp

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

data class GoertzelResult(
    val magnitude: Double,
    val phaseRad: Double,
    val real: Double,
    val imag: Double
)

class GoertzelAnalyzer(
    val sampleRate: Int,
    val targetFreqHz: Double,
    val frameSize: Int,
    useHannWindow: Boolean = true
) {
    private val omega: Double = 2.0 * PI * targetFreqHz / sampleRate
    private val cosOmega: Double = cos(omega)
    private val sinOmega: Double = sin(omega)
    private val coeff: Double = 2.0 * cosOmega

    private val window: DoubleArray = DoubleArray(frameSize) { n ->
        if (useHannWindow) {
            0.5 * (1.0 - cos(2.0 * PI * n / (frameSize - 1).coerceAtLeast(1)))
        } else {
            1.0
        }
    }

    private val normFactor: Double = (window.sum() / 2.0).coerceAtLeast(1.0)

    /** Expected carrier phase advance over one frame of [frameSize] samples. */
    val expectedPhaseStepRad: Double = wrapAngle(2.0 * PI * targetFreqHz * frameSize / sampleRate)

    fun analyze(samples: FloatArray, offset: Int = 0, length: Int = frameSize): GoertzelResult {
        val count = minOf(length, frameSize, samples.size - offset)
        if (count <= 0) {
            return GoertzelResult(0.0, 0.0, 0.0, 0.0)
        }
        var s0: Double
        var s1 = 0.0
        var s2 = 0.0

        for (i in 0 until count) {
            val x = samples[offset + i].toDouble() * window[i]
            s0 = x + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }

        val real = s1 - s2 * cosOmega
        val imag = s2 * sinOmega
        val magnitude = sqrt(real * real + imag * imag) / normFactor
        val phase = atan2(imag, real)
        return GoertzelResult(
            magnitude = magnitude,
            phaseRad = phase,
            real = real / normFactor,
            imag = imag / normFactor
        )
    }

    companion object {
        fun wrapAngle(angleRad: Double): Double {
            var a = angleRad % (2.0 * PI)
            if (a > PI) a -= 2.0 * PI
            if (a < -PI) a += 2.0 * PI
            return a
        }

        fun computeNoiseFloor(
            samples: FloatArray,
            sampleRate: Int,
            targetFreqHz: Double,
            frameSize: Int = samples.size
        ): Double {
            val offsets = doubleArrayOf(-650.0, -350.0, 350.0, 650.0)
            var sum = 0.0
            var count = 0
            for (delta in offsets) {
                val freq = targetFreqHz + delta
                if (freq > 1000.0 && freq < sampleRate / 2.0 - 500.0) {
                    val analyzer = GoertzelAnalyzer(sampleRate, freq, frameSize)
                    sum += analyzer.analyze(samples).magnitude
                    count++
                }
            }
            return if (count > 0) sum / count else 1e-9
        }

        fun computeSnrDb(signalMagnitude: Double, noiseMagnitude: Double): Double {
            val sig = signalMagnitude.coerceAtLeast(1e-9)
            val noise = noiseMagnitude.coerceAtLeast(1e-9)
            return 20.0 * log10(sig / noise)
        }
    }
}
