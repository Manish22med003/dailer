plugins {
    id("gitdailer.android.application")
    id("gitdailer.android.compose")
    id("gitdailer.android.hilt")
    // Firebase Auth config (app/google-services.json, release package only; it holds no secrets).
    alias(libs.plugins.google.services)
}

// google-services.json has no client for the ".debug" or ".rec" package (cloud debug keys change), so those
// builds skip it: Firebase is then simply not initialised and sign-in stays Google-only.
tasks.configureEach {
    if (name.startsWith("process") && name.endsWith("GoogleServices") &&
        (name.contains("Debug") || providers.gradleProperty("gitdailer.callrec").orNull == "true")) enabled = false
}

android {
    namespace = "com.gitdailer.phone"
    defaultConfig {
        applicationId = "com.gitdailer.phone"
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()
    }

    // Release signing comes only from the environment; nothing secret is committed.
    // Without these variables the release build is signed with the debug key and must not be published.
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // -Pgitdailer.unsigned=true: an unsigned bundle for signing on the owner's PC (Play upload key).
            signingConfig = if (providers.gradleProperty("gitdailer.unsigned").orNull == "true") null
                else signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }
    buildFeatures { buildConfig = true }
    // Drive backup builds (-Pgitdailer.drive=true) merge an extra manifest that grants INTERNET.
    if (providers.gradleProperty("gitdailer.drive").orNull == "true") {
        sourceSets.getByName("debug").manifest.srcFile("src/drive/AndroidManifest.xml")
        sourceSets.getByName("release").manifest.srcFile("src/drive/AndroidManifest.xml")
    }
    // Personal call recording (-Pgitdailer.callrec=true) declares its Accessibility service. Never for Play.
    if (providers.gradleProperty("gitdailer.callrec").orNull == "true") {
        check(providers.gradleProperty("gitdailer.drive").orNull != "true") { "callrec and drive builds can't be combined yet" }
        sourceSets.getByName("debug").manifest.srcFile("src/callrec/AndroidManifest.xml")
        sourceSets.getByName("release").manifest.srcFile("src/callrec/AndroidManifest.xml")
        // A separate app ("Git Dailer rec", com.gitdailer.phone.rec) so it never clashes with the Play app.
        defaultConfig.applicationIdSuffix = ".rec"
        sourceSets.getByName("debug").res.srcDir("src/callrec/res")
        sourceSets.getByName("release").res.srcDir("src/callrec/res")
    }
    // Sideload APKs per CPU type: the on-device AI runtime (LiteRT) ships ~20 MB of native code per ABI.
    // App bundles ignore this and let the store deliver the right slice automatically.
    splits {
        abi {
            // AGP can't build a bundle with ABI splits on, so they apply to APK builds only.
            isEnable = gradle.startParameter.taskNames.none { it.contains("bundle", ignoreCase = true) }
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
    packaging {
        // Compressed native libs: much smaller download for a sideloaded APK.
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/*.kotlin_module", "DebugProbesKt.bin")
        // ONNX Runtime (Git Dailer AI) on ARM phones only: x86 builds are for emulators and keep the files under 100 MB.
        jniLibs.excludes += setOf("lib/x86/libonnxruntime*.so", "lib/x86_64/libonnxruntime*.so")
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
        checkDependencies = true
        htmlReport = true
        xmlReport = true
        warningsAsErrors = false
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "ObsoleteLintCustomCheck")
    }
}

dependencies {
    implementation(libs.play.app.update)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
    implementation(project(":data:preferences"))
    implementation(project(":data:local"))
    implementation(project(":data:sim"))
    implementation(project(":data:calllog"))
    implementation(project(":data:contacts"))
    implementation(project(":core:ai"))
    implementation(project(":telecom:core"))
    implementation(project(":telecom:service"))
    implementation(project(":feature:calls"))
    implementation(project(":feature:contacts"))
    implementation(project(":feature:incall"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:memory"))
    implementation(project(":feature:assistant"))
    implementation(project(":data:memory"))
    implementation(project(":data:account"))
    // Google Drive backup is opt-in at build time: it's the only part that needs INTERNET.
    if (providers.gradleProperty("gitdailer.drive").orNull == "true") implementation(project(":data:drive"))
    testImplementation(libs.androidx.room.runtime)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.compose.material.icons.extended)
}

// Run the cross-module resource collision check before every app build.
tasks.named("preBuild") { dependsOn(rootProject.tasks.named("checkResourceCollisions")) }
