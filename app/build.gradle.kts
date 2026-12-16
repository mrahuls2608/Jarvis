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
        versionCode = 15
        versionName = "3.11"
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
                // Include every signature format: some phones (e.g. ColorOS) reject v2-only APKs.
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    // full:  everything, including notification access (music info + Google Maps turns).
    // basic: no notification access, so Play Protect's sideloading block doesn't stop it.
    //        A separate app (com.jarvis.drive.basic). Music is controlled with media keys.
    buildFeatures { buildConfig = true }
    flavorDimensions += "access"
    productFlavors {
        create("full") {
            dimension = "access"
            buildConfigField("boolean", "NOTIFICATION_ACCESS", "true")
        }
        create("basic") {
            dimension = "access"
            applicationIdSuffix = ".basic"
            versionNameSuffix = "-basic"
            buildConfigField("boolean", "NOTIFICATION_ACCESS", "false")
        }
    }
    sourceSets {
        getByName("basic") {
            java.srcDir("src/full/java")
            assets.srcDir("src/full/assets")
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("jarvis")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfigs.findByName("jarvis")?.let { signingConfig = it }
        }
    }

    // Store the voice engine's native libraries compressed, the classic way. Phones then
    // unpack them at install time instead of loading them straight from the APK, which
    // some phones (vivo included) refuse with "App not installed".
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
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
    // Offline speech recognition for the always-on command listener.
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    testImplementation("junit:junit:4.13.2")
}

// The offline voice model (~40 MB, Apache 2.0) is downloaded at build time, not stored in git.
val voskModel = "vosk-model-small-en-us-0.15"
val modelDir = file("src/full/assets/model-en-us")
val downloadVoskModel by tasks.registering {
    description = "Downloads the offline speech model into the app's assets."
    outputs.dir(modelDir)
    onlyIf { !File(modelDir, "uuid").exists() }
    doLast {
        val work = temporaryDir
        val zip = File(work, "model.zip")
        logger.lifecycle("Downloading $voskModel …")
        uri("https://alphacephei.com/vosk/models/$voskModel.zip").toURL().openStream().use { input ->
            zip.outputStream().use { input.copyTo(it) }
        }
        val unzipped = File(work, "unzipped")
        unzipped.deleteRecursively()
        project.copy { from(project.zipTree(zip)); into(unzipped) }
        modelDir.deleteRecursively()
        File(unzipped, voskModel).copyRecursively(modelDir)
        // Vosk's StorageService re-unpacks the model on the phone when this id changes.
        File(modelDir, "uuid").writeText(voskModel)
        zip.delete()
    }
}
tasks.named("preBuild") { dependsOn(downloadVoskModel) }
