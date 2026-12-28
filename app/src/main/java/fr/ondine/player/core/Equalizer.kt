package fr.ondine.player.core

import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

const val EQ_RANGE = 12f
val EQ_FREQUENCIES = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
private const val Q = 1.41

data class EqPreset(val id: String = "", val name: String = "", val gains: List<Float> = emptyList())

val EQ_FACTORY = listOf(
    preset("flat", "Neutre", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    preset("bass", "Basses", 6, 5, 4, 2, 0, 0, 0, 0, 0, 0),
    preset("treble", "Aigus", 0, 0, 0, 0, 0, 1, 2, 4, 5, 6),
    preset("rock", "Rock", 5, 4, 2, 0, -1, -1, 1, 3, 4, 4),
    preset("pop", "Pop", -1, 0, 2, 3, 4, 3, 1, 0, 0, -1),
    preset("electro", "Électro", 5, 5, 2, 0, -2, 0, 1, 2, 4, 5),
    preset("hiphop", "Hip-hop", 6, 5, 2, 2, -1, -1, 1, 0, 2, 3),
    preset("jazz", "Jazz", 3, 2, 1, 2, -1, -1, 0, 1, 2, 3),
    preset("classical", "Classique", 3, 2, 1, 0, 0, 0, -1, 1, 2, 3),
    preset("acoustic", "Acoustique", 3, 3, 2, 1, 1, 1, 2, 2, 2, 1),
    preset("vocal", "Voix", -3, -2, -1, 1, 3, 4, 4, 2, 0, -1),
    preset("night", "Volume bas", 5, 4, 2, 0, -1, 0, 1, 2, 3, 4),
)

private fun preset(id: String, name: String, vararg g: Int) = EqPreset(id, name, g.map { it.toFloat() })

data class EqSettings(
    val enabled: Boolean = false,
    val presetId: String? = "flat",
    val gains: List<Float> = List(EQ_FREQUENCIES.size) { 0f },
    val preamp: Float = 0f,
    val autoHeadroom: Boolean = true,
    val custom: List<EqPreset> = emptyList(),
) {
    val presets get() = EQ_FACTORY + custom
    val isCustomSelected get() = custom.any { it.id == presetId }

    fun select(p: EqPreset) = copy(enabled = true, presetId = p.id, gains = p.gains)

    fun withBand(band: Int, gain: Float): EqSettings {
        val g = ((gain * 2).roundToInt() / 2f).coerceIn(-EQ_RANGE, EQ_RANGE)
        if (gains[band] == g) return this
        return copy(enabled = true, presetId = null, gains = gains.toMutableList().also { it[band] = g })
    }

    /** Un nom d'origine est réservé ; à l'enregistrement, reprendre un des siens le remplace. */
    fun nameReserved(name: String) = EQ_FACTORY.any { it.name.equals(name.trim(), ignoreCase = true) }
    fun customNamed(name: String) = custom.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    fun save(name: String): EqSettings {
        val existing = customNamed(name)
        val p = EqPreset(existing?.id ?: UUID.randomUUID().toString(), name.trim(), gains)
        return copy(presetId = p.id, custom = if (existing == null) custom + p else custom.map { if (it.id == p.id) p else it })
    }

    fun rename(id: String, name: String) =
        copy(custom = custom.map { if (it.id == id) it.copy(name = name.trim()) else it })

    fun delete(id: String) =
        copy(presetId = if (presetId == id) null else presetId, custom = custom.filter { it.id != id })

    /** Gain global réellement appliqué : évite la saturation quand des bandes sont montées. */
    fun effectivePreamp() = preamp - if (autoHeadroom) peakDb(gains) else 0f

    /** Données relues du stockage : écarte ce qui serait incomplet. */
    fun sanitized() = copy(
        gains = if (gains.size == EQ_FREQUENCIES.size) gains else List(EQ_FREQUENCIES.size) { 0f },
        custom = custom.filter { it.gains.size == EQ_FREQUENCIES.size },
    )
}

class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
    fun magnitudeDb(f: Double, rate: Double): Double {
        val w = 2 * PI * f / rate
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = b1 * s1 + b2 * s2
        val dr = 1 + a1 * c1 + a2 * c2; val di = a1 * s1 + a2 * s2
        return 10 * log10((nr * nr + ni * ni) / (dr * dr + di * di))
    }

    companion object {
        /** Filtre en cloche (formules « Audio EQ Cookbook » de R. Bristow-Johnson). */
        fun peaking(f: Double, gainDb: Double, rate: Double): Biquad {
            val a = 10.0.pow(gainDb / 40)
            val w = 2 * PI * f / rate
            val alpha = sin(w) / (2 * Q)
            val a0 = 1 + alpha / a
            return Biquad(
                (1 + alpha * a) / a0, -2 * cos(w) / a0, (1 - alpha * a) / a0,
                -2 * cos(w) / a0, (1 - alpha / a) / a0,
            )
        }
    }
}

