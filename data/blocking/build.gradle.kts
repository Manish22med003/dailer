plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.data.blocking" }
dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
}
