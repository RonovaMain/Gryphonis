/*
 * Copyright (c) 2026 Ronova
 * build.gradle.kts is part of Gryphonis.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ---- Подпись релиза -------------------------------------------------------
// Данные берутся из переменных окружения (GitHub Actions) или из keystore.properties (локально).
// Если ключа нет, release подписывается debug-ключом, чтобы сборка никогда не падала.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun signingValue(env: String, prop: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(prop)?.takeIf { it.isNotBlank() }

val ksPath: String? = signingValue("GRYPHONIS_KEYSTORE_PATH", "storeFile")
val ksPass: String? = signingValue("GRYPHONIS_KEYSTORE_PASSWORD", "storePassword")
val ksAlias: String = signingValue("GRYPHONIS_KEY_ALIAS", "keyAlias") ?: "gryphonis"
val ksKeyPass: String? = signingValue("GRYPHONIS_KEY_PASSWORD", "keyPassword") ?: ksPass
val hasReleaseKey: Boolean = ksPath != null && ksPass != null && file(ksPath).exists()

android {
    namespace = "dev.ronova.gryphonis"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.ronova.gryphonis"
        minSdk = 26
        targetSdk = 35
        versionCode = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 3
        versionName = (findProperty("versionName") as String?) ?: "1.33.0"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(ksPath!!)
                storePassword = ksPass
                keyAlias = ksAlias
                keyPassword = ksKeyPass
            }
        }
    }

    buildTypes {
        release {
            // -PdisableMinify=true отключает R8 (запасной вариант, если вдруг понадобится)
            val minify = (findProperty("disableMinify") as String?) != "true"
            isMinifyEnabled = minify
            isShrinkResources = minify
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        aidl = true
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs = freeCompilerArgs + listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
            "-opt-in=androidx.media3.common.util.UnstableApi",
        )
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*",
                "/META-INF/versions/**",
                "/META-INF/INDEX.LIST",
                // подписи jar-файлов библиотек (BouncyCastle у SMB) в APK не нужны
                "/META-INF/*.SF",
                "/META-INF/*.DSA",
                "/META-INF/*.RSA",
                "/META-INF/*.EC",
            )
        }
    }
}

dependencies {
    // Android/data и obb через Shizuku (MIT)
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // Сейф: вход по отпечатку (системное окно BiometricPrompt нужно FragmentActivity)
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("commons-net:commons-net:3.11.1")
    // SFTP (SSH) и WebDAV (HTTP)
    implementation("com.github.mwiede:jsch:0.2.20")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // SMB 2/3 (общие папки Windows, Samba, NAS)
    implementation("com.hierynomus:smbj:0.13.0")
    // ZIP с паролем (AES-256): создание и распаковка
    implementation("net.lingala.zip4j:zip4j:2.11.5")
    // Сейф: scrypt, HKDF, XChaCha20-Poly1305 и AES-GCM с 128-битным nonce (формат gocryptfs)
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")

    // Чтение 7z и tar (tar.gz / tar.bz2 / tar.xz) без распаковки. ZIP читается штатным java.util.zip.
    implementation("org.apache.commons:commons-compress:1.24.0")
    implementation("org.tukaani:xz:1.9")

    // Видео и фоновая музыка (уведомление-плеер)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
}
