plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
    alias(libs.plugins.room)
}
android { namespace = "com.gitdailer.data.local" }
room { schemaDirectory("$projectDir/schemas") }
dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.androidx.room.testing)
}
