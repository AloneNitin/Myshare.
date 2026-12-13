plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.myshare.premium"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.myshare.premium"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "0.2"
        buildConfigField("String", "YOUTUBE_API_KEY", "\"${System.getenv("YOUTUBE_API_KEY") ?: ""}\"")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("MYSHARE_KEYSTORE_PATH")
            storeFile = keystorePath?.let { file(it) }
            storePassword = System.getenv("MYSHARE_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("MYSHARE_KEY_ALIAS")
            keyPassword = System.getenv("MYSHARE_KEY_PASSWORD")
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.compose.material:material-icons-core")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.activity:activity-compose:1.9.2")
    // Required by AndroidX Activity Result APIs used from ComponentActivity.
    implementation("androidx.fragment:fragment:1.7.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
}
