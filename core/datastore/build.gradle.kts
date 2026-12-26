plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.dumese.qi.core.datastore"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    api(libs.androidx.datastore)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
}
