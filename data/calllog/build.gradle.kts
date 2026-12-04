plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.data.calllog" }
dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:phonenumber"))
    implementation(project(":data:local"))
    implementation(libs.androidx.core.ktx)
}
