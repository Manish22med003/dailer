plugins { id("gitdailer.android.feature") }
android { namespace = "com.gitdailer.feature.assistant" }
dependencies {
    implementation(project(":core:ui"))
    implementation(project(":data:sim"))
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.activity.compose)
}
