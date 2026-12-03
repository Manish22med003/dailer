plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.data.contacts" }
dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:phonenumber"))
    implementation(libs.androidx.core.ktx)
}
