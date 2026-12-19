plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Offline speech engine and models, too large for git: see tools/get_voice_models.py.
val voiceEngine = rootProject.file("models/engine/sherpa-onnx-2.0.4.aar")
// -PlightVoice=true leaves the Hindi and Telugu speech models (2 x 138 MB) out of the APK; install them later with VoicePacks.
val lightVoice = (project.findProperty("lightVoice") as String?) == "true"
val voiceAssets: File = if (lightVoice) layout.buildDirectory.dir("voiceAssetsLight").get().asFile else rootProject.file("models/assets")
if (lightVoice) {
    val stage = tasks.register<Copy>("stageLightVoiceAssets") {
        from(rootProject.file("models/assets")) { exclude("voice/hi/**", "voice/te/**") }
        into(voiceAssets)
    }
    tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(stage) }
}

android {
    namespace = "com.hc05.companion"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hc05.companion" + ((project.findProperty("idSuffix") as String?)?.takeIf { it.isNotBlank() } ?: "")   // -PidSuffix=.lan installs beside an existing app
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Smaller installs: ./gradlew :app:assembleRelease -PabiOnly=arm64-v8a (nearly every phone sold since 2017).
        // Default keeps both 32- and 64-bit ARM, as before.
        val only = (project.findProperty("abiOnly") as String?)?.takeIf { it.isNotBlank() }
        ndk { abiFilters += if (only != null) listOf(only) else listOf("arm64-v8a", "armeabi-v7a") }
    }

    sourceSets.getByName("main").assets.srcDir(voiceAssets)
    // Recordings made by tools/make_test_audio.ps1, used only by the device tests.
    sourceSets.getByName("androidTest").assets.srcDir(rootProject.file("models/work/test-audio"))
    // The models are mapped straight from the APK.
    androidResources { noCompress += "onnx" }

    buildTypes {
        debug {
            ndk { abiFilters += "x86_64" }
            buildConfigField("boolean", "OLLAMA_DEV_ENABLED", "true")
            buildConfigField("String", "OLLAMA_BASE_URL", "\"http://10.0.2.2:11434\"")
            buildConfigField("String", "OLLAMA_MODEL_ID", "\"gemma4:e2b\"")
        }
        release {
            buildConfigField("boolean", "OLLAMA_DEV_ENABLED", "false")
            buildConfigField("String", "OLLAMA_BASE_URL", "\"\"")
            buildConfigField("String", "OLLAMA_MODEL_ID", "\"\"")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    val required = listOf(voiceEngine, rootProject.file("models/assets/voice/en/files.list"))
    doFirst {
        check(required.all { it.exists() }) {
            "Offline voice files are missing. Run: python tools/get_voice_models.py, " +
                "then python tools/prepare_voice_models.py"
        }
    }
}

dependencies {
    implementation(files(voiceEngine))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.room.runtime)
    androidTestImplementation(libs.androidx.room.ktx)
    implementation(project(":core:model"))
    implementation(project(":core:p2p"))
    implementation(libs.androidx.room.runtime)
    implementation(project(":core:ai-contract"))
    implementation(project(":core:ai-runtime"))
    implementation(project(":core:ai-native"))
    implementation(project(":core:localization"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:database"))
    implementation(project(":core:data"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
