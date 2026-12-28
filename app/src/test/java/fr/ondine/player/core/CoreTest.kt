package fr.ondine.player.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class CoreTest {
    @Test fun addresses() {
        assertEquals(listOf("https://music.example.com"), SubsonicClient.candidates(" music.example.com/ "))
        assertEquals(listOf("https://192.168.1.20:4533", "http://192.168.1.20:4533"), SubsonicClient.candidates("192.168.1.20:4533"))
        assertEquals(listOf("http://nas:4533"), SubsonicClient.candidates("http://nas:4533/app/#/login"))
        assertEquals(listOf("https://a.fr/navidrome"), SubsonicClient.candidates("https://a.fr/navidrome/"))
        assertTrue(SubsonicClient.candidates("  ").isEmpty())
    }

    @Test fun castFormats() {
        val c = SubsonicClient(Account("https://a.fr", "u", "t", "s"))
        fun type(suffix: String, rate: Int, max: Int = 0) =
            c.castStream(Track(id = "x", suffix = suffix, bitRate = rate), max).let { it.mimeType to it.url.contains("format=raw") }
        assertEquals("audio/flac" to true, type("flac", 900))
        assertEquals("audio/mp4" to true, type("m4a", 256))
        assertEquals("audio/mpeg" to false, type("m4a", 900))
        assertEquals("audio/mpeg" to false, type("wma", 192))
        assertEquals("audio/mpeg" to false, type("flac", 900, 192))
    }

    @Test fun durations() {
        assertEquals("3:07", formatDuration(187))
        assertEquals("1:00:05", formatDuration(3605))
        assertEquals("1 h 1 min", formatLength(3660))
    }

    private fun measure(gains: List<Float>, preamp: Float, f: Double, channel: Int = 0): Double {
        val eq = GraphicEq(44100, 2).apply { setTarget(gains.toFloatArray(), preamp, immediate = true) }
        var sumIn = 0.0; var sumOut = 0.0; var t = 0
        repeat(400) { b ->
            val buf = ShortArray(512)
            for (i in 0 until 256) { buf[2 * i + channel] = (3000 * sin(2 * PI * f * t++ / 44100)).toInt().toShort() }
            val before = buf.copyOf()
            eq.process(buf, 512)
            if (b > 100) for (i in 0 until 256) {
                sumIn += before[2 * i + channel].toDouble().let { it * it }
                sumOut += buf[2 * i + channel].toDouble().let { it * it }
                assertEquals(0, buf[2 * i + 1 - channel].toInt())
            }
        }
        return 20 * log10(sqrt(sumOut / sumIn))
    }

    @Test fun filteredSoundMatchesTheDrawnCurve() {
        val rock = EQ_FACTORY.first { it.id == "rock" }.gains
        for (f in listOf(50.0, 125.0, 700.0, 1000.0, 5000.0, 12000.0)) {
            assertEquals(responseDb(rock, f, 44100.0).toDouble(), measure(rock, 0f, f), 0.1)
            assertEquals(responseDb(rock, f, 44100.0) - 6.0, measure(rock, -6f, f, 1), 0.1)
        }
    }

    @Test fun flatIsUntouched() {
        val buf = ShortArray(512) { (it * 97).toShort() }
        val copy = buf.copyOf()
        GraphicEq(48000, 2).process(buf, 512)
        assertArrayEquals(copy, buf)
    }

    @Test fun headroomPreventsBoost() {
        for (p in EQ_FACTORY) {
            val pre = EqSettings().select(p).effectivePreamp()
            for (x in 0..200) assertTrue(p.name, responseDb(p.gains, frequencyAt(x / 200f).coerceAtMost(20000.0)) + pre < 0.1f)
        }
    }

    @Test fun lowSampleRateIsStable() {
        val eq = GraphicEq(8000, 1).apply { setTarget(FloatArray(10) { 12f }, -12f, true) }
        val buf = ShortArray(256)
        repeat(200) { for (i in buf.indices) buf[i] = if (it == 0 && i == 0) 20000 else 0; eq.process(buf, 256) }
        assertTrue(buf.all { it in -1..1 })
    }

    @Test fun customPresets() {
        val s = EqSettings().withBand(2, 3.3f)
        assertEquals(3.5f, s.gains[2]); assertNull(s.presetId)
        val saved = s.save(" Voiture ")
        assertTrue(saved.isCustomSelected); assertEquals("Voiture", saved.custom[0].name)
        assertTrue(saved.nameReserved("ROCK")); assertFalse(saved.nameReserved("voiture"))
        val replaced = saved.withBand(0, 6f).save("voiture")
        assertEquals(1, replaced.custom.size); assertEquals(6f, replaced.custom[0].gains[0]); assertEquals(saved.presetId, replaced.presetId)
        assertEquals("Auto", saved.rename(saved.presetId!!, "Auto").custom[0].name)
        assertTrue(saved.delete(saved.presetId!!).custom.isEmpty())
    }
}
