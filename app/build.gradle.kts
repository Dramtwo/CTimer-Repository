import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// 签名配置从 keystore.properties 读取（该文件与 jks 都在 .gitignore 里，不会进源码仓库）
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

// 云端成绩仓库 Token 从 local.properties 读取（local.properties 在 .gitignore 里，不会进仓库）
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val githubToken: String = localProps.getProperty("github.token") ?: ""

/**
 * 是否把 Token 编进 APK。
 *
 * 默认 **不编**：从 2.13.0 起 App 会引导用户在小程序……准确说是在「用户中心 → 云端访问令牌」里
 * 自己填一次，令牌只存本机 DataStore。这样公开挂在 GitHub Release 上的安装包反编译后拿不到任何凭证
 * ——之前 `BuildConfig.GITHUB_TOKEN` 是编译进包的，谁下了包谁就有仓库写权限。
 *
 * 想打「自用包」时加参数：`./gradlew assembleRelease -PwithToken=true`
 */
val injectToken: Boolean = (rootProject.findProperty("withToken")?.toString()
    ?: localProps.getProperty("inject.token")
    ?: "false").toBoolean()

val tokenForBuild: String = if (injectToken) githubToken else ""

android {
    namespace = "com.ctimer2"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ctimer2"
        minSdk = 26
        // 卓易通 / 旧版鸿蒙容器的兼容取舍：compileSdk 保持 36，targetSdk 降到 34。
        // 这样在 Android 15/16 内核的容器里不会强制 edge-to-edge、16KB page 等新行为，
        // 老容器（Android 12/13）也不会因为 targetSdk 过高被判为不兼容。
        targetSdk = 34
        versionCode = 37
        versionName = "2.13.2"

        // 默认不注入 Token：公开分发的包不含任何凭证，云端功能由用户在 App 内填一次。
        // 自用构建用 `-PwithToken=true` 才把 local.properties 里的 github.token 编进去。
        // 无论如何都做 Java 字符串字面量转义，避免 token 里的反斜杠 / 引号把生成的 BuildConfig.java 弄坏
        val escapedToken = tokenForBuild
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        buildConfigField("String", "GITHUB_TOKEN", "\"$escapedToken\"")
    }

    // 只有 keystore 真存在时才挂 release 签名：fresh clone 没有 keystore.properties 也能跑 assembleDebug
    val releaseKeystoreFile = rootProject.file(keystoreProps.getProperty("storeFile", "keystore/ctimer2-release.jks"))
    val hasReleaseKeystore = keystorePropsFile.exists() && releaseKeystoreFile.exists()

    signingConfigs {
        create("release") {
            storeFile = releaseKeystoreFile
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
            // 三套方案全开：v1 让只校验 JAR 签名的第三方安装器（含部分卓易通/厂商安装器）不报「无效安装包」，
            // v2/v3 供 Android 7+ 校验；v4 关闭，避免缺少 .idsig 时被个别安装器当成错误。
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = false
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseKeystore) signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            // debug 走系统默认 debug 签名，不依赖 release keystore
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Room 导出 schema（app/schemas），便于做迁移测试与版本对比
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")

    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // DataStore（记住当前列表）
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // 云端排行榜：Retrofit + OkHttp + Gson
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // 纯 JVM 单元测试（Stats / Scramble / ScorePayload / ScoreBackup 往返）
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
