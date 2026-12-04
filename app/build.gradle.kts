import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.aura.phone"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aura.phone"
        minSdk = 29
        targetSdk = 35
        versionCode = 34
        versionName = "1.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    base {
        archivesName.set("line-${defaultConfig.versionName}")
    }

    val releaseStore = providers.environmentVariable("AURA_RELEASE_KEYSTORE").orNull
    signingConfigs {
        if (releaseStore != null) {
            create("release") {
                storeFile = rootProject.file(releaseStore)
                storePassword = providers.environmentVariable("AURA_RELEASE_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("AURA_RELEASE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("AURA_RELEASE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi"
        )
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/LICENSE.md"
            excludes += "META-INF/LICENSE-notice.md"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.text.google.fonts)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.libphonenumber)
    implementation(libs.ezvcard)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.mockk)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.register("generateReleaseUpdateManifest") {
    group = "publishing"
    description = "Writes reproducible update-manifest.json beside the signed release APK."
    val appId = android.defaultConfig.applicationId ?: "com.aura.phone"
    val verCode = android.defaultConfig.versionCode ?: 1
    val verName = android.defaultConfig.versionName ?: "1.0.0"
    val minSdkVer = android.defaultConfig.minSdk ?: 29
    val apkDir = layout.buildDirectory.dir("outputs/apk/release")
    inputs.property("appId", appId)
    inputs.property("verCode", verCode)
    inputs.property("verName", verName)
    inputs.property("minSdkVer", minSdkVer)
    outputs.file(layout.buildDirectory.file("outputs/apk/release/update-manifest.json"))
    doLast {
        val dir = apkDir.get().asFile
        val builtApk = dir.listFiles()?.firstOrNull {
            it.isFile && it.name.endsWith("-release.apk", ignoreCase = true) && !it.name.contains("unsigned", ignoreCase = true)
        } ?: dir.listFiles()?.firstOrNull {
            it.isFile && it.name.endsWith(".apk") && !it.name.contains("unsigned", ignoreCase = true) && !it.name.startsWith("Line-v")
        }
        val publicApkName = "Line-v$verName.apk"
        val apkFile = if (builtApk != null && builtApk.exists()) {
            val named = File(dir, publicApkName)
            if (builtApk.absolutePath != named.absolutePath) {
                builtApk.copyTo(named, overwrite = true)
            }
            named
        } else {
            null
        }
        if (apkFile != null && apkFile.exists()) {
            val digest = MessageDigest.getInstance("SHA-256")
            apkFile.inputStream().use { input ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            }
            val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
            val manifestFile = File(dir, "update-manifest.json")
            manifestFile.writeText(
                """
                {
                  "schemaVersion": 1,
                  "packageName": "$appId",
                  "versionCode": $verCode,
                  "versionName": "$verName",
                  "minSdk": $minSdkVer,
                  "abi": "universal",
                  "assetName": "${apkFile.name}",
                  "sizeBytes": ${apkFile.length()},
                  "sha256": "$shaHex"
                }
                """.trimIndent() + "\n"
            )
        }
    }
}

tasks.configureEach {
    if (name == "assembleRelease") {
        finalizedBy("generateReleaseUpdateManifest")
    }
}
