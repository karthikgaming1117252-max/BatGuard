package com.karthik.batguard.dsp

data class FrequencyCandidateResult(
    val frequencyHz: Int,
    val signalMagnitude: Double,
    val noiseMagnitude: Double,
    val snrDb: Double
)

data class FrequencySelectionResult(
    val selectedFrequencyHz: Int,
    val bestSnrDb: Double,
    val isWeakUltrasonicSupport: Boolean,
    val candidates: List<FrequencyCandidateResult>
)

object FrequencySelector {
    const val MIN_FREQ_HZ = 17000
    const val MAX_FREQ_HZ = 20000
    const val STEP_HZ = 250
    const val WEAK_SNR_THRESHOLD_DB = 6.0

    fun candidateFrequencies(): List<Int> {
        val list = mutableListOf<Int>()
        var f = MIN_FREQ_HZ
        while (f <= MAX_FREQ_HZ) {
            list.add(f)
            f += STEP_HZ
        }
        return list
    }

    fun selectBest(candidates: List<FrequencyCandidateResult>): FrequencySelectionResult {
        require(candidates.isNotEmpty()) { "Candidate list must not be empty" }
        val best = candidates.maxBy { it.snrDb }
        return FrequencySelectionResult(
            selectedFrequencyHz = best.frequencyHz,
            bestSnrDb = best.snrDb,
            isWeakUltrasonicSupport = best.snrDb < WEAK_SNR_THRESHOLD_DB,
            candidates = candidates
        )
    }

    fun formatKhz(freqHz: Int): String {
        val khz = freqHz / 1000.0
        return String.format(java.util.Locale.US, "%.2f kHz", khz)
    }
}
