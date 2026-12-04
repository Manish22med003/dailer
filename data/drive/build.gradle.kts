// Google Drive backup. Only built into the app with -Pgitdailer.drive=true (see docs/DRIVE_BACKUP.md):
// it is the one module that needs the INTERNET permission.
plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.data.drive" }
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.play.services.auth)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
