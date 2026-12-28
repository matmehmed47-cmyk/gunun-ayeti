package net.gununayeti

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class ZincirTest {
    private val gun0 = LocalDate.of(2026, 12, 28)
    private val saatler = listOf("06:49", "08:21", "13:10", "15:29", "17:50", "19:16")
    private fun veri(ilk: LocalDate, n: Int) = (0 until n).associate { ilk.plusDays(it.toLong()).toString() to saatler }
    private val hepsi = setOf(0, 2, 3, 4, 5)
    private fun t(g: Long, s: Int, d: Int): LocalDateTime = gun0.plusDays(g).atTime(s, d)

    @Test fun `sagalam veri kabul bozuk veri ret`() {
        val v = veri(gun0, 32)
        assertNull(Zincir.hata(v))
        assertNotNull(Zincir.hata(emptyMap()))
        assertNotNull(Zincir.hata(v - gun0.plusDays(5).toString()))
        assertNotNull(Zincir.hata(v + (gun0.toString() to saatler.reversed())))
        assertNotNull(Zincir.hata(v + (gun0.toString() to saatler.take(5))))
        assertNotNull(Zincir.hata(v + (gun0.toString() to saatler.dropLast(1) + "24:10")))
        assertNotNull(Zincir.hata(v + ("bozuk" to saatler)))
    }

    @Test fun `siradaki vakit gunesi atlar ve ertesi gune gecer`() {
        val v = veri(gun0, 5)
        assertEquals(2 to t(0, 13, 10), Zincir.siradaki(v, hepsi, t(0, 8, 30), t(0, 6, 49)))
        assertEquals(0 to t(1, 6, 49), Zincir.siradaki(v, hepsi, t(0, 20, 0), t(0, 19, 16)))
        assertNull(Zincir.siradaki(v, emptySet(), t(0, 8, 0), null))
        assertNull(Zincir.siradaki(emptyMap(), hepsi, t(0, 8, 0), null))
        // yalnız yatsı açık, veri 3 günden sonra başlıyor: yine de bulunur
        assertEquals(5 to t(6, 19, 16), Zincir.siradaki(veri(gun0.plusDays(6), 3), setOf(5), t(0, 8, 0), null))
    }

    @Test fun `alarm beklerken yeniden kurulunca ezan kaybolmaz`() {
        val v = veri(gun0, 5)
        // Öğle 13:10'da girdi, alarm gecikti; 13:12'de uygulama açıldı ve alarm yeniden kuruldu: öğle hâlâ sıradaki
        assertEquals(2 to t(0, 13, 10), Zincir.siradaki(v, hepsi, t(0, 13, 12), t(0, 6, 49)))
        // Çaldıktan sonra aynı ezan bir daha gelmez
        assertEquals(3 to t(0, 15, 29), Zincir.siradaki(v, hepsi, t(0, 13, 12), t(0, 13, 10)))
        // Ezan 13:12'de yeni açıldıysa az önceki öğle aniden çalmaz
        assertEquals(3 to t(0, 15, 29), Zincir.siradaki(v, hepsi, t(0, 13, 12), t(0, 13, 12)))
    }

    @Test fun `saat geri alininca ezan susmaz`() =
        assertEquals(2 to t(0, 13, 10), Zincir.siradaki(veri(gun0, 5), hepsi, t(0, 12, 30), t(3, 19, 16)))

    @Test fun `ayni ezan iki kez kabul edilmez`() {
        assertTrue(Zincir.calindiMi(1_000_000, 1_000_000, 1_120_000))   // yedek alarm
        assertFalse(Zincir.calindiMi(900_000, 1_000_000, 1_000_000))
        assertFalse(Zincir.calindiMi(9_000_000, 1_000_000, 1_000_000)) // saat geri alınmış
    }

    @Test fun `gecikme karari`() {
        assertEquals(Zincir.Karar.CAL, Zincir.karar(true, 0))
        assertEquals(Zincir.Karar.CAL, Zincir.karar(true, 9 * 60_000))
        assertEquals(Zincir.Karar.SESSIZ, Zincir.karar(true, 11 * 60_000))
        assertEquals(Zincir.Karar.ATLA, Zincir.karar(true, 5 * 3_600_000L))
        assertEquals(Zincir.Karar.ATLA, Zincir.karar(false, 0))
        assertEquals(Zincir.Karar.ATLA, Zincir.karar(true, -3_600_000))
    }

    @Test fun `yenileme haftada bir, veri azalinca her gun`() {
        val g = 86_400_000L; val s = 1_800_000_000_000L
        assertFalse(Zincir.yenilensin(30, s - 6 * g, s))
        assertTrue(Zincir.yenilensin(30, s - 7 * g, s))
        assertTrue(Zincir.yenilensin(9, s - g, s))
        assertFalse(Zincir.yenilensin(9, s - g / 2, s))
        assertTrue(Zincir.yenilensin(1, s - 1000, s))
        assertTrue(Zincir.yenilensin(30, 0, s))
        assertTrue(Zincir.yenilensin(30, s + g, s)) // saat geri alınmış
    }

    /** 120 gün: uygulama hiç açılmıyor, günlük iş her gün çalışıyor, internet 40. günden 60. güne kadar yok. */
    @Test fun `120 gun boyunca hicbir ezan atlanmaz`() {
        val g = 86_400_000L
        var v = veri(gun0, 32); var indirme = 1_000 * g; var son: LocalDateTime? = t(0, 0, 1); var calan = 0
        for (k in 0L until 120) {
            // günlük iş, her gün 09:00
            val simdi = t(k, 9, 0); val ms = (1_000 + k) * g
            val once = Zincir.siradaki(v, hepsi, t(k, 0, 1), son) // gece yarısından sonra imsak
            assertEquals("imsak $k", 0 to t(k, 6, 49), once); son = once!!.second; calan++
            if (Zincir.yenilensin(Zincir.gunKaldi(v, simdi.toLocalDate()), indirme, ms) && k !in 40..60) { v = veri(simdi.toLocalDate().minusDays(1), 32); indirme = ms }
            repeat(4) {
                val s = Zincir.siradaki(v, hepsi, son!!.plusSeconds(5), son)
                assertNotNull("gün $k", s); assertTrue(Duration.between(son, s!!.second).toHours() < 7)
                son = s.second; calan++
            }
        }
        assertEquals(600, calan)
    }
}
