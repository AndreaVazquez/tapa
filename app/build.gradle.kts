import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// La firma de release sólo existe en la máquina de quien publica (keystore.properties no se sube)
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "app.tapa"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.andreavazquez.tapa"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "2.0.1"
    }

    buildFeatures {
        buildConfig = true
    }

    // full: GitHub y F-Droid, con modo estricto.
    // play: Google Play no permite usar Accesibilidad para impedir desinstalar o entrar en Ajustes.
    flavorDimensions += "store"
    productFlavors {
        create("full") {
            dimension = "store"
            buildConfigField("boolean", "STRICT_MODE", "true")
        }
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "STRICT_MODE", "false")
        }
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    // F-Droid y builds reproducibles: sin bloque de metadatos de dependencias firmado por Google
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
