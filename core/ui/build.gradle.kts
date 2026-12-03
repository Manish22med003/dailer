plugins { id("gitdailer.android.feature") }
android { namespace = "com.gitdailer.core.ui" }
dependencies {
    api(project(":telecom:service"))
    implementation(project(":data:sim"))
    implementation(project(":data:local"))
    implementation(project(":data:preferences"))
    implementation(libs.androidx.activity.compose)
}
