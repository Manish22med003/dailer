plugins { id("gitdailer.android.feature") }
android { namespace = "com.gitdailer.feature.assistant" }
dependencies {
    implementation(project(":core:ui"))
    implementation(project(":data:sim"))
    implementation(project(":data:contacts"))
    implementation(project(":data:local"))
    implementation(project(":data:preferences"))
    implementation(libs.androidx.work.runtime)
    implementation(libs.android.billing)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.activity.compose)
}
