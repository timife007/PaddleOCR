import java.net.URL

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.timife.paddleocr"
    compileSdk {
        version = release(36)
    }
    ndkVersion = "21.4.7075529"

    defaultConfig {
        applicationId = "com.timife.paddleocr"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++11 -frtti -fexceptions -Wno-format"
                arguments += listOf(
                    "-DANDROID_PLATFORM=android-24",
                    "-DANDROID_STL=c++_shared",
                    "-DANDROID_ARM_NEON=TRUE"
                )
            }
        }

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
}

// ─────────────────────────────────────────────────────────────────────
// OpenCV vendoring — fetched at build time so we don't commit ~180 MB.
// First build per checkout downloads the SDK; subsequent builds skip.
// ─────────────────────────────────────────────────────────────────────
val opencvVersion = "4.2.0"
val opencvUrl =
    "https://github.com/opencv/opencv/releases/download/$opencvVersion/opencv-$opencvVersion-android-sdk.zip"
val opencvDir = rootProject.file("third_party/OpenCV")
val opencvCacheDir = rootProject.file("third_party/.cache")
val opencvZip = opencvCacheDir.resolve("opencv-$opencvVersion-android-sdk.zip")

val downloadOpenCV by tasks.registering {
    description = "Downloads and extracts the OpenCV Android SDK if missing."
    val markerFile = opencvDir.resolve("sdk/native/jni/OpenCVConfig.cmake")
    onlyIf { !markerFile.exists() }

    doLast {
        opencvCacheDir.mkdirs()
        if (!opencvZip.exists()) {
            logger.lifecycle("Downloading OpenCV $opencvVersion (~180 MB) from GitHub releases…")
            URL(opencvUrl).openStream().use { input ->
                opencvZip.outputStream().use { output -> input.copyTo(output) }
            }
        }
        logger.lifecycle("Extracting OpenCV to ${opencvDir.absolutePath} …")
        opencvDir.mkdirs()
        copy {
            from(zipTree(opencvZip)) {
                // The zip has a top-level "OpenCV-android-sdk/" folder; strip it.
                eachFile {
                    relativePath = RelativePath(
                        true, *relativePath.segments.drop(1).toTypedArray()
                    )
                }
                includeEmptyDirs = false
            }
            into(opencvDir)
        }
        logger.lifecycle("OpenCV ready.")
    }
}

tasks.named("preBuild") { dependsOn(downloadOpenCV) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}