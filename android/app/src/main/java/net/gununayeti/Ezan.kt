package net.gununayeti

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Ezan: kullanıcının açtığı vakitlerde (İmsak, Öğle, İkindi, Akşam, Yatsı) seçtiği sesi kısa çalar.
 * Her ezan çalınca bir sonrakinin alarmı kurulur (zincir). Zincir günlük iş, açılış ve uygulama girişinde de yeniden kurulur.
 * Kesin alarm izni varsa ses tam vaktinde çalar; yoksa sıradan bildirim gösterilir (gecikebilir, ekranda uyarılır).
 */
object Ezan {
    /** Vakit sıraları (Vakit.ADLAR içinde): 0 İmsak, 2 Öğle, 3 İkindi, 4 Akşam, 5 Yatsı. 1 (Güneş) yok. */
    val VAKITLER = intArrayOf(0, 2, 3, 4, 5)
    const val EN_UZUN_MS = 25_000L      // seçilen ses daha uzunsa burada yavaşça kısılır
    private fun p(c: Context) = c.getSharedPreferences("ezan", Context.MODE_PRIVATE)

    fun acik(c: Context, i: Int) = p(c).getBoolean("acik$i", false)
    fun acikKoy(c: Context, i: Int, v: Boolean) {
        val ilk = !herhangiAcik(c)
        p(c).edit().putBoolean("acik$i", v).commit()
        // Yeni açılan vakit az önce girdiyse hemen çalmaya başlamasın; bekleyen başka ezana dokunma
        if (v) {
            val simdi = LocalDateTime.now(Vakit.TR); val once = simdi.minusMinutes(Zincir.GERI_DK)
            val azOnce = listOf(simdi, once).map { it.toLocalDate() }.distinct().any { g ->
                Vakit.gunler(c)[g.toString()]?.getOrNull(i)?.let { g.atTime(LocalTime.parse(it)) }?.let { it.isAfter(once) && !it.isAfter(simdi) } == true }
            if (ilk || azOnce) simdidenBasla(c)
        }
        kur(c)
    }
    fun herhangiAcik(c: Context) = VAKITLER.any { acik(c, it) }

    /** En son çalınan (ya da bilerek geçilen) ezanın zamanı. */
    private fun sonCalan(c: Context): LocalDateTime? = p(c).getLong("sonCalan", 0).let { if (it == 0L) null else LocalDateTime.ofInstant(Instant.ofEpochMilli(it), Vakit.TR) }
    fun calindi(c: Context, ms: Long) { p(c).edit().putLong("sonCalan", ms).commit() }
    /** Bu ezan zaten çalındı mı (yedek alarm ya da çift alarm). */
    fun zatenCalindi(c: Context, ms: Long) = Zincir.calindiMi(p(c).getLong("sonCalan", 0), ms, System.currentTimeMillis())
    fun simdidenBasla(c: Context) = calindi(c, System.currentTimeMillis())

    fun sesDosya(c: Context, i: Int) = File(File(c.filesDir, "ezan").apply { mkdirs() }, "$i.ses")
    fun sesAdi(c: Context, i: Int): String = if (sesDosya(c, i).exists()) p(c).getString("ad$i", "Seçilen ses") ?: "" else ""
    /** Sesi geçici dosyaya yazıp çalınabildiğini dener; bozuk dosya kaydedilmez, eskisi kalır. */
    fun sesKaydet(c: Context, i: Int, veri: ByteArray, ad: String): Boolean {
        val gecici = File(sesDosya(c, i).parentFile, "$i.tmp")
        try {
            gecici.writeBytes(veri)
            val mp = MediaPlayer()
            try { mp.setDataSource(gecici.path); mp.prepare() } finally { mp.release() }
            sesDosya(c, i).delete()
            if (!gecici.renameTo(sesDosya(c, i))) return false
            p(c).edit().putString("ad$i", ad).apply()
            return true
        } catch (e: Exception) { return false } finally { gecici.delete() }
    }
    fun sesSil(c: Context, i: Int) { sesDosya(c, i).delete(); p(c).edit().remove("ad$i").apply() }

    private fun siradaki(c: Context): Pair<Int, LocalDateTime>? =
        Zincir.siradaki(Vakit.gunler(c), VAKITLER.filter { acik(c, it) }.toSet(), LocalDateTime.now(Vakit.TR), sonCalan(c))

    private fun alarmNiyeti(c: Context, i: Int = -1, ms: Long = 0, yedek: Boolean = false) = PendingIntent.getBroadcast(c, if (yedek) 57 else 51,
        Intent(c, EzanAlici::class.java).putExtra("vakit", i).putExtra("zaman", ms),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Sıradaki ezanın alarmını kurar (öncekini siler). Kaçmış ezan varsa alarm hemen gelir. */
    @Synchronized fun kur(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(alarmNiyeti(c)); am.cancel(alarmNiyeti(c, yedek = true))
        val (i, t) = siradaki(c) ?: return
        val ms = t.atZone(Vakit.TR).toInstant().toEpochMilli()
        Vakit.alarm(c, ms, alarmNiyeti(c, i, ms))
        // Kesin saat izni sonradan kapatılırsa Android kesin alarmı haber vermeden siler; bu yaklaşık yedek kalır
        if (Build.VERSION.SDK_INT >= 31 && Vakit.kesinAlarm(c)) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms + 120_000, alarmNiyeti(c, i, ms, true))
    }

