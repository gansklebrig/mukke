plugins {
    id("com.android.application")
}

android {
    namespace = "de.gansklebrig.mukke"
    compileSdk = 36

    defaultConfig {
        applicationId = "de.gansklebrig.mukke"
        minSdk = 29          // Android 10 und neuer
        targetSdk = 35
        // Hauptversion von Hand pflegen; die Build-Nummer hängt GitHub bei jedem Bau an.
        val basisVersion = "1.2"
        val run = (System.getenv("GITHUB_RUN_NUMBER") ?: "0").toInt()
        versionCode = 100 + run
        versionName = "$basisVersion.$run"
    }

    // Feste Signatur: jede Fassung lässt sich als Update über die vorige installieren. Nie ändern.
    // Das Repository ist öffentlich. Darum liegt hier nur die verschlüsselte Schlüsseldatei; das Passwort dazu steckt
    // im GitHub-Secret MUKKE_KEY. Fehlt es, wird nur zur Probe gebaut (Test-Signatur, kein Release).
    val pw = System.getenv("MUKKE_KEY")?.trim().orEmpty()
    signingConfigs {
        if (pw.isNotEmpty()) create("fest") {
            storeFile = rootProject.file("signing/mukke.p12")
            storeType = "PKCS12"
            storePassword = pw
            keyAlias = "mukke"
            keyPassword = pw
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (pw.isNotEmpty()) "fest" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
