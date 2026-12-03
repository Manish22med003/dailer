plugins {
    id("gitdailer.android.application")
    id("gitdailer.android.compose")
    id("gitdailer.android.hilt")
}
android {
    namespace = "com.gitdailer.phone"
    defaultConfig {
        applicationId = "com.gitdailer.phone"
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()
    }
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.activity.compose)
}
