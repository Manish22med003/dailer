plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.core.recording" }
dependencies {
    api(project(":data:memory"))
    api(project(":domain:memory"))
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":data:calllog"))
    implementation(project(":data:contacts"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    // Offline speech recognition (Kaldi). Native code only; models are downloaded on request.
    implementation(libs.vosk.android) { exclude(group = "net.java.dev.jna") }
    implementation(libs.jna) { artifact { type = "aar" } }
}
