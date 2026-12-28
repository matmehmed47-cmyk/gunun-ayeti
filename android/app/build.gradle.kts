plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "net.gununayeti"
    compileSdk = 36
    defaultConfig {
        // Play sürümü: link sürümünden (net.gununayeti) ayrı uygulama. Play'e yüklendikten sonra bir daha değişmez.
        // Hocam'ın telefon denemesi ayrı kimlik ve adla derlenir (play.yml), Play'deki uygulamayla karışmaz.
        applicationId = System.getenv("UYGULAMA_KIMLIK") ?: "net.gununayeti.app"
        manifestPlaceholders["ad"] = System.getenv("UYGULAMA_ADI") ?: "Günün Ayeti"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("SURUM_KODU") ?: "1").toInt()
        versionName = System.getenv("SURUM_ADI") ?: "1.0"
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        create("yayin") {
            storeFile = file(System.getenv("IMZA_DOSYA") ?: "imza.p12")
            storeType = "pkcs12"
            storePassword = System.getenv("IMZA_SIFRE")
            keyAlias = "gunun"
            keyPassword = System.getenv("IMZA_SIFRE")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (System.getenv("IMZA_SIFRE") != null) signingConfigs.getByName("yayin") else signingConfigs.getByName("debug")
        }
        // Emülatör denemesi: yayın sürümüyle aynı küçültme, yalnız sayfası dışarıdan denetlenebilir. Dağıtılmaz.
        create("deneme") {
            initWith(getByName("release"))
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    testImplementation("junit:junit:4.13.2")
}

// GitHub'da imza anahtarı yoksa yayın dosyası deneme imzasıyla çıkmasın.
if (System.getenv("GITHUB_ACTIONS") == "true" && System.getenv("IMZA_SIFRE").isNullOrEmpty()) {
    tasks.configureEach { if (name == "bundleRelease") doFirst { throw GradleException("İmza anahtarı yok") } }
}
