plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    iosArm64()
    iosSimulatorArm64()

    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        if (konanTarget.family == org.jetbrains.kotlin.konan.target.Family.IOS) {
            val rustTarget = if (name == "iosArm64") "aarch64-apple-ios" else "aarch64-apple-ios-sim"
            val coreRoot = rootProject.layout.projectDirectory.dir("native/core")
            val buildCore = tasks.register<Exec>("buildSoundcloudCore${name.replaceFirstChar { it.uppercase() }}") {
                workingDir(coreRoot)
                commandLine("cargo", "+1.99.1", "build", "--locked", "--release", "--target", rustTarget)
                environment("IPHONEOS_DEPLOYMENT_TARGET", "15.0")
                inputs.dir(coreRoot.dir("src"))
                inputs.dir(coreRoot.dir("vendor"))
                inputs.files(coreRoot.file("Cargo.toml"), coreRoot.file("Cargo.lock"), coreRoot.file("rust-toolchain.toml"))
                outputs.file(coreRoot.file("target/$rustTarget/release/libscd_mobile_core.a"))
            }
            val interop = compilations.getByName("main").cinterops.create("soundcloudCore") {
                definitionFile.set(coreRoot.file("ios.def"))
                includeDirs(coreRoot.dir("include"))
                extraOpts("-libraryPath", coreRoot.dir("target/$rustTarget/release").asFile.absolutePath)
            }
            tasks.named(interop.interopProcessingTaskName).configure { dependsOn(buildCore) }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
            api("org.jetbrains.compose.runtime:runtime:1.8.2")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            api("org.jetbrains.kotlinx:kotlinx-io-core:0.7.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        androidUnitTest.dependencies {
            implementation("junit:junit:4.13.2")
        }
        androidMain.dependencies {
            api(project.dependencies.platform("androidx.compose:compose-bom:2026.06.01"))
            api("androidx.activity:activity-compose:1.10.1")
            api("androidx.core:core-ktx:1.16.0")
            api("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
            api("androidx.media3:media3-exoplayer:1.9.5")
            api("androidx.media3:media3-session:1.9.5")
            api("androidx.media3:media3-datasource:1.9.5")
            api("androidx.media3:media3-database:1.9.5")
            api("com.squareup.okhttp3:okhttp:4.12.0")
            api("io.coil-kt:coil-compose:2.7.0")
            api("androidx.palette:palette-ktx:1.0.0")
            api("com.google.guava:guava:33.8.0-android")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
        }
    }
}

android {
    namespace = "com.scd.android.core"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
