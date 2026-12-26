plugins {
    alias(libs.plugins.qi.android.feature)
}

android {
    namespace = "com.dumese.qi.feature.downloads"
}

dependencies {
    implementation(projects.core.download)
    implementation(projects.core.data)
    implementation(projects.core.proxy)
}
