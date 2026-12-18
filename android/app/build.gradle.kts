plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

ksp {
    // Room 把每个数据库版本的 schema 导出到这里(schemas/)
    arg("room.schemaLocation", "$projectDir/schemas")
}

android {
    namespace = "com.nidus.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.nidus.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // 临时:借用调试签名,只为在本机装一次正式版看流畅度。
            // 发布前必须删掉这两行,换成自己的 keystore ——
            // 否则换签名时要卸载重装,数据会没。
            signingConfig = signingConfigs.getByName("debug")
            optimization {
                // 暂时关掉:开启时 R8 会把 kotlin.** 一起改名,
                // 启动就崩(IllegalAccessError: kotlin.collections.g ...)。
                // 正式发布前要重新打开并配好规则。
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        // 需要 BuildConfig.DEBUG 来区分调试包和正式包
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.sqlcipher)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}