plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
}

android {
    namespace = "com.dumese.qi.core.network"
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.model)
    implementation(projects.core.proxy)
    api(libs.okhttp)
    testImplementation(libs.junit)
}
