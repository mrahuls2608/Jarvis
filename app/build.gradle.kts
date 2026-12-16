import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.jarvis.drive"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jarvis.drive"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // A permanent key (stored as a GitHub secret) lets new versions install over old ones.
    val keystore = System.getenv("JARVIS_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    val keystorePassword = System.getenv("JARVIS_KEYSTORE_PASSWORD")
    if (keystore != null && keystorePassword != null) {
        signingConfigs {
            create("jarvis") {
                storeFile = keystore
                storePassword = keystorePassword
                keyAlias = "jarvis"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("jarvis")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
