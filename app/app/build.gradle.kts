plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.audioeq"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.audioeq"
        minSdk = 24
        targetSdk = 35
        versionCode = 41
        versionName = "4.1"
    }

    signingConfigs {
        // 沿用发行版用过的 debug.keystore（CN=AudioEQ），保证能覆盖安装、不用卸载。
        // 这是公开的调试证书，仅供自用/覆盖升级；正式发布请换成自己的签名。
        create("legacy") {
            storeFile = rootProject.file("../keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("legacy")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("legacy")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes.add("META-INF/*.kotlin_module")
        resources.excludes.add("META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

kotlin {
    // AGP 9 内置 Kotlin 支持，无需 kotlin-android 插件
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-squircle:0.9.5-rc06")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol:0.9.5-rc06")
}