fun responseDb(gains: List<Float>, f: Double, rate: Double = 48000.0): Float =
    gains.indices.sumOf { i ->
        if (gains[i] == 0f) 0.0
        else Biquad.peaking(EQ_FREQUENCIES[i].toDouble(), gains[i].toDouble(), rate).magnitudeDb(f, rate)
    }.toFloat()

/** Fréquence à la position x (0..1) d'une échelle logarithmique où chaque bande est au centre de sa colonne. */
fun frequencyAt(x: Float): Double = 31.25 * 2.0.pow(x * 10.0 - 0.5)

fun peakDb(gains: List<Float>): Float =
    if (gains.all { it <= 0f }) 0f
    else (0..120).maxOf { responseDb(gains, frequencyAt(it / 120f).coerceAtMost(20000.0)) }.coerceAtLeast(0f)

/** Traitement PCM 16 bits entrelacé. Les réglages glissent vers leur cible pour éviter les craquements. */
class GraphicEq(private val rate: Int, private val channels: Int) {
    private val n = EQ_FREQUENCIES.size
    private val current = FloatArray(n)
    private var currentPreamp = 0f
    private var target = FloatArray(n)
    private var targetPreamp = 0f
    private val filters = arrayOfNulls<Biquad>(n)
    private val z1 = Array(n) { DoubleArray(channels) }
    private val z2 = Array(n) { DoubleArray(channels) }

    fun setTarget(gains: FloatArray, preamp: Float, immediate: Boolean = false) {
        target = gains
        targetPreamp = preamp
        if (immediate) {
            gains.copyInto(current)
            currentPreamp = preamp
            for (i in 0 until n) design(i)
        }
    }

    private fun design(i: Int) {
        val f = EQ_FREQUENCIES[i].toDouble()
        filters[i] = if (current[i] == 0f || f >= rate * 0.45) null else Biquad.peaking(f, current[i].toDouble(), rate.toDouble())
        if (filters[i] == null) { z1[i].fill(0.0); z2[i].fill(0.0) }
    }

    /** À appeler par petits blocs (256 trames) : les gains avancent d'au plus 0,5 dB par bloc. */
    fun process(samples: ShortArray, count: Int) {
        for (i in 0 until n) if (current[i] != target[i]) {
            current[i] = step(current[i], target[i])
            design(i)
        }
        val from = currentPreamp
        currentPreamp = step(currentPreamp, targetPreamp)
        if (from == 0f && currentPreamp == 0f && filters.all { it == null }) return

        val g0 = 10.0.pow(from / 20.0)
        val g1 = 10.0.pow(currentPreamp / 20.0)
        for (k in 0 until count) {
            val ch = k % channels
            var x = samples[k] * (g0 + (g1 - g0) * k / count)
            for (i in 0 until n) {
                val f = filters[i] ?: continue
                val y = f.b0 * x + z1[i][ch]
                z1[i][ch] = f.b1 * x - f.a1 * y + z2[i][ch]
                z2[i][ch] = f.b2 * x - f.a2 * y
                x = y
            }
            samples[k] = x.roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun step(from: Float, to: Float) = if (abs(to - from) <= 0.5f) to else from + if (to > from) 0.5f else -0.5f
}
