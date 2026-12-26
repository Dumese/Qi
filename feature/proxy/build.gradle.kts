plugins {
    alias(libs.plugins.qi.android.feature)
}

android {
    namespace = "com.dumese.qi.feature.proxy"
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.proxy)
    implementation(projects.core.data)
    implementation(projects.core.network)
}
