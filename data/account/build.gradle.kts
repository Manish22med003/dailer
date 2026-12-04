// "Continue with Google" (Credential Manager), asked only when a feature needs an account.
plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android {
    namespace = "com.gitdailer.data.account"
    buildFeatures { buildConfig = true }
    defaultConfig {
        // Public OAuth web client ID of the shared GIANT ROCK project (not a secret).
        buildConfigField("String", "SERVER_CLIENT_ID", "\"1044745183886-2i3u73h22amimff2poesn7n3pu0lfm9g.apps.googleusercontent.com\"")
        // Ask for sign-in before AI and Drive features. Off until the app's package + SHA-1 are
        // registered in the project, because sign-in fails with DEVELOPER_ERROR before that.
        buildConfigField("boolean", "SIGN_IN_REQUIRED", (providers.gradleProperty("gitdailer.signin").orNull == "true").toString())
    }
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.coroutines.android)
}
