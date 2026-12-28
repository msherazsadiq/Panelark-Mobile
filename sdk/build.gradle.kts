import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.mavenPublish)
}

group = "com.panelark"
version = "0.1.0"

kotlin {
    explicitApi()
    iosArm64()
    iosSimulatorArm64()

    androidLibrary {
        namespace = "com.panelark"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
        withHostTest {}
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.compose.runtime)
            api(libs.compose.ui)
            api(libs.kotlinx.serialization.json)
            implementation(libs.compose.foundation)
            implementation(libs.kotlinx.coroutines.core)
        }
        androidMain.dependencies { implementation(libs.androidx.activity.compose) }
        commonTest.dependencies { implementation(libs.kotlin.test) }
        getByName("androidHostTest").dependencies { implementation(libs.junit) }
    }
}

mavenPublishing {
    publishToMavenCentral()
    // Only a release is signed. Anyone can still run publishToMavenLocal without a key.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
    coordinates("com.panelark", "panelark-compose", version.toString())
    pom {
        name = "Panelark for Compose"
        description = "Shows app screens designed in Panelark, with native Compose components on Android and iPhone."
        inceptionYear = "2026"
        url = "https://github.com/msherazsadiq/Panelark-Mobile"
        licenses { license { name = "Apache License 2.0"; url = "https://www.apache.org/licenses/LICENSE-2.0.txt"; distribution = "repo" } }
        developers { developer { id = "msherazsadiq"; name = "Muhammad Sheraz Sadiq"; url = "https://github.com/msherazsadiq" } }
        scm {
            url = "https://github.com/msherazsadiq/Panelark-Mobile"
            connection = "scm:git:https://github.com/msherazsadiq/Panelark-Mobile.git"
            developerConnection = "scm:git:ssh://git@github.com/msherazsadiq/Panelark-Mobile.git"
        }
    }
}
