plugins {
    id("gitdailer.jvm.library")
    alias(libs.plugins.kotlin.serialization)
}
// Pure Kotlin logic for Conversation Memory: no Android, fully unit-tested.
dependencies {
    api(libs.kotlinx.serialization.json)
}
