import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
}

// ---------------------------------------------------------------------------
// Pinned llama.cpp revision (single source of truth: /llama.cpp.pin)
// ---------------------------------------------------------------------------
val llamaPin = Properties().apply {
    rootProject.file("llama.cpp.pin").readLines()
        .filter { it.startsWith("LLAMA_CPP_") && it.contains('=') }
        .forEach { line -> setProperty(line.substringBefore('='), line.substringAfter('=')) }
}
val llamaTag: String = llamaPin.getProperty("LLAMA_CPP_TAG") ?: error("LLAMA_CPP_TAG missing")
val llamaCommit: String = llamaPin.getProperty("LLAMA_CPP_COMMIT") ?: error("LLAMA_CPP_COMMIT missing")

// ABIs: arm64-v8a by default. Pass -Ppocketllm.abis=arm64-v8a,x86_64 for an emulator build.
val targetAbis: List<String> = (findProperty("pocketllm.abis") as String? ?: "arm64-v8a")
    .split(',').map { it.trim() }.filter { it.isNotEmpty() }

// ---------------------------------------------------------------------------
// Release signing: only from environment variables or ~/.gradle/gradle.properties.
// Nothing secret is stored in the repository.
// ---------------------------------------------------------------------------
fun secret(name: String): String? =
    (System.getenv(name) ?: findProperty(name) as String?)?.takeIf { it.isNotBlank() }

val releaseKeystore = secret("POCKETLLM_KEYSTORE_FILE")
val hasReleaseSigning = releaseKeystore != null &&
    file(releaseKeystore).exists() &&
    secret("POCKETLLM_KEYSTORE_PASSWORD") != null &&
    secret("POCKETLLM_KEY_ALIAS") != null &&
    secret("POCKETLLM_KEY_PASSWORD") != null

android {
    namespace = "com.pocketllm.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    // NDK r27c (LTS). Supports 16 KB page-size alignment flags.
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.pocketllm.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "LLAMA_CPP_TAG", "\"$llamaTag\"")
        buildConfigField("String", "LLAMA_CPP_COMMIT", "\"$llamaCommit\"")

        ndk {
            abiFilters += targetAbis
        }

        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-fexceptions", "-frtti")
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                )
            }
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystore!!)
                storePassword = secret("POCKETLLM_KEYSTORE_PASSWORD")
                keyAlias = secret("POCKETLLM_KEY_ALIAS")
                keyPassword = secret("POCKETLLM_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            externalNativeBuild {
                cmake {
                    // Inference in an unoptimised llama.cpp is 10-50x slower, which would make
                    // the debug APK useless on a phone. Native code is always built optimised.
                    arguments += "-DCMAKE_BUILD_TYPE=Release"
                    cFlags += listOf("-O3", "-DNDEBUG")
                    cppFlags += listOf("-O3", "-DNDEBUG")
                }
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            externalNativeBuild {
                cmake {
                    arguments += "-DCMAKE_BUILD_TYPE=Release"
                }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // Store .so files uncompressed and page aligned so they can be mapped directly.
            useLegacyPackaging = false
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
        xmlReport = true
        htmlReport = true
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
