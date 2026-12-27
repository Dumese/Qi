plugins {
    alias(libs.plugins.qi.android.feature)
}

android {
    namespace = "com.dumese.qi.feature.tabs"
}

dependencies {
    implementation(projects.core.browser)
    implementation(projects.core.common)
    implementation(projects.core.data)
    implementation(libs.androidx.activity.compose)
}
