import java.util.Properties

plugins {
    alias(libs.plugins.qi.android.feature)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val tiandituKey: String = System.getenv("TIANDITU_KEY")
    ?: localProps.getProperty("TIANDITU_KEY")
    ?: ""

android {
    namespace = "com.dumese.qi.feature.location"

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        buildConfigField("String", "TIANDITU_KEY", "\"${tiandituKey.replace("\"", "")}\"")
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.location)
    implementation(projects.core.data)
    implementation(projects.core.network)
    implementation(libs.maplibre.android.sdk)
}