    /** Uygulamadaki kart için durum: vakitler açık mı, ses adları, sıradaki ezan ve ezanı engelleyebilecek her şey. */
    fun durum(c: Context): String {
        val acik = JSONArray(); val ad = JSONArray()
        for (i in 0..5) { acik.put(acik(c, i)); ad.put(sesAdi(c, i)) }
        val simdi = LocalDateTime.now(Vakit.TR)
        val s = Zincir.siradaki(Vakit.gunler(c), VAKITLER.filter { acik(c, it) }.toSet(), simdi, simdi)
        return JSONObject().put("acik", acik).put("ad", ad)
            .put("siradaki", if (s == null) "" else "${Vakit.ADLAR[s.first]} ${"%02d:%02d".format(s.second.hour, s.second.minute)}")
            .put("gunKaldi", Vakit.gunKaldi(c))
            .put("kesin", Vakit.kesinAlarm(c))
            .put("bildirim", bildirimAcik(c))
            .put("uyutma", Build.VERSION.SDK_INT >= 30 && !c.packageManager.isAutoRevokeWhitelisted)
            .put("eskiUygulama", try { c.packageManager.getPackageInfo("net.gununayeti", 0); true } catch (e: Exception) { false })
            .toString()
    }

    fun bildirimAcik(c: Context) = (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Vakit saati "HH:MM" (bildirimde gösterilir). */
    fun saat(c: Context, i: Int, ms: Long): String? {
        val gun = if (ms > 0) Instant.ofEpochMilli(ms).atZone(Vakit.TR).toLocalDate() else LocalDate.now(Vakit.TR)
        return Vakit.gunler(c)[gun.toString()]?.getOrNull(i)
    }

    /** Vaktinde gelen ezan: ses servisi. Android buna yalnız kesin alarmla uyandırıldığında izin verir. */
    fun cal(c: Context, i: Int, ms: Long) { c.startForegroundService(Intent(c, EzanServisi::class.java).putExtra("vakit", i).putExtra("zaman", ms)) }
    /** "Dene" düğmesi: uygulama ekrandayken çalar, özel izin gerekmez. */
    fun dene(c: Context, i: Int) { c.startService(Intent(c, EzanServisi::class.java).putExtra("vakit", i).putExtra("deneme", true)) }

    // ---- Bildirimler ----
    fun kanallar(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("ezan", "Ezan", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null); enableVibration(false); description = "Vakit girince kısa ezan" })
        nm.createNotificationChannel(NotificationChannel("vakit", "Vakit bildirimi", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true); description = "Kesin saat izni yokken vakit girişini kısa sesle bildirir" })
        nm.createNotificationChannel(NotificationChannel("bilgi", "Bilgi", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Geciken vakitler ve vakit verisi uyarıları" })
    }

    fun uygulamayiAc(c: Context): PendingIntent = PendingIntent.getActivity(c, 53, Intent(c, AnaEkran::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun bildir(c: Context, no: Int, kanal: String, baslik: String, yazi: String) {
        if (!bildirimAcik(c)) return
        kanallar(c)
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(no, Notification.Builder(c, kanal)
            .setSmallIcon(R.drawable.ic_ezan).setContentTitle(baslik).setContentText(yazi)
            .setStyle(Notification.BigTextStyle().bigText(yazi)).setContentIntent(uygulamayiAc(c)).setAutoCancel(true).build())
    }

    /** Ses servisi başlatılamadığında ya da ezan geciktiğinde: gerçek vaktiyle sıradan bildirim. */
    fun vakitBildir(c: Context, i: Int, ms: Long, sesli: Boolean) =
        bildir(c, 55, if (sesli) "vakit" else "bilgi", "${Vakit.ADLAR[i]} vakti", "Vakit ${saat(c, i, ms) ?: ""} itibarıyla girdi.")

    /** Ezan açıkken vakitler bitmek üzereyse haber ver (vakitler internetten yenilenir). */
    fun veriUyarisi(c: Context) {
        val kaldi = Vakit.gunKaldi(c)
        if (!herhangiAcik(c) || Vakit.sehir(c) == null || kaldi >= 7) return
        bildir(c, 56, "bilgi", "Vakitler yenilenemedi", if (kaldi > 0) "Telefonda $kaldi günlük vakit kaldı. İnterneti açıp uygulamaya gir, yoksa ezan çalmaz."
            else "Telefondaki vakitler bitti, ezan çalmıyor. İnterneti açıp uygulamaya gir.")
    }
}

/** Vakit girdi: ezanı çal, sonra sıradakini kur. */
class EzanAlici : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val v = i.getIntExtra("vakit", -1); val ms = i.getLongExtra("zaman", 0)
        try {
            if (v >= 0 && !Ezan.zatenCalindi(c, ms)) {
                val karar = Zincir.karar(Ezan.acik(c, v), System.currentTimeMillis() - ms)
                if (System.currentTimeMillis() >= ms - 60_000) Ezan.calindi(c, ms)
                when (karar) {
                    Zincir.Karar.CAL -> if (Vakit.kesinAlarm(c)) try { Ezan.cal(c, v, ms) } catch (e: Exception) { Ezan.vakitBildir(c, v, ms, true) }
                                        else Ezan.vakitBildir(c, v, ms, true)
                    Zincir.Karar.SESSIZ -> Ezan.vakitBildir(c, v, ms, false)
                    Zincir.Karar.ATLA -> {}
                }
            }
        } catch (_: Exception) {
        } finally {
            try { Ezan.kur(c) } catch (_: Exception) {}   // zincir: sıradaki ezanı kur
        }
    }
}

