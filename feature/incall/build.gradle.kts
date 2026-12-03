plugins { id("gitdailer.android.feature") }
android { namespace = "com.gitdailer.feature.incall" }
dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:phonenumber"))
    implementation(project(":data:sim"))
    implementation(project(":data:local"))
    implementation(project(":data:preferences"))
    implementation(libs.androidx.activity.compose)
}
