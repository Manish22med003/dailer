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
    // Phase 1: callback reminders (ReminderScheduler), spam → phone block list, instant note notifications.
    implementation(project(":telecom:service"))
    implementation(project(":data:blocking"))
    implementation(project(":data:calllog"))
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
}
