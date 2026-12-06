plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.clickdot.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.clickdot.app"
        minSdk = 26
        targetSdk = 33
        versionCode = 3
        versionName = "2.1"
    }
    signingConfigs {
        create("release") {
            storeFile = file("release.jks")
            storePassword = System.getenv("KS_PASS")
            keyAlias = "clickdot"
            keyPassword = System.getenv("KS_PASS")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
