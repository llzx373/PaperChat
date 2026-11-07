import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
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

fun envSecret(name: String): String =
    (envMap[name] ?: "").replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.paperchat"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.paperchat"
        minSdk = 35
        targetSdk = 36
        versionCode = 8
        versionName = "0.4.0-4"
    }

    buildTypes {
        debug {
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"${envSecret("DEEPSEEK_API_KEY")}\"")
            buildConfigField("String", "BOCHA_API_KEY", "\"${envSecret("BOCHA_API_KEY")}\"")
            buildConfigField("String", "SILICONFLOW_API_KEY", "\"${envSecret("SILICONFLOW_API_KEY")}\"")
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            buildConfigField("String", "DEEPSEEK_API_KEY", "\"\"")
            buildConfigField("String", "BOCHA_API_KEY", "\"\"")
            buildConfigField("String", "SILICONFLOW_API_KEY", "\"\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

androidComponents {
    onVariants { variant ->
        val versionName = android.defaultConfig.versionName ?: "0.1.0"
        variant.outputs.forEach { output ->
            output.outputFileName.set("PaperChat-$versionName-${variant.name}.apk")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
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
    implementation(libs.commonmark.ext.gfm.tables)
    implementation(libs.pdfbox.android)

    testImplementation(libs.junit)
}
