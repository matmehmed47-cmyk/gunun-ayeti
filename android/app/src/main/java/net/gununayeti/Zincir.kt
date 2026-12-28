package net.gununayeti

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Ezan ve vakit hesapları. Android'e bağlı değildir; birim testleri (ZincirTest) doğrudan bunu dener. */
object Zincir {
    /** Alarmı kaçan ezan bu kadar dakika geriye kadar aranır (telefon kapalıydı, alarm silindi, alarm gecikti). */
    const val GERI_DK = 60L
    /** Bu kadar dakikadan fazla geciken ezan çalınmaz, yalnız sessiz bildirimle söylenir. */
    const val CALMA_DK = 10L
    private val SAAT = Regex("([01]\\d|2[0-3]):[0-5]\\d")

    /** Vakit verisi sağlam mı? Sorunu yazar; sağlamsa null. Günler kesintisiz, her gün 6 vakit, saatler sıralı olmalı. */
    fun hata(gunler: Map<String, List<String>>): String? {
        if (gunler.isEmpty()) return "gün yok"
        var onceki: LocalDate? = null
        for ((g, dz) in gunler.toSortedMap()) {
            val t = try { LocalDate.parse(g) } catch (e: Exception) { return "tarih bozuk: $g" }
            if (onceki != null && t != onceki.plusDays(1)) return "eksik gün: $g öncesi"
            if (dz.size != 6) return "$g: 6 vakit yok"
            if (dz.any { !SAAT.matches(it) }) return "$g: saat bozuk"
            if (dz.zipWithNext().any { (a, b) -> a >= b }) return "$g: vakitler sıralı değil"
            onceki = t
        }
        return null
    }

    /**
     * Çalınacak sıradaki ezan. `sonCalan`dan sonra gelen ilk açık vakittir; son GERI_DK içinde kaçmış olan da sayılır,
     * böylece alarm kaybolsa bile ezan sessizce atlanmaz. Verideki bütün günlere bakar.
     */
    fun siradaki(gunler: Map<String, List<String>>, acik: Set<Int>, simdi: LocalDateTime, sonCalan: LocalDateTime?): Pair<Int, LocalDateTime>? {
        if (acik.isEmpty() || gunler.isEmpty()) return null
        var sinir = simdi.minusMinutes(GERI_DK)
        // Saat geri alındıysa "gelecekte çalmış" görünen kayıt yok sayılır, yoksa ezan o güne kadar susardı
        if (sonCalan != null && !sonCalan.isAfter(simdi.plusMinutes(1)) && sonCalan.isAfter(sinir)) sinir = sonCalan
        val son = LocalDate.parse(gunler.keys.max())
        var gun = sinir.toLocalDate()
        while (!gun.isAfter(son)) {
            gunler[gun.toString()]?.let { dz ->
                for (i in acik.sorted()) {
                    if (i >= dz.size) continue
                    val t = gun.atTime(LocalTime.parse(dz[i]))
                    if (t.isAfter(sinir)) return i to t
                }
            }
            gun = gun.plusDays(1)
        }
        return null
    }

    /** `ms` vakitli ezan zaten çalındı mı; gelecekte görünen kayıt (saat geri alınmış) sayılmaz. */
    fun calindiMi(sonCalanMs: Long, ms: Long, simdiMs: Long) = sonCalanMs >= ms && sonCalanMs <= simdiMs + 60_000

    /** Bugün dahil telefonda kaç günlük vakit var. */
    fun gunKaldi(gunler: Map<String, List<String>>, bugun: LocalDate): Int {
        var n = 0
        while (gunler.containsKey(bugun.plusDays(n.toLong()).toString())) n++
        return n
    }

    /** Vakitler yenilensin mi: 7 günde bir; veri azaldıysa her gün. */
    fun yenilensin(gunKaldi: Int, sonIndirmeMs: Long, simdiMs: Long): Boolean {
        val gecen = simdiMs - sonIndirmeMs
        if (sonIndirmeMs <= 0 || gecen < 0 || gunKaldi <= 1) return true
        return gecen >= 7 * 86_400_000L || (gunKaldi < 10 && gecen >= 20 * 3_600_000L)
    }

    enum class Karar { CAL, SESSIZ, ATLA }

    /** Alarm geldi: çal, sessiz bildir ya da atla. */
    fun karar(acik: Boolean, gecikmeMs: Long): Karar = when {
        !acik || gecikmeMs < -60_000 -> Karar.ATLA
        gecikmeMs < CALMA_DK * 60_000 -> Karar.CAL
        gecikmeMs < 3 * 3_600_000L -> Karar.SESSIZ
        else -> Karar.ATLA
    }
}
