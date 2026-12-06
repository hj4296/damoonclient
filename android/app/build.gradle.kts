import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 모든 마인크래프트 버전의 LWJGL 을 이 버전 하나로 바꿔 실행 (안드로이드용 네이티브와 짝을 맞춰야 함)
val lwjglVersion = "3.3.3"
val lwjglModules = listOf("lwjgl", "lwjgl-glfw", "lwjgl-opengl", "lwjgl-openal", "lwjgl-stb", "lwjgl-tinyfd", "lwjgl-jemalloc", "lwjgl-freetype")
// 빌드할 CPU 종류 (자동 빌드에서 -Pdamoon.abis=arm64-v8a,x86_64 처럼 지정)
val targetAbis = (findProperty("damoon.abis") as String? ?: "arm64-v8a").split(",").map { it.trim() }.filter { it.isNotEmpty() }
val appVersionName = "0.1.0"

android {
    namespace = "net.damoon.launcher"
    compileSdk = 36
    ndkVersion = "27.3.13750724"

    defaultConfig {
        applicationId = "net.damoon.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = (findProperty("damoon.versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = appVersionName
        ndk { abiFilters += targetAbis }
        buildConfigField("String", "LWJGL_VERSION", "\"$lwjglVersion\"")
    }

    signingConfigs {
        // 저장소에 포함된 고정 서명 키: 자동 빌드마다 서명이 달라 업데이트가 막히는 것을 방지
        create("damoon") {
            storeFile = rootProject.file("damoon-debug.keystore")
            storePassword = "android"
            keyAlias = "damoon"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("damoon")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("damoon")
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // LWJGL·렌더러가 .so 파일을 경로로 직접 불러오므로 압축 해제된 상태로 설치되어야 함
        jniLibs { useLegacyPackaging = true }
    }

    androidResources {
        noCompress += listOf("xz", "jar")
    }
}

kotlin {
    jvmToolchain(17)
}

val lwjglBundle: Configuration by configurations.creating { isTransitive = false }

dependencies {
    lwjglModules.forEach { lwjglBundle("org.lwjgl:$it:$lwjglVersion") }

    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.tukaani:xz:1.10")
}

// LWJGL 자바 부분(jar)을 앱 안에 넣음 → 실행 시 마인크래프트의 LWJGL 대신 사용
abstract class BundleLwjglTask : DefaultTask() {
    @get:InputFiles
    abstract val jars: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val dir = outputDir.get().asFile.resolve("components/lwjgl")
        dir.deleteRecursively()
        dir.mkdirs()
        jars.files.forEach { it.copyTo(dir.resolve(it.name), overwrite = true) }
    }
}

val bundleLwjgl = tasks.register<BundleLwjglTask>("bundleLwjgl") {
    jars.from(lwjglBundle)
    outputDir.set(layout.buildDirectory.dir("generated/damoonAssets"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleLwjgl, BundleLwjglTask::outputDir)
    }
}
