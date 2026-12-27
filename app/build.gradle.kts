import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val releaseSigning = signingProperties()

android {
    namespace = "com.pixitv.tv"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pixitv.tv"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // 本机演示构建与工作区中的其他 TV 项目共用同一把开发签名。
        if (releaseSigning != null) {
            create("shared") {
                storeFile = file(releaseSigning.storeFile)
                storePassword = releaseSigning.storePassword
                keyAlias = releaseSigning.keyAlias
                keyPassword = releaseSigning.keyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            if (releaseSigning != null) signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigning != null) signingConfig = signingConfigs.getByName("shared")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                test.maxHeapSize = "1280m"
                val proxy = System.getenv("PIXITV_TEST_PROXY")
                if (!proxy.isNullOrBlank()) {
                    val parts = proxy.split(":")
                    test.systemProperty("http.proxyHost", parts[0])
                    test.systemProperty("http.proxyPort", parts.getOrElse(1) { "10808" })
                    test.systemProperty("https.proxyHost", parts[0])
                    test.systemProperty("https.proxyPort", parts.getOrElse(1) { "10808" })
                }
            }
        }
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*",
        )
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // core 1.13.1 requests annotation-experimental 1.4.0; 1.4.1 is API-compatible and available in the offline cache.
    implementation("androidx.annotation:annotation-experimental:1.4.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.google.zxing:core:3.5.4")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.robolectric:robolectric:4.18.1")
}

data class ReleaseSigning(
    val storeFile: String,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

fun signingProperties(): ReleaseSigning? {
    val properties = Properties()
    val source = rootProject.file("keystore.properties")
    if (!source.isFile) return null
    source.inputStream().use { properties.load(it) }
    val storeFile = properties.getProperty("storeFile") ?: return null
    val storePassword = properties.getProperty("storePassword") ?: return null
    val keyAlias = properties.getProperty("keyAlias") ?: return null
    val keyPassword = properties.getProperty("keyPassword") ?: return null
    val keystore = source.absoluteFile.parentFile.resolve(storeFile)
    require(keystore.isFile) { "Release keystore is missing" }
    return ReleaseSigning(
        storeFile = keystore.absolutePath,
        storePassword = storePassword,
        keyAlias = keyAlias,
        keyPassword = keyPassword,
    )
}
