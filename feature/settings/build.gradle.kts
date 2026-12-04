plugins { id("gitdailer.android.feature") }
android { namespace = "com.gitdailer.feature.settings" }
dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:phonenumber"))
    implementation(project(":data:preferences"))
    implementation(project(":data:local"))
    implementation(project(":data:blocking"))
    implementation(project(":data:contacts"))
    implementation(project(":data:sim"))
    implementation(project(":telecom:service"))
    implementation(project(":telecom:core"))
    implementation(project(":core:ai"))
    implementation(project(":data:account"))
    implementation(project(":domain:protection"))
    implementation(libs.androidx.activity.compose)
}
