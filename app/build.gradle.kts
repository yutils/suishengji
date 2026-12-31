import java.text.SimpleDateFormat
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val hasReleaseKey = keystorePropsFile.exists()
val keystoreProps = Properties().apply {
    if (hasReleaseKey) keystorePropsFile.inputStream().use { load(it) }
}

android {
    namespace = "io.github.yutils.suishengji"
    compileSdk = 37
    ndkVersion = "27.0.12077973"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        applicationId = "io.github.yutils.suishengji"
        minSdk = 26
        targetSdk = 35
        // 只需修改 versionCode；versionName 按「百位.十位.个位」规则自动生成：
        // versionCode=1 -> 0.0.1, 12 -> 0.1.2, 206 -> 2.0.6, 1234 -> 12.3.4
        val codeForVersion = 1
        versionCode = codeForVersion
        versionName = "${codeForVersion / 100}.${(codeForVersion / 10) % 10}.${codeForVersion % 10}"

        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=none")
                cppFlags += listOf("")
            }
        }
        ndk {
            abiFilters += setOf("arm64-v8a")
        }

        buildConfigField("String", "SHARE_DOWNLOAD_URL", "\"https://github.com/yutils/suishengji/releases\"")
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"https://github.com/yutils/suishengji/blob/main/docs/PRIVACY_POLICY.md\"")
        buildConfigField("String", "SUPPORT_EMAIL", "\"\"")
        buildConfigField("String", "MODEL_COMMIT", "\"c2e03f26442ab2e4b9e14c3919a85eede2f86d84\"")
        buildConfigField("String", "BEIAN_NUMBER", "\"\"")
        manifestPlaceholders["deepLinkScheme"] = "suishengji"
        buildConfigField("String", "GITHUB_RELEASES_API", "\"https://api.github.com/repos/yutils/suishengji/releases\"")
        buildConfigField("String", "GITHUB_REPO_URL", "\"https://github.com/yutils/suishengji\"")
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("store") {
            dimension = "distribution"
            buildConfigField("boolean", "ENABLE_ADS", "false")
            manifestPlaceholders["deepLinkScheme"] = "suishengji"
        }
        create("pure") {
            dimension = "distribution"
            buildConfigField("boolean", "ENABLE_ADS", "false")
            manifestPlaceholders["deepLinkScheme"] = "suishengji"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val localJks = file("doc/yujingtest.jks")
            when {
                hasReleaseKey -> {
                    signingConfig = signingConfigs.create("release-${project.name}").apply {
                        storeFile = file(keystoreProps.getProperty("storeFile"))
                        storePassword = keystoreProps.getProperty("storePassword")
                        keyAlias = keystoreProps.getProperty("keyAlias")
                        keyPassword = keystoreProps.getProperty("keyPassword")
                    }
                }
                localJks.exists() -> {
                    // 本地签名证书（.jks 已在 .gitignore 中排除，不会提交到 GitHub）
                    signingConfig = signingConfigs.create("release-${project.name}").apply {
                        storeFile = file("doc/yujingtest.jks")
                        storePassword = "123456"
                        keyAlias = "test"
                        keyPassword = "123456"
                    }
                }
                else -> {
                    // 其他开发者 clone 仓库没有本地 jks 时，回退 debug 签名保证 Release 可直接编译
                    signingConfig = signingConfigs.getByName("debug")
                }
            }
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

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    androidResources {
        noCompress += listOf("gz")
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.md",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.md",
                "META-INF/NOTICE.txt",
                "META-INF/ASL2.0"
            )
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// AGP 9 内置 Kotlin：扩展名为 kotlin，类型为 KotlinAndroidProjectExtension
extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension>("kotlin") {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// 仅重命名 APK（不改变输出位置）放在最外层，不要放android块里
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val sdf = SimpleDateFormat("yyyyMMddHHmm")
            val apkName = "SuiShengJi_v${output.versionName.get()}_${sdf.format(System.currentTimeMillis())}_${variant.buildType}.apk"
            (output as com.android.build.api.variant.impl.VariantOutputImpl).outputFileName = apkName
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")

    implementation("androidx.compose.ui:ui:1.13.1")
    implementation("androidx.compose.foundation:foundation:1.13.1")
    implementation("androidx.compose.runtime:runtime:1.13.1")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.ui:ui-tooling-preview:1.13.1")
    debugImplementation("androidx.compose.ui:ui-tooling:1.13.1")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.google.zxing:core:3.6.0")
    testImplementation("junit:junit:4.13.2")
}
