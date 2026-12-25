plugins {
    alias(libs.plugins.qi.android.feature)
}

android {
    namespace = "com.dumese.qi.feature.bookmarks"
}

dependencies {
    implementation(projects.core.data)
}
