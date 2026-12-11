package com.theveloper.pixelplay.transition

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.theveloper.pixelplay.data.service.transition.TransitionAudioProcessor
import com.theveloper.pixelplay.data.service.transition.TransitionDspRole
import com.theveloper.pixelplay.data.service.transition.TransitionDspSnapshot
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class TransitionAudioProcessorTest {

    private val stereoFloat = AudioFormat(44_100, 2, C.ENCODING_PCM_FLOAT)

    private fun bufferOf(samples: FloatArray): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(samples.size * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        val view = buffer.asFloatBuffer()
        view.put(samples)
        view.flip()
        buffer.limit(samples.size * Float.SIZE_BYTES)
        buffer.position(0)
        return buffer
    }

    private fun readFloats(buffer: ByteBuffer, count: Int): FloatArray {
        val copy = buffer.duplicate().order(ByteOrder.nativeOrder())
        val floats = FloatArray(count)
        copy.asFloatBuffer().get(floats)
        return floats
    }

    @Test
    fun inactiveProcessor_isBitExactPassthrough() {
        val processor = TransitionAudioProcessor()
        val outputFormat = processor.configure(stereoFloat)
        assertEquals(stereoFloat, outputFormat)
        assertTrue(processor.isActive())

        val input = floatArrayOf(0.25f, -0.25f, 0.5f, -0.5f, 0.125f, -0.75f)
        processor.queueInput(bufferOf(input))

        val output = processor.getOutput()
        assertEquals(input.size * Float.SIZE_BYTES, output.remaining())
        val result = readFloats(output, input.size)
        for (index in input.indices) {
            assertEquals(input[index], result[index], 0f)
        }
    }

    @Test
    fun activeProcessor_keepsFrameCountAndStaysFinite() {
        val processor = TransitionAudioProcessor()
        processor.configure(stereoFloat)
        TransitionDspSnapshot(
            active = true,
            role = TransitionDspRole.FROM,
            progress = 0.5f,
            lowGain = 0.6f,
            midGain = 0.5f,
            highGain = 0.3f,
            filterSweep = true,
            echo = true,
            echoDelayMs = 120f,
            echoFeedback = 0.3f,
            loopRoll = false,
            limiter = true,
            sidechainDuck = 0.7f,
        ).applyTo(processor.params)

        val input = FloatArray(128) { index -> if (index % 2 == 0) 0.4f else -0.4f }
        processor.queueInput(bufferOf(input))

        val output = processor.getOutput()
        assertEquals(input.size * Float.SIZE_BYTES, output.remaining())
        val result = readFloats(output, input.size)
        for (value in result) {
            assertTrue("sample must stay finite", value.isFinite())
            assertTrue("sample must stay within full scale", value >= -1f && value <= 1f)
        }
    }

    @Test
    fun configure_passesThroughUnsupportedLayout() {
        val processor = TransitionAudioProcessor()
        val mono = AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT)
        assertEquals(mono, processor.configure(mono))
        assertFalse(processor.isActive())
    }

    @Test
    fun reset_clearsDspParamsAndFormat() {
        val processor = TransitionAudioProcessor()
        processor.configure(stereoFloat)
        TransitionDspSnapshot(
            active = true,
            role = TransitionDspRole.TO,
            progress = 0.9f,
            lowGain = 0.1f,
            midGain = 0.2f,
            highGain = 0.3f,
            echo = true,
            loopRoll = true,
            slam = true,
        ).applyTo(processor.params)
        processor.queueInput(bufferOf(floatArrayOf(0.1f, 0.2f)))

        processor.reset()

        assertFalse(processor.isActive())
        assertSame(AudioProcessor.EMPTY_BUFFER, processor.getOutput())
        assertFalse(processor.params.active)
        assertEquals(1f, processor.params.lowGain, 0f)
        assertEquals(1f, processor.params.midGain, 0f)
        assertEquals(1f, processor.params.highGain, 0f)
        assertEquals(0f, processor.params.progress, 0f)
        assertFalse(processor.params.echo)
        assertFalse(processor.params.loopRoll)
        assertFalse(processor.params.slam)
    }
}
