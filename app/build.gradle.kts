import java.util.Properties

plugins { alias(libs.plugins.android.application) }

// HyperMusicCover-Enhanced's key, from the git-ignored keystore.properties or CI's environment.
val keystoreProperties = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun signingValue(key: String, env: String): String? =
    keystoreProperties.getProperty(key) ?: System.getenv(env)

val releaseStorePath = signingValue("storeFile", "SIGNING_STORE_FILE")

android {
    namespace = "com.os4.rear"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.yzc26623.HyperRear"
        minSdk = 35
        targetSdk = 37
        // The rear screens are all on arm64 phones; DexKit's other ABIs would only add size.
        ndk { abiFilters += "arm64-v8a" }
        // 发布流水线把发布用的版本号传进来：装上的包和被发布的 tag 必须一致，
        // 否则扩展页会一直把同一个 release 当成"有更新"。
        // 没传时按上游这一版的基线走（v0.5.0-beta = code 9）。
        versionCode = System.getenv("MC_VERSION_CODE")?.toIntOrNull() ?: 9
        versionName = System.getenv("MC_VERSION_NAME") ?: "0.5.0-beta"
    }
    signingConfigs {
        if (releaseStorePath != null) {
            create("release") {
                storeFile = rootProject.file(releaseStorePath)
                storePassword = signingValue("storePassword", "SIGNING_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SIGNING_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SIGNING_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            // Same identity as HyperMusicCover-Enhanced, which feeds and configures it. A clone
            // with no key falls back to debug, which only matches a debug-signed HMC-E.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
    // Finds the rear launcher's obfuscated classes on a build HyperRear has no names for yet.
    implementation("org.luckypray:dexkit:2.3.1")
}
