plugins { id("gitdailer.android.feature") }
android { namespace = "com.gitdailer.feature.contacts" }
dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:phonenumber"))
    implementation(project(":core:smartdial"))
    implementation(project(":data:contacts"))
    implementation(project(":data:calllog"))
    implementation(project(":data:sim"))
    implementation(project(":data:local"))
    implementation(project(":data:blocking"))
    implementation(libs.androidx.activity.compose)
}
