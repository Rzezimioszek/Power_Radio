import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Klucz przesyłania (upload key) do Sklepu Play — poza repozytorium:
 * plik keystore.properties w katalogu głównym (tworzy go tools/utworz-klucz.sh)
 * albo zmienne środowiskowe POWERRADIO_KEYSTORE_FILE / _PASSWORD / POWERRADIO_KEY_ALIAS / POWERRADIO_KEY_PASSWORD (CI).
 * Bez nich wydanie buduje się niepodpisane (do sprawdzenia lokalnego).
 */
val releaseSigning: Map<String, String>? = run {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        val props = Properties().apply { file.inputStream().use(::load) }
        listOf("storeFile", "storePassword", "keyAlias", "keyPassword").associateWith { props.getProperty(it) ?: "" }
    } else {
        System.getenv("POWERRADIO_KEYSTORE_FILE")?.let { path ->
            mapOf(
                "storeFile" to path,
                "storePassword" to System.getenv("POWERRADIO_KEYSTORE_PASSWORD").orEmpty(),
                "keyAlias" to System.getenv("POWERRADIO_KEY_ALIAS").orEmpty(),
                "keyPassword" to System.getenv("POWERRADIO_KEY_PASSWORD").orEmpty(),
            )
        }
    }
}

android {
    namespace = "io.github.rzezimioszek.powerradio"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        // Identyfikator w Sklepie Play — po pierwszej publikacji nie można go zmienić.
        applicationId = "io.github.rzezimioszek.power_radio"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        // Kolejne wydania: zwiększaj versionCode (Sklep Play przyjmuje tylko większy niż poprzedni).
        versionCode = 102
        versionName = "1.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        releaseSigning?.let { cfg ->
            create("release") {
                storeFile = rootProject.file(cfg.getValue("storeFile"))
                storePassword = cfg.getValue("storePassword")
                keyAlias = cfg.getValue("keyAlias")
                keyPassword = cfg.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        localeFilters += listOf("pl", "en")
    }
}

dependencies {
    implementation(project(":core:player"))
    implementation(project(":core:ui"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.tv.material)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
