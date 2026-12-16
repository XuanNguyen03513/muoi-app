plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Số bản tăng theo lần dựng trên GitHub để điện thoại nhận là bản mới.
val soLanDung = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "vn.muoi.troly"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.muoi.troly"
        minSdk = 26
        targetSdk = 35
        versionCode = soLanDung
        versionName = "1.0.$soLanDung"
        // Chỉ giữ mã cho điện thoại thật (ARM). Bỏ phần cho máy giả lập: file cài nhẹ đi gần một nửa.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        create("chinh") {
            // Khóa ký nằm trong mục bí mật của kho GitHub, không nằm trong mã.
            val tep = System.getenv("KHOA_KY_TEP")
            if (tep != null) {
                storeFile = file(tep)
                storeType = "pkcs12"
                storePassword = System.getenv("KHOA_KY_MAT_KHAU")
                keyAlias = "muoi"
                keyPassword = System.getenv("KHOA_KY_MAT_KHAU")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (System.getenv("KHOA_KY_TEP") != null) {
                signingConfig = signingConfigs.getByName("chinh")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    val compose = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(compose)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Bản đồ: MapLibre (mã mở, giấy phép BSD), nền bản đồ OpenFreeMap (dữ liệu OSM, miễn phí).
    implementation("org.maplibre.gl:android-sdk:11.8.0")

    // Chỉ dùng khi thử tự động trên máy chủ, không nằm trong app.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
