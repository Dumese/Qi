plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.android.compose)
}

android {
    namespace = "com.dumese.qi.core.designsystem"
}

dependencies {
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material.icons.extended)
    api(libs.androidx.compose.runtime)
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.core.ktx)
}
