package dev.peachycad.lumositty

import kotlin.math.*

const val RATE = 48000
const val HOP = 800
private const val N = 2048
const val BARS = 64

data class Spectrum(val levels: FloatArray, val volume: Float, val beat: Boolean)

// A 42.7 ms Hann window with 16.7 ms hops. Reuse FFT buffers on the audio thread.
class Analyzer {
    private val samples = DoubleArray(N)
    private val real = DoubleArray(N)
    private val imag = DoubleArray(N)
    private val window = DoubleArray(N) { .5 - .5 * cos(2 * PI * it / (N - 1)) }
    private val bins = IntArray(N / 2) { (ln(1.0 + it / 4.0) / ln(1.0 + N / 8.0) * BARS).toInt() }
    private val reversed = IntArray(N) { Integer.reverse(it) ushr Integer.numberOfLeadingZeros(N - 1) }
    private val peaks = DoubleArray(BARS)
    private val logScale = ln(21.0)
    private var baseline = 0.0
    private var refractory = 0

    fun analyze(pcm: ShortArray): Spectrum {
        require(pcm.size == HOP)
        samples.copyInto(samples, 0, HOP)
        var energy = 0.0
        for (i in pcm.indices) {
            val s = pcm[i] / 32768.0
            samples[N - HOP + i] = s
            energy += s * s
        }
        val rms = sqrt(energy / HOP)
        val beat = refractory <= 0 && rms > max(.015, baseline * 1.65)
        refractory = if (beat) 10 else refractory - 1
        baseline = baseline * .91 + rms * .09
        for (i in samples.indices) {
            val j = reversed[i]
            real[j] = samples[i] * window[i]
            imag[j] = 0.0
        }
        var length = 2
        while (length <= N) {
            val wr = cos(-2 * PI / length)
            val wi = sin(-2 * PI / length)
            for (base in 0 until N step length) {
                var r = 1.0
                var im = 0.0
                for (i in base until base + length / 2) {
                    val j = i + length / 2
                    val x = real[j]*r - imag[j]*im
                    val y = real[j]*im + imag[j]*r
                    real[j] = real[i] - x
                    imag[j] = imag[i] - y
                    real[i] += x
                    imag[i] += y
                    val next = r*wr - im*wi
                    im = r*wi + im*wr
                    r = next
                }
            }
            length *= 2
        }
        // Logarithmic compression is monotonic: transform only the 64 maxima.
        peaks.fill(0.0)
        for (i in 1 until N / 2) {
            val power = real[i]*real[i] + imag[i]*imag[i]
            peaks[bins[i]] = max(peaks[bins[i]], power)
        }
        val levels = FloatArray(BARS) { (ln(1 + 80 * sqrt(peaks[it]) / N) / logScale).toFloat() }
        return Spectrum(levels, rms.toFloat(), beat)
    }
}

// Synthetic, silent calibration input. The same path handles recorded PCM.
fun demoFrame(pcm: ShortArray, frame: Long) {
    for (i in pcm.indices) {
        val t = (frame * HOP + i).toDouble() / RATE
        val sweep = 2 * PI * (180 * t + 620 * (t % 4).pow(2))
        val envelope = exp(-6 * (t % .6))
        pcm[i] = if (t % 8 > 7.4) 0 else (26000 * (
            .43 * envelope * sin(2 * PI * 94 * t) + .22 * sin(sweep) +
            .15 * sin(2 * PI * 7500 * t) * envelope + .1 * sin(2 * PI * 720 * t)
        )).toInt().toShort()
    }
}

// Spread sparse logarithmic FFT bins across adjacent bars. Keep frame snapshots immutable.
class ResponseFilter {
    private val history = FloatArray(BARS)

    fun apply(input: Spectrum, sensitivity: Int, smoothing: Int): FloatArray {
        val gain = sensitivity / 50f
        val inertia = smoothing * .0095f
        val beat = if (input.beat) 1.08f else 1f
        return FloatArray(BARS) { i ->
            var peak = 0f
            for (j in maxOf(0, i - 5)..minOf(BARS - 1, i + 5)) {
                peak = max(peak, input.levels[j] * (1f - abs(i - j) / 6f))
            }
            history[i] = inertia * history[i] + (1f - inertia) * (peak * .88f + input.volume * .12f)
            (history[i] * gain * beat).coerceIn(0f, 1f)
        }
    }
}


// Count consecutive silent PCM blocks, independent of the visual gain and frame cadence.
class SilenceDetector(microphone: Boolean = false) {
    // Some microphone inputs dither silence by a few PCM16 counts. Keep the
    // more sensitive playback threshold for digital sources.
    private val noiseFloor = if (microphone) 10f / 32768 else .0001f
    private val threshold = 4 * RATE / HOP
    private var quietHops = 0

    fun update(rms: Float): Boolean {
        quietHops = if (rms < noiseFloor) min(quietHops + 1, threshold) else 0
        return quietHops == threshold
    }
}
