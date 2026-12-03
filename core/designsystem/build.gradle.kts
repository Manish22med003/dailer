plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.compose")
}
android { namespace = "com.gitdailer.core.designsystem" }
dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    api(libs.androidx.compose.material.icons.extended)
    api(libs.androidx.compose.animation)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.coil.compose)
    implementation(libs.androidx.core.ktx)
}
