import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Local secrets: android/local.properties (git-ignored) or environment variables (CI).
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(name: String): String = (localProps.getProperty(name) ?: System.getenv(name) ?: "").trim()

android {
    namespace = "com.tvguide.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tvguide.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 9
        versionName = "1.0.8"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "TMDB_API_KEY", "\"${secret("TMDB_API_KEY")}\"")

        // AdMob: Google's official test IDs by default; ads stay off unless real IDs are set.
        manifestPlaceholders["admobAppId"] = "ca-app-pub-3940256099942544~3347511713"
        buildConfigField("boolean", "ADS_ENABLED", "false")
        buildConfigField("String", "ADMOB_BANNER_ID", "\"ca-app-pub-3940256099942544/6300978111\"")
        buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"ca-app-pub-3940256099942544/1033173712\"")
    }

    // Real AdMob IDs (ADMOB_APP_ID, ADMOB_BANNER_ID, ADMOB_INTERSTITIAL_ID) turn ads on in release only.
    val admobAppId = secret("ADMOB_APP_ID")
    val admobBannerId = secret("ADMOB_BANNER_ID")
    val admobInterstitialId = secret("ADMOB_INTERSTITIAL_ID")
    val hasAdmob = admobAppId.isNotEmpty() && admobBannerId.isNotEmpty() && admobInterstitialId.isNotEmpty()

    // Release signing. Provide RELEASE_STORE_FILE, RELEASE_STORE_PASSWORD,
    // RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD in local.properties or env.
    // Without them the release build falls back to the debug key (local testing only).
    val releaseStoreFile = secret("RELEASE_STORE_FILE")
    val hasReleaseKey = releaseStoreFile.isNotEmpty() && rootProject.file(releaseStoreFile).exists()
    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = secret("RELEASE_STORE_PASSWORD")
                keyAlias = secret("RELEASE_KEY_ALIAS")
                keyPassword = secret("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (hasAdmob) {
                manifestPlaceholders["admobAppId"] = admobAppId
                buildConfigField("boolean", "ADS_ENABLED", "true")
                buildConfigField("String", "ADMOB_BANNER_ID", "\"$admobBannerId\"")
                buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"$admobInterstitialId\"")
            }
            isMinifyEnabled = true
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else {
                logger.warn("WARNING: release keystore not configured; signing release with DEBUG key.")
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    testOptions {
        // Robolectric needs the bundled database and channel list.
        unitTests.isIncludeAndroidResources = true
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
        buildConfig = true
    }
}

dependencies {
    // Jetpack Compose & Material 3
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Image Caching (Coil) - loads directly from TMDB CDN with disk/memory cache
    implementation(libs.coil.compose)

    // Networking & Serialization
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp.logging.interceptor)

    // Background schedule refresh
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Google AdMob Ads
    implementation("com.google.android.gms:play-services-ads:23.3.0")

    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