/** Ezanı çalan kısa ömürlü servis: bildirimde "Durdur" düğmesi; ses bitince ya da 25 sn sonra yavaşça kısılıp kapanır. */
class EzanServisi : Service() {
    private var oynatici: MediaPlayer? = null
    private var odak: AudioFocusRequest? = null
    private val el = Handler(Looper.getMainLooper())
    private lateinit var ses: AudioManager

    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); ses = getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i == null || i.action == "DURDUR") { kapat(); return START_NOT_STICKY }
        val v = i.getIntExtra("vakit", 0); val ms = i.getLongExtra("zaman", 0); val deneme = i.getBooleanExtra("deneme", false)
        birak()
        val b = bildirim(v, ms, deneme)
        if (deneme) { if (Ezan.bildirimAcik(this)) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NO, b) }
        else try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NO, b, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED) else startForeground(NO, b)
        } catch (e: Exception) { // izin tam bu anda geri alındıysa: sıradan bildirim
            Ezan.vakitBildir(this, v, ms, true); stopSelf(); return START_NOT_STICKY
        }
        val gorusme = ses.mode != AudioManager.MODE_NORMAL
        if (gorusme || (!deneme && ses.ringerMode != AudioManager.RINGER_MODE_NORMAL)) titreVeKapat()
        else try { cal(v) } catch (_: Exception) { birak(); try { varsayilanCal() } catch (_: Exception) { birak(); titreVeKapat() } }
        return START_NOT_STICKY
    }

    private fun titreVeKapat() { titret(); el.postDelayed({ kapat() }, 4000) }

    private fun cal(v: Int) { val d = Ezan.sesDosya(this, v); if (d.exists()) baslat { it.setDataSource(d.path) } else varsayilanCal() }
    private fun varsayilanCal() = baslat { it.setDataSource(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)) }

    private fun baslat(kaynak: (MediaPlayer) -> Unit) {
        val nitelik = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val mp = MediaPlayer(); oynatici = mp
        mp.setAudioAttributes(nitelik)
        kaynak(mp)
        mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
        mp.setOnCompletionListener { kapat() }
        mp.setOnErrorListener { _, _, _ -> kapat(); true }
        mp.prepare()
        // Müzik çalıyorsa ezan süresince sussun; telefon çalarsa ezan hemen kesilsin
        odak = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(nitelik)
            .setOnAudioFocusChangeListener({ d -> if (d == AudioManager.AUDIOFOCUS_LOSS || d == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) kapat() }, el)
            .build().also { ses.requestAudioFocus(it) }
        mp.start()
        el.postDelayed({ kis(1f) }, Ezan.EN_UZUN_MS) // uzun ses 25. saniyede 1,5 sn'de kısılarak dursun
    }

    private fun kis(s: Float) {
        val mp = oynatici ?: return
        if (s <= 0f) { kapat(); return }
        try { mp.setVolume(s, s) } catch (_: Exception) {}
        el.postDelayed({ kis(s - 0.07f) }, 100)
    }

    private fun titret() {
        val t: Vibrator = if (Build.VERSION.SDK_INT >= 31) (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                          else @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
        t.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 250, 500, 250, 900), -1))
    }

    private fun bildirim(v: Int, ms: Long, deneme: Boolean): Notification {
        Ezan.kanallar(this)
        val durdur = PendingIntent.getService(this, 52, Intent(this, EzanServisi::class.java).setAction("DURDUR"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "ezan")
            .setSmallIcon(R.drawable.ic_ezan)
            .setContentTitle("${Vakit.ADLAR[v]} vakti" + if (deneme) " (deneme)" else "")
            .setContentText(Ezan.saat(this, v, ms) ?: "Ezan okunuyor")
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(Ezan.uygulamayiAc(this)).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "⏹ Durdur", durdur).build())
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .build()
    }

    /** Çalan sesi ve bekleyen işleri bırakır (servis açık kalır). */
    private fun birak() {
        el.removeCallbacksAndMessages(null)
        try { oynatici?.release() } catch (_: Exception) {}
        oynatici = null
        odak?.let { ses.abandonAudioFocusRequest(it) }; odak = null
    }

    private fun kapat() {
        birak()
        stopForeground(STOP_FOREGROUND_REMOVE)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(NO)
        stopSelf()
    }

    override fun onDestroy() { birak(); (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(NO); super.onDestroy() }
    private companion object { const val NO = 54 }
}
