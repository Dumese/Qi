plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.android.compose)
}

android {
    namespace = "com.dumese.qi.core.ui"
}

dependencies {
    api(projects.core.designsystem)
    api(projects.core.model)
}
