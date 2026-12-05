plugins { id("gitdailer.android.feature") }
android { namespace = "com.gitdailer.feature.memory" }
dependencies {
    implementation(project(":core:ui"))
    api(project(":core:recording"))
    implementation(project(":data:memory"))
    implementation(project(":domain:memory"))
    implementation(project(":core:ai"))
    implementation(project(":telecom:service"))
    implementation(project(":data:local"))
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.activity.compose)
}
dependencies {
    testImplementation(libs.androidx.room.runtime)
}
