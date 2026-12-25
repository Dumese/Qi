plugins {
    alias(libs.plugins.qi.android.library)
    alias(libs.plugins.qi.hilt)
    alias(libs.plugins.qi.room)
}

android {
    namespace = "com.dumese.qi.core.database"
}

dependencies {
    implementation(projects.core.model)
    implementation(libs.kotlinx.coroutines.android)
    androidTestImplementation(libs.androidx.room.testing)
}
