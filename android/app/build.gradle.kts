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
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            // 调试包用另一个包名（com.nidus.app.debug）—— 和正式包并存,
            // 各自的签名、数据互不影响。
            applicationIdSuffix = ".debug"
            // 版本号带上 -debug,和正式包区分开
            versionNameSuffix = "-debug"
        }
        release {
            // 签名不在这里配:正式包由 Android Studio 的
            // 「Generate Signed App Bundle or APK」向导在构建时提供 keystore,
            // 口令不落盘。这里不写 signingConfig,普通 release 构建产出未签名包。
            optimization {
                // 暂时关掉:开启时 R8 会把 kotlin.** 一起改名,
                // 启动就崩(IllegalAccessError: kotlin.collections.g ...)。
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