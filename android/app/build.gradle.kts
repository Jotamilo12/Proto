plugins { id("com.android.application") }
android {
    namespace = "com.jotam.protocolo100"
    compileSdk = 35
    testBuildType = "release"
    defaultConfig {
        // Identificador conservado solo para que Android actualice el APK instalado.
        // No implica conexion, enlaces ni dependencia del dominio anterior.
        applicationId = "com.yourwebcrafter.protocolo100"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "3.2.1"
        testInstrumentationRunner = "com.jotam.protocolo100.OfflineRegressionInstrumentation"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = File(System.getProperty("user.home"), ".android/debug.keystore")
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.getByName("debug"); isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
