package fr.ondine.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import fr.ondine.player.core.EqSettings
import fr.ondine.player.core.GraphicEq
import java.nio.ByteBuffer

/** Branche l'égaliseur dans la chaîne audio d'ExoPlayer. */
@OptIn(UnstableApi::class)
class EqAudioProcessor : BaseAudioProcessor() {
    private class Target(val gains: FloatArray, val preamp: Float)

    @Volatile
    private var target = Target(FloatArray(10), 0f)
    private var eq: GraphicEq? = null
    private var channels = 2
    private var block = ShortArray(0)

    fun update(s: EqSettings) {
        target = if (s.enabled) Target(s.gains.toFloatArray(), s.effectivePreamp()) else Target(FloatArray(10), 0f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() {
        if (inputAudioFormat.sampleRate <= 0) return
        channels = inputAudioFormat.channelCount
        block = ShortArray(256 * channels)
        val t = target
        eq = GraphicEq(inputAudioFormat.sampleRate, channels).apply { setTarget(t.gains, t.preamp, immediate = true) }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        val processor = eq
        if (processor == null) {
            output.put(inputBuffer)
        } else {
            val t = target
            processor.setTarget(t.gains, t.preamp)
            while (inputBuffer.remaining() >= 2) {
                val n = minOf(block.size, inputBuffer.remaining() / 2)
                for (i in 0 until n) block[i] = inputBuffer.getShort()
                processor.process(block, n)
                for (i in 0 until n) output.putShort(block[i])
            }
        }
        output.flip()
    }

    override fun onReset() {
        eq = null
    }
}
