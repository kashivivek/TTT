import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Push notifications need app/google-services.json from the Firebase console (not committed).
// Without it the app builds and runs; notifications stay off.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

// Public client config comes from the repo's .env.local (same values the website uses), or from
// Gradle properties / environment variables of the same name. Nothing secret is compiled in:
// the anon key is public and protected by Row Level Security, like on the web.
val repoRoot = rootProject.projectDir.parentFile.parentFile
val dotEnv = Properties().apply {
    val f = File(repoRoot, ".env.local")
    if (f.exists()) f.readLines().forEach { line ->
        val i = line.indexOf('=')
        if (i > 0 && !line.trimStart().startsWith("#")) setProperty(line.substring(0, i).trim(), line.substring(i + 1).trim().trim('"'))
    }
}
fun cfg(name: String): String =
    (findProperty(name) as String?) ?: System.getenv(name) ?: dotEnv.getProperty(name) ?: ""

// Release signing reuses the Play upload key of the current app (android/keystore.properties, git-ignored),
// so the native app installs as an update over the existing Play app.
val keystoreFile = File(repoRoot, "android/keystore.properties")
val keystoreProps = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }

android {
    namespace = "online.tvtime.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "online.tvtime.app"
        minSdk = 24
        targetSdk = 36
        // The Capacitor app on Play is versionCode 4 (1.3). The native app takes over from 5.
        versionCode = 5
        versionName = "2.0"

        buildConfigField("String", "SUPABASE_URL", "\"${cfg("NEXT_PUBLIC_SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${cfg("NEXT_PUBLIC_SUPABASE_ANON_KEY")}\"")
        // Web OAuth client id of the Google provider in Supabase. Empty = Google sign-in falls back to the browser.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${cfg("GOOGLE_WEB_CLIENT_ID")}\"")
        buildConfigField("String", "SITE_URL", "\"https://tvtime.online\"")
    }

    signingConfigs {
        create("release") {
            if (keystoreFile.exists()) {
                storeFile = File(keystoreFile.parentFile, keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}


dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.tv.material)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.credentials)
    implementation(libs.credentials.play)
    implementation(libs.googleid)

    implementation(libs.coil.compose)
    implementation(libs.coil.network)

    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.realtime)
    implementation(libs.zxing.core)
    implementation(libs.tvprovider)
    implementation(libs.ktor.okhttp)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
}
