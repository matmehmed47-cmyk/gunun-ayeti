package net.gununayeti

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** Her sabah 07:00'de kilit ekranını yeniler. */
class KilitIsci(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result = try {
        val c = applicationContext
        if (Ayar.canliGercek(c)) FotoHavuz.yenile(c)
        if (Ayar.otomatik(c)) KilitCizici.uygula(c)
        Vakit.alarmKur(c)
        Ezan.kur(c)
        Result.success()
    } catch (e: Exception) { if (runAttemptCount < 5) Result.retry() else Result.failure() }
}

/** Günde bir: vakitleri gerekirse yeniler ve ezan alarmını her durumda yeniden kurar. Kilit ekranı ayarına bağlı değildir. */
class VakitIsci(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val c = applicationContext
        val s = try { Vakit.gerekirseIndir(c) } catch (e: Exception) { Vakit.Sonuc.OLMADI }
        try { Ezan.kur(c); Vakit.alarmKur(c) } catch (_: Exception) {}
        try { Ezan.veriUyarisi(c) } catch (_: Exception) {}
        return if (s == Vakit.Sonuc.OLMADI && runAttemptCount < 6) Result.retry() else Result.success()
    }
}

object Zamanlayici {
    private const val KILIT = "gunluk-kilit"
    private const val VAKIT = "gunluk-vakit"

    fun kur(c: Context) {
        val wm = WorkManager.getInstance(c)
        if (Vakit.sehir(c) == null) wm.cancelUniqueWork(VAKIT)
        else wm.enqueueUniquePeriodicWork(VAKIT, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<VakitIsci>(24, TimeUnit.HOURS)
                .setInitialDelay(6, TimeUnit.HOURS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES).build())
        if (!Ayar.otomatik(c) && !Ayar.canliGercek(c)) { wm.cancelUniqueWork(KILIT); return }
        // Bugünün ayeti henüz konmadıysa (telefon sabah kapalıydı) hemen koy
        if (Ayar.otomatik(c) && !Ayar.canliGercek(c) && Ayar.cizilenGun(c) != LocalDate.now(Vakit.TR).toString())
            wm.enqueueUniqueWork("kilit-simdi", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<KilitIsci>().build())
        val simdi = LocalDateTime.now()
        var hedef = simdi.toLocalDate().atTime(LocalTime.of(7, 0))
        if (!hedef.isAfter(simdi)) hedef = hedef.plusDays(1)
        wm.enqueueUniquePeriodicWork(KILIT, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, // UPDATE eski başlangıcı korur, saat 07:00'den kayar
           
            PeriodicWorkRequestBuilder<KilitIsci>(24, TimeUnit.HOURS)
                .setInitialDelay(Duration.between(simdi, hedef).toMinutes(), TimeUnit.MINUTES).build())
    }
}
