plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
}

android {
    namespace = "com.dumese.qi.core.sniffer"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.network)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
