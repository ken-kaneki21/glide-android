import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.gharaudio.launcher"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.gharaudio.launcher"
        minSdk = 28
        targetSdk = 37
        versionCode = 11014
        versionName = "1.14.0-offline-preview"
        ndk { abiFilters += listOf("arm64-v8a") } // Verified LG G6 ABI; no NDK build is required.

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            signingConfig = null // Public code only; configure signing locally. Original personal key is unchanged.
            proguardFiles("speech-proguard.pro")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

val speechInputs = providers.gradleProperty("glideSpeechInputs").orNull
    ?: error("Set -PglideSpeechInputs to the verified local Vosk/JNA AAR directory; weights are imported separately.")
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty("glideSpeechModelFixture", file("$speechInputs/vosk-model-small-en-us-0.15.zip").absolutePath)
    systemProperty("glideHindiModelFixture", providers.gradleProperty("glideHindiModelFixture")
        .getOrElse(file("$speechInputs/vosk-model-small-hi-0.22.zip").absolutePath))
}
fun verifiedSpeechAar(name: String, expected: String, directory: String = speechInputs): File {
    val artifact = file("$directory/$name")
    check(artifact.isFile) { "Missing speech runtime: $name" }
    val digest = MessageDigest.getInstance("SHA-256")
    artifact.inputStream().use { stream ->
        val bytes = ByteArray(65536)
        while (true) { val n = stream.read(bytes); if (n < 0) break; digest.update(bytes, 0, n) }
    }
    check(digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == expected) { "Speech runtime SHA-256 mismatch: $name" }
    return artifact
}

dependencies {
    val visionInputs = providers.gradleProperty("glideToolInputs").get()
    android.sourceSets.getByName("main").assets.srcDir(file("$visionInputs/runtime-assets"))
    verifiedSpeechAar("runtime-assets/translation/bergamot-translator-worker.js", "748b2418418a2ffc6e70721aeb10098d8e6fb589ea156b91f4ae8bc3490d8f7a", visionInputs)
    verifiedSpeechAar("runtime-assets/translation/bergamot-translator-worker.wasm", "95a2b58dd6773bf1b3f345d71f9149928b9f75f4ec9c9064c0b3e42c298671b2", visionInputs)
    verifiedSpeechAar("runtime-assets/translation/translator-worker.js", "90257af9ee0758983501bdce77ca7ec168cd7360d4689298c20a81b0251d6b62", visionInputs)
    implementation(files(verifiedSpeechAar("tesseract.aar", "bce5d6413a1a5ae3d7240033fbbc851ba3217d0a08d9769400e17a077f42cb2a", visionInputs)))
    implementation(files(verifiedSpeechAar("tflite.aar", "709db81fbfba461b1ed27e9c1e83817c2d7cc60469074eaa36c88fb8dbea4886", visionInputs)))
    implementation(files(verifiedSpeechAar("tflite-api.jar", "2609bfc6adcb0551866411dabde4b47cd767e72cbd391654b717826aadcf5783", visionInputs)))

    implementation(files(verifiedSpeechAar("vosk-android-0.3.75.aar", "ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad")))
    implementation(files(verifiedSpeechAar("jna-5.18.1.aar", "7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0")))
    implementation("androidx.media3:media3-exoplayer:1.10.1")
    implementation("androidx.media3:media3-session:1.10.1")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.media:media:1.7.0")
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// The GitHub build must exclude private fonts even when imported locally.
tasks.named("preBuild").configure {
    doFirst {
        check(fileTree("src").matching { include("**/zegoe_*.ttf") }.isEmpty) { "Remove private fonts from the GitHub build tree." }
    }
}
