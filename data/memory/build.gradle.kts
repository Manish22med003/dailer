plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
    alias(libs.plugins.room)
}
android {
    namespace = "com.gitdailer.data.memory"
    sourceSets { getByName("test") { assets.directories.add("$projectDir/schemas") } }
}
room { schemaDirectory("$projectDir/schemas") }
dependencies {
    api(project(":domain:memory"))
    implementation(project(":core:common"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.kotlinx.coroutines.android)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.androidx.room.testing)
}
