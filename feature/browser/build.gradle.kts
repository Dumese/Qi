plugins {
    alias(libs.plugins.qi.android.feature)
}

android {
    namespace = "com.dumese.qi.feature.browser"
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.browser)
    implementation(projects.core.data)
    implementation(projects.core.download)
    implementation(projects.core.sniffer)
    implementation(projects.core.adblock)
    implementation(projects.core.proxy)
    implementation(projects.core.network)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.compose.ui.test.manifest)
}
