plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
}

android {
    namespace = "com.dumese.qi.core.common"
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
