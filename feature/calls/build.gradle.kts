plugins { id("gitdailer.android.feature") }
android { namespace = "com.gitdailer.feature.calls" }
dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:smartdial"))
    implementation(project(":core:phonenumber"))
    implementation(project(":data:contacts"))
    implementation(project(":data:calllog"))
    implementation(project(":data:sim"))
    implementation(project(":data:local"))
    implementation(project(":data:blocking"))
    implementation(project(":data:preferences"))
    implementation(project(":core:ai"))
    implementation(libs.androidx.activity.compose)
}
