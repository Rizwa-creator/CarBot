import java.util.Properties

plugins {
    id("com.android.application")
    id("com.google.gms.google-services")
}

// Secrets live in local.properties (never committed). See README.md.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val mapsApiKey: String = localProps.getProperty("MAPS_API_KEY", "").trim()
val googleWebClientId: String = localProps.getProperty("GOOGLE_WEB_CLIENT_ID", "147703445190-bjb0hdrd9937g0i9llt26it2qlvb2gq1.apps.googleusercontent.com").trim()
val geminiApiKey: String = localProps.getProperty("GEMINI_API_KEY", "").trim()
val geminiModel: String = localProps.getProperty("GEMINI_MODEL", "gemini-3.5-flash").trim()

android {
    namespace = "com.carbot.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.carbot.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey                    // Maps SDK (AndroidManifest)
        buildConfigField("String", "MAPS_API_KEY", "\"$mapsApiKey\"")        // Routes API (RouteClient)
        resValue("string", "google_web_client_id", googleWebClientId)        // Google Sign-In
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")       // AI assistant (Gemini)
        buildConfigField("String", "GEMINI_MODEL", "\"$geminiModel\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // signingConfig = signingConfigs.getByName("release")  // add your release keystore here
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.fragment:fragment:1.8.5")

    // Google Sign-In through Credential Manager
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    // Map + device location
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    // Hazard reports (Firestore)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-firestore")
}
