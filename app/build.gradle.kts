plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "su.lpkm.signalb"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        val signalbPublicUrl = ((findProperty("signalbPublicUrl") as String?) ?: "http://10.0.2.2:6070")
            .trim()
            .trimEnd('/')
        buildConfigField("String", "DEFAULT_SERVER", "\"$signalbPublicUrl\"")
        val branch = currentGitBranch()
        applicationId = applicationIdFor(branch)
        val appName = if (branch.isBlank() || branch == "main") "SignalB" else "SignalB $branch"
        resValue("string", "app_name", appName)
        buildConfigField("String", "GIT_BRANCH", "\"$branch\"")
    }

    buildFeatures {
        buildConfig = true
        resValues = true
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
    implementation("androidx.car.app:app:1.8.0")
    implementation("androidx.car.app:app-projected:1.8.0")
}

fun applicationIdFor(branch: String): String {
    if (branch.isBlank() || branch == "main") return "su.lpkm.signalb"
    val slug = branch.lowercase()
        .replace(Regex("[^a-z0-9_]+"), "_")
        .trim('_')
        .ifBlank { "branch" }
    val safe = if (slug.first().isDigit()) "b$slug" else slug
    return "su.lpkm.signalb.$safe"
}

fun currentGitBranch(): String {
    val fromProperty = (findProperty("signalbBranch") as String?)?.trim().orEmpty()
    if (fromProperty.isNotBlank()) return fromProperty
    val fromEnv = System.getenv("SIGNALB_ANDROID_BRANCH")?.trim().orEmpty()
    if (fromEnv.isNotBlank()) return fromEnv
    return try {
        val process = ProcessBuilder("git", "rev-parse", "--abbrev-ref", "HEAD")
            .directory(rootProject.projectDir)
            .redirectErrorStream(true)
            .start()
        val text = process.inputStream.bufferedReader().readText().trim()
        process.waitFor()
        if (process.exitValue() == 0 && text.isNotBlank() && text != "HEAD") text else "main"
    } catch (_: Exception) {
        "main"
    }
}
