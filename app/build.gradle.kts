plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 临时适配：这台 vivo（MT6993 / Mali）在 Skia Vulkan 后端绘制"带模糊阴影的圆角按钮"时，
// 驱动会在编译着色器阶段把整个进程带崩（tombstone 顶帧是 ShadowCircularRRectOp::onExecute）。
// 构建前把 Compose 的 .shadow(...) 调用去掉：只影响按钮外观（少一层投影），不影响功能。
// 确认能稳定进游戏后，可以把阴影改回"预渲染图片"的方式加回去。
val diagnosticsSourceDir = file("src/main/java/com/leixiaoli/gamehall")
val stripComposeShadows = tasks.register("stripComposeShadows") {
    doLast {
        val shadowCall = Regex("""\n[ \t]*\.shadow\((?:[^()]|\([^()]*\))*\)""")
        var changed = 0
        diagnosticsSourceDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { source ->
                val original = source.readText()
                val cleaned = shadowCall.replace(original, "")
                if (cleaned != original) {
                    source.writeText(cleaned)
                    changed += 1
                }
            }
        logger.lifecycle("stripComposeShadows: cleaned " + changed + " kotlin files")
    }
}

tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(stripComposeShadows) }

android {
    namespace = "com.leixiaoli.gamehall"
    compileSdk = 37
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.leixiaoli.gamehall"
        minSdk = 23
        targetSdk = 37
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += listOf("-DANDROID_STL=c++_static", "-DANDROID_PLATFORM=android-23")
            }
        }
        versionCode = 5
        versionName = "0.5.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
    externalNativeBuild {
        cmake {
            path = file("../core/cmake/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
