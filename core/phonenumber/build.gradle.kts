plugins { id("gitdailer.jvm.library") }
dependencies {
    api(libs.libphonenumber)
    implementation(libs.libphonenumber.geocoder)
}
