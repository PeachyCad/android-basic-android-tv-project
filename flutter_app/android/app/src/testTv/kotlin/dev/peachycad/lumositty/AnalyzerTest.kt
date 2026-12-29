package dev.peachycad.lumositty

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyzerTest {
    private val analyzer = Analyzer()

    @Test fun silenceHasNoSignalOrBeats() {
        repeat(10) {
            val frame = analyzer.analyze(ShortArray(HOP))
            assertEquals(0f, frame.volume, 0f)
            assertTrue(frame.levels.all { it == 0f })
            assertFalse(frame.beat)
        }
    }

    @Test fun lowMiddleAndHighTonesPeakInDistinctBands() {
        for ((hz, band) in listOf(93.75 to 7, 1500.0 to 32, 7500.0 to 50)) {
            repeat(5) { hop ->
                val tone = ShortArray(HOP) { i ->
                    (16000 * sin(2 * PI * hz * (i + hop * HOP) / RATE)).toInt().toShort()
                }
                val frame = analyzer.analyze(tone)
                if (hop >= 3) {
                    assertEquals(band, frame.levels.indices.maxBy { frame.levels[it] })
                    assertEquals(.345f, frame.volume, .04f)
                }
            }
        }
    }

    @Test fun shortImpulsesTriggerOnceThenRecover() {
        val impulse = ShortArray(HOP).apply { this[0] = Short.MAX_VALUE }
        assertTrue(analyzer.analyze(impulse).beat)
        assertFalse(analyzer.analyze(impulse).beat)
        repeat(14) { analyzer.analyze(ShortArray(HOP)) }
        assertTrue(analyzer.analyze(impulse).beat)
    }

    @Test fun demoContainsSignalAndPauseInTheSamePcmPipeline() {
        val pcm = ShortArray(HOP)
        demoFrame(pcm, 0)
        assertTrue(analyzer.analyze(pcm).volume > .1f)
        for (i in 450L..454L) {
            demoFrame(pcm, i)
            assertEquals(0f, analyzer.analyze(pcm).volume, 0f)
        }
        assertTrue(analyzer.analyze(pcm).levels.all { it == 0f })
        demoFrame(pcm, 480)
        assertTrue(analyzer.analyze(pcm).volume > .1f)
    }

    @Test fun gainChangesHeightsWhileSmoothingControlsDecay() {
        val frame = Spectrum(FloatArray(BARS).apply { this[20] = .4f }, .1f, false)
        val silent = Spectrum(FloatArray(BARS), 0f, false)
        val direct = ResponseFilter()
        val low = direct.apply(frame, 50, 0)
        val high = direct.apply(frame, 77, 0)
        assertTrue(high[20] > low[20])
        assertTrue(high[20] > high[21])
        assertEquals(0f, direct.apply(silent, 50, 0)[20], 0f)
        val smooth = ResponseFilter()
        smooth.apply(frame, 50, 90)
        assertTrue(smooth.apply(silent, 50, 90)[20] > 0f)
        assertTrue(smooth.apply(frame, 0, 90).all { it == 0f })
    }

    @Test fun intermittentSignalPreventsFalseSilenceAndResetsWarningImmediately() {
        val detector = SilenceDetector()
        // The old 500 ms polling fell between the pulses and missed every one.
        repeat(16) {
            repeat(15) { assertFalse(detector.update(0f)) }
            assertFalse(detector.update(.2f))
            repeat(14) { assertFalse(detector.update(0f)) }
        }
        assertFalse(detector.update(.1f))
        repeat(4 * RATE / HOP - 1) { assertFalse(detector.update(0f)) }
        assertTrue(detector.update(0f))
        assertTrue(detector.update(0f))
        assertFalse(detector.update(.1f))
    }

    @Test fun microphoneNoiseDoesNotHideSilenceOrChangePlaybackDetection() {
        val mic = SilenceDetector(microphone = true)
        val playback = SilenceDetector()
        val noise = 8f / 32768
        repeat(4 * RATE / HOP - 1) {
            assertFalse(mic.update(noise))
            assertFalse(playback.update(noise))
        }
        assertTrue(mic.update(noise))
        assertFalse(playback.update(noise))
        assertFalse(mic.update(16f / 32768))
    }

    @Test fun bandPeakUsesHannAmplitudeAndDoesNotLeakIntoSubsequentFrames() {
        val tone = ShortArray(HOP) { i -> (16384 * sin(2 * PI * 1500 * i / RATE)).toInt().toShort() }
        repeat(3) { analyzer.analyze(tone) }
        val peak = analyzer.analyze(tone).levels
        // A half-scale, bin-centred sine has a Hann-windowed DFT magnitude of N/8.
        val expected = (kotlin.math.ln(11.0) / kotlin.math.ln(21.0)).toFloat()
        assertEquals(expected, peak[32], .001f)
        val silent = ShortArray(HOP)
        repeat(3) { analyzer.analyze(silent) }
        assertTrue(analyzer.analyze(silent).levels.all { it == 0f })
        assertEquals(expected, peak[32], .001f)
    }
}
