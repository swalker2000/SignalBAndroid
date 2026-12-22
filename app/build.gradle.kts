plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "su.lpkm.signalb"
    compileSdk = 35

    defaultConfig {
        applicationId = "su.lpkm.signalb"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        val signalbPublicUrl = ((findProperty("signalbPublicUrl") as String?) ?: "http://10.0.2.2:6070")
            .trim()
            .trimEnd('/')
        buildConfigField("String", "DEFAULT_SERVER", "\"$signalbPublicUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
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
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
