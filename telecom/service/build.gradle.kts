plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.telecom" }
dependencies {
    api(project(":telecom:core"))
    implementation(project(":core:common"))
    implementation(project(":core:phonenumber"))
    implementation(project(":data:sim"))
    implementation(project(":data:contacts"))
    implementation(project(":data:calllog"))
    implementation(project(":data:blocking"))
    implementation(project(":data:local"))
    implementation(project(":data:preferences"))
    implementation(project(":domain:protection"))
    implementation(libs.androidx.core.ktx)
}
