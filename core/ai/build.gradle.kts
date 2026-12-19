plugins {
    id("gitdailer.android.library")
    id("gitdailer.android.hilt")
}
android { namespace = "com.gitdailer.core.ai" }
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    // Gemini Nano through Android AICore (model is managed by the OS; nothing is bundled).
    implementation(libs.mlkit.genai.prompt)
    // Runtime for a small user-imported model (.litertlm, e.g. Gemma 3 270M) on phones without Nano.
    implementation(libs.litertlm.android)
    // Git Dailer's own call-history model (ONNX, downloaded after the user says yes).
    implementation(libs.onnxruntime.android)
}
