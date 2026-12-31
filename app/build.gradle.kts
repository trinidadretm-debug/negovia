import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.negovia.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.negovia.app"
        minSdk = 26
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 2
        versionName = "1.1.0"
        // Repositorio público donde se publican los APK: la app busca ahí las versiones nuevas.
        buildConfigField("String", "UPDATE_REPO", "\"${providers.gradleProperty("negovia.updateRepo").get()}\"")
    }

    // El certificado y su contraseña viven fuera de Git. Sin ellos se compila con la clave de depuración normal.
    val signing = rootProject.file("keystore/keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    if (signing != null) signingConfigs {
        create("negovia") {
            storeFile = rootProject.file("keystore/" + signing.getProperty("file"))
            storePassword = signing.getProperty("password")
            keyAlias = signing.getProperty("alias")
            keyPassword = signing.getProperty("password")
        }
    }

    buildTypes {
        debug { if (signing != null) signingConfig = signingConfigs["negovia"] }
        release {
            if (signing != null) signingConfig = signingConfigs["negovia"]
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true; buildConfig = true }

    lint {
        // El español es el idioma base (values/) y el inglés vive en values-en/.
        error += listOf("MissingTranslation", "HardcodedText", "ExtraTranslation")
        // El detector ExperimentalDetector de androidx.annotation se cae con esta versión de lint; el compilador de Kotlin ya revisa los opt-in.
        disable += listOf("UnsafeOptInUsageError", "UnsafeOptInUsageWarning", "WrongRequiresOptIn")
        abortOnError = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.maxParallelForks = 4 }
    }

    // Las dos traducciones deben viajar siempre: el idioma se elige dentro de la app.
    bundle { language { enableSplit = false } }
}

room { schemaDirectory("$projectDir/schemas") }

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.navigation)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.exif)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.hilt.viewmodel)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.play.services.auth)
    implementation(libs.kotlinx.coroutines.play)
    implementation(libs.androidx.work)
    implementation(libs.zxing.core)
    implementation(libs.kotlinx.coroutines)
    implementation(libs.kotlinx.serialization)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
}
