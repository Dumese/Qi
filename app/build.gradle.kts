import java.util.Properties

plugins {
    alias(libs.plugins.qi.android.application)
    alias(libs.plugins.qi.android.compose)
    alias(libs.plugins.qi.hilt)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

fun releaseSecret(propertyName: String, environmentName: String): String? =
    keystoreProperties.getProperty(propertyName)?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(environmentName).orNull?.takeIf { it.isNotBlank() }

val releaseStorePath = releaseSecret("storeFile", "QI_RELEASE_STORE_FILE")
val releaseStoreFile = releaseStorePath?.let { rawPath ->
    rootProject.file(rawPath).takeIf { it.exists() } ?: file(rawPath)
}
val releaseStorePassword = releaseSecret("storePassword", "QI_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = releaseSecret("keyAlias", "QI_RELEASE_KEY_ALIAS")
val releaseKeyPassword = releaseSecret("keyPassword", "QI_RELEASE_KEY_PASSWORD")
val hasReleaseSigning = releaseStoreFile?.exists() == true &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

val appVersionCode = providers.gradleProperty("versionCode").orNull
    ?.toIntOrNull()
    ?.takeIf { it > 0 }
    ?: providers.environmentVariable("VERSION_CODE").orNull?.toIntOrNull()?.takeIf { it > 0 }
    ?: 1
val appVersionName = providers.gradleProperty("versionName").orNull?.takeIf { it.isNotBlank() }
    ?: providers.environmentVariable("VERSION_NAME").orNull?.takeIf { it.isNotBlank() }
    ?: "0.1.0"

android {
    namespace = "com.dumese.qi"

    defaultConfig {
        applicationId = "com.dumese.qi"
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = requireNotNull(releaseStoreFile)
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            optimization {
                enable = true
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    androidResources {
        generateLocaleConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.model)
    implementation(projects.core.designsystem)
    implementation(projects.core.ui)
    implementation(projects.core.data)
    implementation(projects.core.network)
    implementation(projects.core.browser)
    implementation(projects.core.download)
    implementation(projects.core.proxy)
    implementation(projects.core.location)
    implementation(projects.core.adblock)
    implementation(projects.core.sniffer)

    implementation(projects.feature.browser)
    implementation(projects.feature.tabs)
    implementation(projects.feature.bookmarks)
    implementation(projects.feature.history)
    implementation(projects.feature.downloads)
    implementation(projects.feature.sniffer)
    implementation(projects.feature.proxy)
    implementation(projects.feature.location)
    implementation(projects.feature.settings)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
