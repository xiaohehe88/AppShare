import java.util.Properties

plugins {
    id("com.android.application")
}

// 签名配置从仓库根目录的 keystore.properties 读取（该文件与 .jks 均不入库）
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.doubao.appshare"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.doubao.appshare"
        minSdk = 24
        targetSdk = 34
        versionCode = 16
        versionName = "1.15.0"
    }

    signingConfigs {
        create("release") {
            storeFile = file(keystoreProps.getProperty("storeFile") ?: "../keystore/appshare.jks")
            storePassword = keystoreProps.getProperty("storePassword") ?: ""
            keyAlias = keystoreProps.getProperty("keyAlias") ?: "appshare"
            keyPassword = keystoreProps.getProperty("keyPassword") ?: ""
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
}
