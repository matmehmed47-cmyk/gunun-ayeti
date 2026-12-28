package net.gununayeti

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Uygulamanın internetten aldığı tek adres: vakitler ve duvar kağıdı fotoğrafları (kaynak/play_yap.py yazar). */
object Kaynak {
    @Volatile private var kok: String? = null
    fun kok(c: Context): String = kok ?: JSONObject(c.assets.open("www/ayar.json").bufferedReader().readText()).getString("veri").also { kok = it }
}

/** Diyanet namaz vakitleri: telefonda filesDir/vakit.json olarak saklanır. */
object Vakit {
    val ADLAR = arrayOf("İmsak", "Güneş", "Öğle", "İkindi", "Akşam", "Yatsı")
    val TR: ZoneId = ZoneId.of("Europe/Istanbul")
    private fun dosya(c: Context) = AtomicFile(File(c.filesDir, "vakit.json"))
    private fun p(c: Context) = c.getSharedPreferences("vakit", Context.MODE_PRIVATE)
    @Volatile private var bellek: Pair<Long, Map<String, List<String>>>? = null

    fun metin(c: Context): String = try { String(dosya(c).readFully()) } catch (e: Exception) { "" }

    private fun coz(json: String): Map<String, List<String>> {
        val g = JSONObject(json).getJSONObject("gunler")
        return g.keys().asSequence().associateWith { k -> g.getJSONArray(k).let { d -> List(d.length()) { d.getString(it) } } }
    }

    fun gunler(c: Context): Map<String, List<String>> {
        val an = File(c.filesDir, "vakit.json").lastModified()
        bellek?.let { if (it.first == an && an > 0) return it.second }
        return try { coz(metin(c)).also { bellek = an to it } } catch (e: Exception) { emptyMap() }
    }

    /** Yarım yazılmaya karşı önce geçici dosyaya yazar. Bozuk veri kaydedilmez, eskisi kalır. */
    @Synchronized fun kaydet(c: Context, json: String, yalnizSehir: String? = null) {
        if (yalnizSehir != null && sehir(c) != yalnizSehir) return // indirirken şehir değişti
        if (json.isEmpty()) { dosya(c).delete(); bellek = null; p(c).edit().clear().commit(); return }
        val id = JSONObject(json).getString("id")
        Zincir.hata(coz(json))?.let { throw IllegalArgumentException(it) }
        val f = dosya(c); val o = f.startWrite()
        try { o.write(json.toByteArray()); f.finishWrite(o) } catch (e: Exception) { f.failWrite(o); throw e }
        bellek = null
        if (p(c).getString("id", null) != id) Ezan.simdidenBasla(c) // şehir değişti: geçmiş vakit aniden çalmasın
        p(c).edit().putString("id", id).putLong("indirme", System.currentTimeMillis()).commit()
    }

    /** Seçili şehir ayrıca ayarlarda durur; vakit dosyası bozulsa bile yeniden indirilebilir. */
    fun sehir(c: Context): String? = p(c).getString("id", null)

    fun gunKaldi(c: Context) = Zincir.gunKaldi(gunler(c), LocalDate.now(TR))

    private fun indir(c: Context, id: String) {
        val b = URL("${Kaynak.kok(c)}vakitler/$id.json").openConnection() as HttpURLConnection
        b.connectTimeout = 15000; b.readTimeout = 15000; b.useCaches = false
        try {
            check(b.responseCode == 200) { "sunucu ${b.responseCode}" }
            val m = b.inputStream.bufferedReader().readText()
            check(JSONObject(m).getString("id") == id) { "başka şehir" }
            kaydet(c, m, id)
        } finally { b.disconnect() }
    }

    enum class Sonuc { GEREKMEDI, YENILENDI, OLMADI }

    /** 7 günde bir (veri azaldıysa her gün) yeniler. Arka planda çağrılır. */
    fun gerekirseIndir(c: Context): Sonuc {
        val id = sehir(c) ?: return Sonuc.GEREKMEDI
        if (!Zincir.yenilensin(gunKaldi(c), p(c).getLong("indirme", 0), System.currentTimeMillis())) return Sonuc.GEREKMEDI
        return try { indir(c, id); Sonuc.YENILENDI } catch (e: Exception) { Sonuc.OLMADI }
    }

    /** Sıradaki vakit: (ad, "HH:MM", ne zaman). Veri yoksa null. */
    fun siradaki(c: Context): Triple<String, String, LocalDateTime>? {
        val g = gunler(c); val simdi = LocalDateTime.now(TR)
        for (ek in 0..1) {
            val gun = simdi.toLocalDate().plusDays(ek.toLong())
            val dz = g[gun.toString()] ?: continue
            for (i in dz.indices) {
                val t = gun.atTime(LocalTime.parse(dz[i]))
                if (t.isAfter(simdi)) return Triple(ADLAR[i], dz[i], t)
            }
        }
        return null
    }

    fun kesinAlarm(c: Context) = Build.VERSION.SDK_INT < 31 || (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    /** Alarm kurar; kesin saat izni yoksa (ya da tam o anda geri alındıysa) yaklaşık alarma düşer. */
    fun alarm(c: Context, ms: Long, pi: PendingIntent) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (kesinAlarm(c)) try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi); return } catch (_: SecurityException) {}
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
    }

    /** Gösterilen vakit girdiğinde kilit ekranını yeniden çizmek için alarm kur. */
    fun alarmKur(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(c, 41, Intent(c, VakitAlici::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        if (!Ayar.otomatik(c)) return
        val s = siradaki(c) ?: return
        alarm(c, s.third.atZone(TR).toInstant().toEpochMilli() + 3000, pi)
    }
}

/** Vakit girdi: kilit ekranını yenile, bir sonraki vakte alarm kur. */
class VakitAlici : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val p = goAsync()
        Thread {
            try { if (Ayar.otomatik(c)) KilitCizici.uygula(c) } catch (_: Exception) {
            } finally {
                try { Vakit.alarmKur(c) } catch (_: Exception) {}
                try { Ezan.kur(c) } catch (_: Exception) {}
                p.finish()
            }
        }.start()
    }
}

/** Telefon açılınca, saat ya da kesin alarm izni değişince alarmlar silinir; yeniden kur. */
class AcilisAlici : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        try { Zamanlayici.kur(c) } catch (_: Exception) {}
        try { Vakit.alarmKur(c) } catch (_: Exception) {}
        try { Ezan.kur(c) } catch (_: Exception) {}
    }
}
