import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val localProperties = Properties()
val localPropertiesFile = rootProject.file("../local.properties")
check(localPropertiesFile.exists()) {
    "Missing ${localPropertiesFile.path} — set sdk.dir and viture.sdk.dir (see local.properties.example)"
}
localPropertiesFile.inputStream().use { localProperties.load(it) }

fun requireLocalProp(key: String): String =
    localProperties.getProperty(key)?.trim()?.replace('\\', '/')
        ?: error("Set $key in ${localPropertiesFile.path}")

val sdkDir = requireLocalProp("sdk.dir")
val vitureSdkDir = requireLocalProp("viture.sdk.dir")
val vitureGlassesSo = file("$vitureSdkDir/android/arm64-v8a/libglasses.so")
val vitureInclude = file("$vitureSdkDir/include/viture_glasses_provider.h")

android {
    namespace = "com.spatialdex.launcher"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.spatialdex.launcher"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-m3-prep"
        ndk { abiFilters += listOf("arm64-v8a") }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }

    flavorDimensions += "imu"
    productFlavors {
        create("hardware") {
            dimension = "imu"
            check(vitureGlassesSo.isFile && vitureInclude.isFile) {
                "hardware flavor: VITURE SDK layout invalid.\n" +
                    "  expected: $vitureSdkDir/android/arm64-v8a/libglasses.so\n" +
                    "  expected: $vitureSdkDir/include/viture_glasses_provider.h\n" +
                    "  viture.sdk.dir is currently: $vitureSdkDir"
            }
            buildConfigField("boolean", "USE_MOCK_IMU", "false")
            externalNativeBuild {
                cmake {
                    arguments += listOf(
                        "-DUSE_MOCK_IMU=OFF",
                        "-DVITURE_SDK_DIR=$vitureSdkDir",
                    )
                }
            }
        }
        create("mockImu") {
            dimension = "imu"
            buildConfigField("boolean", "USE_MOCK_IMU", "true")
            // x86_64 for Windows emulators; hardware flavor stays arm64-v8a only.
            ndk {
                abiFilters.clear()
                abiFilters += listOf("arm64-v8a", "x86_64")
            }
            externalNativeBuild {
                cmake {
                    arguments += listOf("-DUSE_MOCK_IMU=ON")
                }
            }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

  compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        jniLibs {
            pickFirsts += listOf("**/libc++_shared.so")
            // Vendor libglasses.so may not be 16 KiB-page aligned; legacy extract avoids load crashes on newer Android.
            useLegacyPackaging = true
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDir(file("$vitureSdkDir/android"))
        }
        getByName("mockImu") {
            jniLibs.setSrcDirs(emptyList<File>())
        }
    }
}

// AGP reads sdk.dir from android/local.properties; mirror repo root for CLI builds.
val androidLocalProps = rootProject.file("local.properties")
if (!androidLocalProps.exists()) {
    androidLocalProps.writeText(
        """
        sdk.dir=${sdkDir.replace(":", "\\:")}
        """.trimIndent()
    )
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation(libs.filament.android)
    implementation(libs.filament.utils.android)
    implementation(libs.gltfio.android)
    implementation(libs.androidx.media3.exoplayer)
    implementation(project(":privilege"))
}