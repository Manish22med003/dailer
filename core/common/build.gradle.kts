plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.core.common" }
dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.android)
}
dependencies { implementation(libs.androidx.core.ktx) }
