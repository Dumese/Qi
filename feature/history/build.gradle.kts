plugins {
    alias(libs.plugins.qi.android.feature)
}

android {
    namespace = "com.dumese.qi.feature.history"
}

dependencies {
    implementation(projects.core.data)
}
