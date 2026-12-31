import com.android.build.gradle.tasks.MergeSourceSetFolders
import org.gradle.api.tasks.Copy

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.driver.ax1"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.driver.ax1"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        ndk {
            abiFilters.add("arm64-v8a")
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
    }

    packaging {
        // Bundled arm64 binaries must remain uncompressed and extract on install so ProcessBuilder can exec them.
        jniLibs {
            useLegacyPackaging = true
        }
    }

    sourceSets {
        getByName("main") {
            assets.srcDirs(
                "src/main/assets",
                rootProject.layout.projectDirectory.dir("../payload").asFile,
            )
        }
    }

    val releaseStoreFilePath = System.getenv("RELEASE_STORE_FILE")
    val releaseStorePassword = System.getenv("RELEASE_STORE_PASSWORD")
    val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS")
    val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: releaseStorePassword
    val hasReleaseSigning =
        !releaseStoreFilePath.isNullOrBlank() &&
            !releaseStorePassword.isNullOrBlank() &&
            !releaseKeyAlias.isNullOrBlank() &&
            file(releaseStoreFilePath).exists()

    signingConfigs {
        // Debug keystore with v1+v2+v3 signatures as fallback when no release keystore secret is set.
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

val nativeBinariesSrc =
    rootProject.layout.projectDirectory.dir("../bin/Android/aarch64").asFile
val jniLibsRoot =
    layout.buildDirectory.dir("generated/jniLibs")
val nativeBinariesDst =
    layout.buildDirectory.dir("generated/jniLibs/arm64-v8a")

val nativeBinaryRenames =
    mapOf(
        "extract.erofs" to "libextract_erofs.so",
        "mkfs.erofs" to "libmkfs_erofs.so",
        "mke2fs" to "libmke2fs.so",
        "e2fsdroid" to "libe2fsdroid.so",
        "img2simg" to "libimg2simg.so",
        "e2fsck" to "libe2fsck.so",
        "resize2fs" to "libresize2fs.so",
        "tune2fs" to "libtune2fs.so",
    )

val prepareNativeBinaries =
    tasks.register<Copy>("prepareNativeBinaries") {
        from(nativeBinariesSrc) {
            for ((src, dst) in nativeBinaryRenames) {
                include(src)
                rename(src, dst)
            }
        }
        into(nativeBinariesDst)
    }

val r54PayloadSrc =
    rootProject.layout.projectDirectory.dir("../payload_r54").asFile
val generatedAssetsRoot =
    layout.buildDirectory.dir("generated/assets")
val r54PayloadDst =
    layout.buildDirectory.dir("generated/assets/r54")

val prepareR54PayloadAssets =
    tasks.register<Copy>("prepareR54PayloadAssets") {
        from(r54PayloadSrc)
        into(r54PayloadDst)
    }

android.sourceSets.getByName("main").assets.srcDirs(
    generatedAssetsRoot,
)

android.sourceSets.getByName("main").jniLibs.srcDirs(
    jniLibsRoot,
)

tasks.withType<MergeSourceSetFolders>().configureEach {
    dependsOn(prepareNativeBinaries)
    dependsOn(prepareR54PayloadAssets)
}

// Explicit dependency for lint and asset tasks so Gradle 8.9 does not fail on generated/assets.
tasks.matching { task ->
    task.name != "prepareR54PayloadAssets" && (
        task.name.contains("Lint", ignoreCase = true) ||
            task.name.endsWith("Assets")
        )
}.configureEach {
    dependsOn(prepareR54PayloadAssets)
}
