plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Adres zdalnej listy kuratorowanej (raw `stations/stations.json` z repozytorium).
 * Pusty = tylko kopia wbudowana. Ustaw w gradle.properties: powerradio.stationsUrl=https://…
 */
val stationsUrl: String = providers.gradleProperty("powerradio.stationsUrl").getOrElse("")

android {
    namespace = "io.github.rzezimioszek.powerradio.core.data"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        buildConfigField("String", "STATIONS_URL", "\"$stationsUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Jedno źródło prawdy: stations/stations.json w katalogu głównym trafia do assets (kopia offline).
    sourceSets.getByName("main").assets.directories.add(rootProject.file("stations").path)
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.core)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
}
