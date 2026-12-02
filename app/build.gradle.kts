import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.androidx.baselineprofile)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val envFile = rootProject.file(".env")
val envMap: Map<String, String> = if (envFile.exists()) {
    envFile.readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
        .associate { line ->
            line.substringBefore("=").trim() to line.substringAfter("=", "").trim().removeSurrounding("\"")
        }
} else {
    emptyMap()
}

fun gradleProperty(name: String): String =
    (project.findProperty(name) as? String)?.trim().orEmpty()

fun envValue(name: String): String = envMap[name].orEmpty().trim()

fun escaped(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

fun envSecret(name: String): String = escaped(envValue(name))

// Debug 构建方便本地联调：优先 Gradle 属性，其次根目录 .env。
// 公开 Release 不读取 .env；只有显式 -PenableMap=true 时才使用传入的高德 Key。
fun debugAmapKey(property: String, envName: String): String =
    gradleProperty(property).ifBlank { envValue(envName) }

val debugAmapWebKey = debugAmapKey("amapWebKey", "AMAP_WEB_KEY")
val debugAmapAndroidSdkKey = debugAmapKey("amapAndroidSdkKey", "AMAP_ANDROID_SDK_KEY")
val debugMapEnabled = debugAmapWebKey.isNotBlank() && debugAmapAndroidSdkKey.isNotBlank()

val releaseMapRequested = gradleProperty("enableMap").toBoolean()
val releaseAmapWebKey = if (releaseMapRequested) gradleProperty("amapWebKey") else ""
val releaseAmapAndroidSdkKey = if (releaseMapRequested) gradleProperty("amapAndroidSdkKey") else ""
val releaseMapEnabled = releaseAmapWebKey.isNotBlank() && releaseAmapAndroidSdkKey.isNotBlank()
if (releaseMapRequested && !releaseMapEnabled) {
    throw GradleException(
        "启用地图需要同时提供 -PamapWebKey 与 -PamapAndroidSdkKey；公开 Release 默认不注入任何 Key。",
    )
}

val keystoreFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystoreFile.exists()) {
        keystoreFile.inputStream().use(::load)
    }
}
val hasReleaseSigning = keystoreFile.exists() &&
    keystoreProperties.getProperty("storeFile").orEmpty().isNotBlank()
val useDebugReleaseSigning = project.hasProperty("useDebugReleaseSigning")

android {
    namespace = "com.paperchat"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.paperchat"
        minSdk = 35
        targetSdk = 36
        versionCode = 34
        versionName = "0.4.0-30"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["markdownBenchmarkExported"] = "false"
        manifestPlaceholders["amapApiKey"] = ""
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            ndk {
                abiFilters += listOf("arm64-v8a", "x86_64")
            }
            manifestPlaceholders["amapApiKey"] = debugAmapAndroidSdkKey
            buildConfigField("boolean", "AMAP_ENABLED", debugMapEnabled.toString())
            buildConfigField("String", "AMAP_WEB_KEY", "\"${escaped(debugAmapWebKey)}\"")
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"${envSecret("DEEPSEEK_API_KEY")}\"")
            buildConfigField("String", "BOCHA_API_KEY", "\"${envSecret("BOCHA_API_KEY")}\"")
            buildConfigField("String", "SILICONFLOW_API_KEY", "\"${envSecret("SILICONFLOW_API_KEY")}\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            ndk {
                abiFilters.add("arm64-v8a")
            }
            manifestPlaceholders["amapApiKey"] = releaseAmapAndroidSdkKey
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            when {
                useDebugReleaseSigning -> signingConfig = signingConfigs.getByName("debug")
                hasReleaseSigning -> signingConfig = signingConfigs.getByName("release")
            }
            buildConfigField("boolean", "AMAP_ENABLED", releaseMapEnabled.toString())
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"\"")
            buildConfigField("String", "BOCHA_API_KEY", "\"\"")
            buildConfigField("String", "SILICONFLOW_API_KEY", "\"\"")
            buildConfigField("String", "AMAP_WEB_KEY", "\"${escaped(releaseAmapWebKey)}\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

androidComponents {
    onVariants { variant ->
        val versionName = android.defaultConfig.versionName ?: "0.1.0"
        variant.outputs.forEach { output ->
            output.outputFileName.set("PaperChat-$versionName-${variant.name}.apk")
        }
        if (variant.name == "benchmarkRelease") {
            variant.manifestPlaceholders.put("markdownBenchmarkExported", "true")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("compose_stability.conf"),
    )
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

baselineProfile {
    saveInSrc = true
    automaticGenerationDuringBuild = false
}

dependencies {
    baselineProfile(project(":baselineprofile"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.commonmark)
    implementation(libs.commonmark.ext.autolink)
    implementation(libs.commonmark.ext.gfm.tables)
    implementation(libs.commonmark.ext.gfm.strikethrough)
    implementation(libs.commonmark.ext.task.list.items)
    implementation(libs.pdfbox.android)
    implementation(libs.ratex.android)
    implementation(files("libs/merman-android-v0.10.0.aar"))
    implementation(libs.androidsvg)
    implementation(libs.haze)
    implementation(libs.androidx.profileinstaller)

    implementation(libs.amap.map3d)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
    testImplementation(libs.mockwebserver3)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.core.ktx)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.truth)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
