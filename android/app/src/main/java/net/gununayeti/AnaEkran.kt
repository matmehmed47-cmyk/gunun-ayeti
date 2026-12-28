package net.gununayeti

import android.annotation.SuppressLint
import android.app.Activity
import android.app.StatusBarManager
import android.graphics.Color
import android.graphics.drawable.Icon
import android.app.WallpaperManager
import android.content.ClipData
import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.Manifest
import android.content.pm.PackageManager
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS as LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS as LIGHT_STATUS_BARS
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import java.io.File

/** Ekranları uygulamanın içinden (assets/www) gösterir; internetten sayfa açmaz.
 *  Kilit ekranı, ezan, paylaşma ve kaydetme için köprü sağlar. */
class AnaEkran : Activity() {
    private val KOK = "https://appassets.androidplatform.net/assets/www/"
    private val YEREL = KOK + "index.html"
    private lateinit var web: WebView
    private var dosyaSecici: ValueCallback<Array<Uri>>? = null
    private var konumBekleyen: Pair<String, GeolocationPermissions.Callback>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val yukleyici = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        web = WebView(this)
        val cerceve = FrameLayout(this).apply { setBackgroundColor(Color.rgb(243, 246, 245)); addView(web) }
        setContentView(cerceve)
        kenarBosluklari(cerceve)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.settings.setGeolocationEnabled(true)
        web.addJavascriptInterface(Kopru(), "Android")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                yukleyici.shouldInterceptRequest(r.url)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.toString().startsWith(KOK)) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (_: Exception) { mesaj("Bağlantıyı açacak uygulama yok.") }
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            // Kıble için konum: önce Android izni, sonra sayfaya ver
            override fun onGeolocationPermissionsShowPrompt(origin: String, cb: GeolocationPermissions.Callback) {
                if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    cb.invoke(origin, true, false)
                } else {
                    konumBekleyen = origin to cb
                    requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 8)
                }
            }
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                dosyaSecici?.onReceiveValue(null)
                dosyaSecici = cb
                // Sayfa ne istiyorsa onu aç: fotoğraf ya da ezan sesi
                val ses = p.acceptTypes.any { it.startsWith("audio") }
                val i = Intent(Intent.ACTION_GET_CONTENT).setType(if (ses) "audio/*" else "image/*").addCategory(Intent.CATEGORY_OPENABLE)
                startActivityForResult(Intent.createChooser(i, if (ses) "Ezan sesi seç" else "Fotoğraf seç"), 7)
                return true
            }
        }
        web.loadUrl(if (intent?.getBooleanExtra("kible", false) == true && savedInstanceState == null) "$YEREL#kible" else YEREL)
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { geri() }
        Ezan.kanallar(this)
    }

    /** Android 15+ ekranı kenardan kenara açar: içerik durum çubuğunun, çentiğin ve klavyenin altında kalmasın. */
    private fun kenarBosluklari(v: View) {
        if (Build.VERSION.SDK_INT < 30) return
        window.setDecorFitsSystemWindows(false)
        window.insetsController?.setSystemBarsAppearance(LIGHT_STATUS_BARS or LIGHT_NAVIGATION_BARS, LIGHT_STATUS_BARS or LIGHT_NAVIGATION_BARS)
        v.setOnApplyWindowInsetsListener { g, ic ->
            val b = ic.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            g.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsets.CONSUMED
        }
    }

    /** Her öne gelişte: vakitleri gerekirse yenile, alarmları tazele. */
    override fun onResume() {
        super.onResume()
        val c = applicationContext
        Thread {
            try { Zamanlayici.kur(c) } catch (_: Exception) {}
            try { Ezan.kur(c); Vakit.alarmKur(c) } catch (_: Exception) {}
            if (Vakit.gerekirseIndir(c) == Vakit.Sonuc.YENILENDI) {
                try { Ezan.kur(c); Vakit.alarmKur(c) } catch (_: Exception) {}
                runOnUiThread { if (!isDestroyed) web.evaluateJavascript("window.vakitYenilendi && vakitYenilendi()", null) }
            }
        }.start()
    }

    override fun onDestroy() { super.onDestroy(); web.destroy() }

    /** Geri: önce açık pencereyi kapatır, sonra alt sayfadan döner, en son uygulamadan çıkar. */
    private fun geri() {
        web.evaluateJavascript("!!(window.geriBas && geriBas())") { s ->
            if (s == "true") return@evaluateJavascript
            if (web.canGoBack() && web.url?.startsWith(YEREL) != true) web.goBack() else finish()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 8) {
            val izin = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            konumBekleyen?.let { (o, cb) -> cb.invoke(o, izin, false) }
            konumBekleyen = null
        }
    }

    /** Uygulama açıkken kıble kutucuğuna basılırsa pusulayı aç. */
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i); setIntent(i)
        if (i.getBooleanExtra("kible", false)) web.evaluateJavascript("window.kibleAcDis ? kibleAcDis() : (location.href = 'index.html#kible')", null)
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 7) {
            val u = data?.data
            dosyaSecici?.onReceiveValue(if (resultCode == RESULT_OK && u != null) arrayOf(u) else null)
            dosyaSecici = null
        }
    }

    @Deprecated("Activity API")
    override fun onBackPressed() = geri() // Android 12 ve öncesi

    /** Bildirim izni: "Durdur" düğmesi ve vakit uyarıları için. Daha önce kalıcı reddedildiyse ayar ekranını açar. */
    private fun bildirimIzniIste(ayaraGit: Boolean) = runOnUiThread {
        if (Ezan.bildirimAcik(this)) return@runOnUiThread
        val ayar = getSharedPreferences("ezan", MODE_PRIVATE)
        val sorulabilir = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (!ayar.getBoolean("bildirimSoruldu", false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        if (sorulabilir) { ayar.edit().putBoolean("bildirimSoruldu", true).apply(); requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 9) }
        else if (ayaraGit) ayarAc(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    private fun ayarAc(i: Intent) = runOnUiThread {
        try { startActivity(i) } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } catch (_: Exception) { mesaj("Ayar ekranı açılamadı.") }
        }
    }

    private fun mesaj(s: String) = runOnUiThread { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }

    inner class Kopru {
        @JavascriptInterface fun var_mi(): Boolean = true
        /** Telefonda kayıtlı ayarlar: site ile yerel kopya arasında geçişte kaybolmasın diye web bunları geri okur. */
        @JavascriptInterface fun vakitOku(): String = Vakit.metin(this@AnaEkran)
        @JavascriptInterface fun fotoOku(): String = try { Base64.encodeToString(File(filesDir, "foto.jpg").readBytes(), Base64.NO_WRAP) } catch (e: Exception) { "" }
        @JavascriptInterface fun yerOku(): String = Ayar.yer(this@AnaEkran)
        @JavascriptInterface fun surumAdi(): String = BuildConfig.VERSION_NAME

        /** Kullanıcının fotoğrafı (base64 JPEG). Boş metin = fotoğrafı sil. */
        @JavascriptInterface fun fotoKaydet(b64: String) {
            val f = File(filesDir, "foto.jpg")
            if (b64.isEmpty()) { f.delete(); return }
            f.writeBytes(Base64.decode(b64, Base64.DEFAULT))
        }
        @JavascriptInterface fun yerAyarla(yer: String) = Ayar.yerKoy(this@AnaEkran, yer)
        @JavascriptInterface fun boyutOku(): Int = Ayar.boyut(this@AnaEkran)
        @JavascriptInterface fun boyutAyarla(i: Int) = Ayar.boyutKoy(this@AnaEkran, i)
        // ---- Ezan ----
        @JavascriptInterface fun ezanDurum(): String = Ezan.durum(this@AnaEkran)
        @JavascriptInterface fun ezanAyarla(i: Int, acik: Boolean) { Ezan.acikKoy(this@AnaEkran, i, acik); if (acik) bildirimIzniIste(false) }
        @JavascriptInterface fun ezanSesKaydet(i: Int, b64: String, ad: String): Boolean = try {
            Ezan.sesKaydet(this@AnaEkran, i, Base64.decode(b64, Base64.DEFAULT), ad) } catch (e: Exception) { false }
        @JavascriptInterface fun ezanSesSil(i: Int) = Ezan.sesSil(this@AnaEkran, i)
        @JavascriptInterface fun ezanDene(i: Int) { try { Ezan.dene(this@AnaEkran, i) } catch (_: Exception) { mesaj("Ses çalınamadı.") } }
        @JavascriptInterface fun ezanDurdur() { try { startService(Intent(this@AnaEkran, EzanServisi::class.java).setAction("DURDUR")) } catch (_: Exception) {} }
        @JavascriptInterface fun kesinIzin() {
            if (Build.VERSION.SDK_INT >= 31) ayarAc(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
        @JavascriptInterface fun bildirimIzin() = bildirimIzniIste(true)
        /** "Kullanılmıyorsa uygulamayı duraklat" ayarı. */
        @JavascriptInterface fun uyutmaAyari() {
            if (Build.VERSION.SDK_INT >= 30) ayarAc(Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, Uri.parse("package:$packageName")))
        }
        /** Şehrin vakit verisi (vakitler/<id>.json içeriği). Boş = şehir kaldırıldı. Bozuk veri kaydedilmez, false döner. */
        @JavascriptInterface fun vakitKaydet(json: String): Boolean {
            val c = this@AnaEkran
            try { Vakit.kaydet(c, json) } catch (e: Exception) { return false }
            try { Zamanlayici.kur(c); Vakit.alarmKur(c); Ezan.kur(c) } catch (_: Exception) {}
            if (Ayar.otomatik(c)) try { KilitCizici.uygula(c) } catch (_: Exception) {}
            return true
        }
        @JavascriptInterface fun otomatik(): Boolean = Ayar.otomatik(this@AnaEkran)
        @JavascriptInterface fun otomatikAyarla(acik: Boolean) {
            Ayar.otomatikKoy(this@AnaEkran, acik)
            Zamanlayici.kur(this@AnaEkran)
            Vakit.alarmKur(this@AnaEkran)
        }
        /** Canlı duvar kağıdı kilit ekranında gerçekten kurulu mu. */
        @JavascriptInterface fun canliMi(): Boolean = Ayar.canliGercek(this@AnaEkran)
        /** Fotoğrafları indir, sonra telefonun "duvar kağıdı olarak ayarla" ekranını aç. Ayar ancak kullanıcı orada onaylarsa değişir. */
        @JavascriptInterface fun canliAc() {
            val c = this@AnaEkran
            mesaj("Fotoğraflar hazırlanıyor, biraz bekle…")
            Thread {
                try { FotoHavuz.yenile(c, true) } catch (_: Exception) {}
                if (Build.VERSION.SDK_INT < 34 && Ayar.canliKurulu(c)) { // ana ekranda zaten kurulu: üstündeki sabit kilit resmini kaldırmak yeter
                    Ayar.canliKoy(c, true)
                    try { WallpaperManager.getInstance(c).clear(WallpaperManager.FLAG_LOCK) } catch (_: Exception) {}
                    try { Zamanlayici.kur(c) } catch (_: Exception) {}
                    mesaj("Canlı duvar kağıdı kilit ekranında.")
                    runOnUiThread { web.evaluateJavascript("window.canliGosterDis && canliGosterDis()", null) }
                    return@Thread
                }
                Ayar.canliIstendiKoy(c, true)
                runOnUiThread {
                    try {
                        startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(c, CanliDuvar::class.java)))
                    } catch (e: Exception) {
                        try { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) } catch (_: Exception) { Ayar.canliIstendiKoy(c, false); mesaj("Bu telefon canlı duvar kağıdını desteklemiyor.") }
                    }
                }
            }.start()
        }
        /** Kendi fotoğrafına dön: kilit ekranına sabit resmi koy. */
        @JavascriptInterface fun canliKapat(): String = try {
            val c = this@AnaEkran
            KilitCizici.uygula(c, true)
            Ayar.canliIstendiKoy(c, false); Ayar.canliKoy(c, false); Ayar.otomatikKoy(c, true)
            Zamanlayici.kur(c); Vakit.alarmKur(c)
            mesaj("Kilit ekranında artık kendi fotoğrafın var. Ana ekranı telefon ayarlarından değiştirebilirsin.")
            "tamam"
        } catch (e: Exception) { "hata: " + (e.message ?: e.javaClass.simpleName) }

        /** Bildirim paneline Kıble kutucuğunu ekle (Android 13+ telefon kendisi sorar). */
        @JavascriptInterface fun kutucukEkle(): Boolean {
            if (Build.VERSION.SDK_INT < 33) return false
            val sb = getSystemService(StatusBarManager::class.java)
            runOnUiThread {
                sb.requestAddTileService(ComponentName(this@AnaEkran, KibleKutucuk::class.java), "Kıble",
                    Icon.createWithResource(this@AnaEkran, R.drawable.ic_kible), mainExecutor) { s ->
                    if (s == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || s == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
                        mesaj("Kıble kutucuğu bildirim panelinde.")
                }
            }
            return true
        }

        /** Hemen kilit ekranına uygular: "tamam", "canli" (canlı duvar kağıdı açık, dokunulmadı) ya da "hata: …". */
        @JavascriptInterface fun simdiUygula(): String = try {
            if (KilitCizici.uygula(this@AnaEkran)) "tamam" else "canli"
        } catch (e: Exception) { "hata: " + (e.message ?: e.javaClass.simpleName) }

        private fun resimPaylas(b: ByteArray, ad: String, tur: String, metin: String?) {
            val dir = File(cacheDir, "paylas").apply { mkdirs() }
            val f = File(dir, ad).apply { writeBytes(b) }
            val uri = FileProvider.getUriForFile(this@AnaEkran, "$packageName.dosya", f)
            val i = Intent(Intent.ACTION_SEND).setType(tur).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = ClipData.newRawUri(null, uri)
            if (metin != null) i.putExtra(Intent.EXTRA_TEXT, metin)
            runOnUiThread { startActivity(Intent.createChooser(i, "Paylaş")) }
        }
        @JavascriptInterface fun paylas(b64: String, metin: String) = try {
            resimPaylas(Base64.decode(b64, Base64.DEFAULT), "gunun-ayeti.png", "image/png", metin)
        } catch (e: Exception) { mesaj("Paylaşılamadı.") }
        @JavascriptInterface fun kaydet(b64: String, ad: String) {
            try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                if (Build.VERSION.SDK_INT < 29) { // Android 8-9: galeriye yazmak ek izin ister; menüden "Galeri / Fotoğraflar" seçilir
                    mesaj("Açılan menüden galeriye kaydet."); resimPaylas(bytes, "gunun-ayeti.jpg", "image/jpeg", null); return
                }
                run {
                    val cv = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, ad)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Günün Ayeti")
                    }
                    val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)!!
                    contentResolver.openOutputStream(u)!!.use { it.write(bytes) }
                }
                mesaj("Galeriye kaydedildi")
            } catch (e: Exception) { mesaj("Kaydedilemedi: " + e.message) }
        }
    }
}
