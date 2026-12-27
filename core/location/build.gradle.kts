plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.dumese.qi.core.location"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
