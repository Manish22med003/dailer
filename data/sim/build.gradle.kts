plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.data.sim" }
dependencies {
    api(project(":core:model"))
    api(project(":core:phonenumber"))
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
}
