plugins {
    id("gitdailer.android.application")
    id("gitdailer.android.compose")
}

// Wear OS companion. Same applicationId and signing key as the phone app: the Wearable Data Layer
// only connects apps with the same package and signature.
android {
    namespace = "com.gitdailer.wear"
    defaultConfig {
        applicationId = "com.gitdailer.phone"
        minSdk = 30
        // Play needs a different versionCode from the phone bundle in the same release; the watch feature
        // keeps phones from ever getting this one.
        versionCode = 100_000 + providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()
    }
    val storeFile = providers.environmentVariable("GITDAILER_KEYSTORE").orNull
    signingConfigs {
        if (storeFile != null) create("release") {
            this.storeFile = file(storeFile)
            storePassword = providers.environmentVariable("GITDAILER_KEYSTORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("GITDAILER_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("GITDAILER_KEY_PASSWORD").orNull
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // -Pgitdailer.unsigned=true: an unsigned bundle for signing on the owner's PC (Play upload key).
            signingConfig = if (providers.gradleProperty("gitdailer.unsigned").orNull == "true") null
                else signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug { applicationIdSuffix = ".debug" }
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.wear.compose.material)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.coroutines.android)
}
