plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
}

android {
    namespace = "com.dumese.qi.core.browser"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.adblock)
    implementation(projects.core.sniffer)
    implementation(projects.core.location)
    api(libs.androidx.webkit)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
