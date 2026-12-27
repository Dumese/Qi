plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.dumese.qi.core.proxy"
    buildFeatures {
        aidl = true
    }
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.snakeyaml)
    implementation(libs.libbox.android)
    testImplementation(libs.junit)
}
