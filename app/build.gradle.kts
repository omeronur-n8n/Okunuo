plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Firebase yapılandırması (google-services.json) varsa Google ile giriş ve bulut eşitleme açılır;
// yoksa uygulama yalnızca telefonda çalışır.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val buildNumber = (System.getenv("BUILD_NUMBER") ?: "1").toInt()

android {
    namespace = "com.omer.okunuo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.omeronur.okunuo"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        // Sadece 64-bit ARM: günümüz telefonlarının tamamı. x86/32-bit kütüphaneleri APK'yı ~45 MB şişiriyordu.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // İmza anahtarı repoda yok. Yerelde app/okunuo.keystore varsa onunla imzalanır,
    // yoksa Android'in varsayılan debug anahtarı kullanılır.
    val keystore = file("okunuo.keystore")
    if (keystore.exists()) {
        signingConfigs {
            create("okunuo") {
                storeFile = keystore
                storePassword = System.getenv("OKUNUO_STORE_PASSWORD") ?: "premiapp"
                keyAlias = System.getenv("OKUNUO_KEY_ALIAS") ?: "premiapp"
                keyPassword = System.getenv("OKUNUO_KEY_PASSWORD") ?: "premiapp"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (keystore.exists()) signingConfig = signingConfigs.getByName("okunuo")
        }
        getByName("release") {
            signingConfig = if (keystore.exists()) signingConfigs.getByName("okunuo") else signingConfigs.getByName("debug")
            // Kullanılmayan kodu ve kaynakları atar (R8).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("net.dankito.readability4j:readability4j:1.0.8")

    // Cihaz üzerinde çeviri (Google ML Kit): API anahtarı gerektirmez, dil paketleri bir kez iner.
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Google ile giriş + bulut eşitleme
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}
