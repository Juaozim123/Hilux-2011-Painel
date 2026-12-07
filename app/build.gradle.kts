plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.nobreeng.painelhilux"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.nobreeng.painelhilux"
        minSdk = 24
        targetSdk = 33
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = run
        versionName = "1.$run"
    }

    val ksFile = file("../painel.keystore")
    val ksPass = System.getenv("KEYSTORE_PASS") ?: ""
    if (ksFile.exists() && ksPass.isNotEmpty()) {
        signingConfigs {
            create("fixa") {
                storeFile = ksFile
                storePassword = ksPass
                keyAlias = "painel"
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        debug {
            if (ksFile.exists() && ksPass.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("fixa")
            }
        }
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("org.osmdroid:osmdroid-android:6.1.18")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
