import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.android.application")
}

kotlin {
    androidTarget()
    jvm("desktop")
    jvmToolchain(17)

    sourceSets {
        getByName("androidMain").kotlin.srcDir("src/jvmShared/kotlin")
        getByName("desktopMain").kotlin.srcDir("src/jvmShared/kotlin")
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
            implementation("io.ktor:ktor-client-core:3.3.1")
            implementation("io.ktor:ktor-client-cio:3.3.1")
            implementation("io.ktor:ktor-client-okhttp:3.3.1")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.10.1")
        }
        getByName("desktopMain").dependencies {
            implementation(compose.desktop.currentOs)
        }
    }
}

android {
    namespace = "ir.aasoft.patternforge"
    compileSdk = 35

    defaultConfig {
        applicationId = "ir.aasoft.patternforge"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "0.9.1"
        manifestPlaceholders["appLabel"] = "پترن‌فورج"
    }

    signingConfigs {
        create("release") {
            val path = System.getenv("PF_KEYSTORE_PATH")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("PF_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PF_KEY_ALIAS")
                keyPassword = System.getenv("PF_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("release")
        }
        create("preview") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            // Keep 0.9 preview identity for compatible signed upgrades.
            // Keep users' earlier preview data untouched rather than demanding an uninstall.
            applicationIdSuffix = ".preview09"
            manifestPlaceholders["appLabel"] = "پترن‌فورج ۰.۹.۱ آزمایشی"
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

compose.desktop {
    application {
        mainClass = "ir.aasoft.patternforge.MainKt"
        nativeDistributions {
            // Linux uses createDistributable + makepkg, not jpackage DEB/RPM.
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "PatternForge"
            packageVersion = "0.9.1"
            description = "پلتفرم آزمایش و تحلیل استراتژی‌های معاملاتی"
            vendor = "AASoft"
            modules("java.sql")
            linux {
                iconFile.set(rootProject.file("packaging/linux/patternforge.png"))
            }
            windows {
                iconFile.set(rootProject.file("packaging/windows/patternforge.ico"))
            }
        }
    }
}
