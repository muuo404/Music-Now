import java.util.Properties
import java.net.URI
import javax.net.ssl.HttpsURLConnection

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.composeCompiler)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.readText(Charsets.UTF_8).removePrefix("\uFEFF").reader().use { load(it) }
    }
}

val applicationPropsFile = rootProject.file("application.properties")
val applicationProps = Properties().apply {
    if (applicationPropsFile.exists()) {
        applicationPropsFile.readText(Charsets.UTF_8).removePrefix("\uFEFF").reader().use { load(it) }
    }
}
val configuredCrashUrl = (System.getenv("CRASH_REPORT_URL")?.takeIf { it.isNotBlank() }
    ?: applicationProps.getProperty("crash.report.url")).orEmpty().trim()
val crashReportUri = runCatching { URI(configuredCrashUrl) }.getOrNull()?.takeIf { uri ->
    uri.scheme.equals("https", ignoreCase = true) &&
        !uri.host.isNullOrBlank() &&
        !uri.host.endsWith(".example", ignoreCase = true) &&
        uri.rawPath == "/v1/crash-reports" &&
        uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
        (uri.port == -1 || uri.port == 443)
}
val crashReportUrl = crashReportUri?.toASCIIString().orEmpty()

val verifyCrashReportEndpoint = tasks.register("verifyCrashReportEndpoint") {
    group = "verification"
    description = "Require a valid crash endpoint and a healthy /readyz response before signing"
    inputs.property("crashReportUrl", crashReportUrl)
    doLast {
        val endpointUrl = inputs.properties["crashReportUrl"] as String
        val endpoint = endpointUrl.takeIf { it.isNotEmpty() }?.let(::URI) ?: error(
            "Set crash.report.url in application.properties (or CRASH_REPORT_URL) to a valid HTTPS /v1/crash-reports endpoint before signing."
        )
        val readyUri = URI("https", null, endpoint.host, endpoint.port, "/readyz", null, null)
        val connection = readyUri.toURL().openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 3000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            check(connection.responseCode == 200) {
                "Crash endpoint readiness check failed: ${connection.responseCode} from $readyUri"
            }
        } finally {
            connection.disconnect()
        }
    }
}

android {
    namespace = "com.cloudmint.musicnow"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cloudmint.musicnow"
        minSdk = 24
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        val escapedCrashUrl = crashReportUrl.replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "CRASH_REPORT_URL", "\"$escapedCrashUrl\"")
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePropsFile.exists() && !providers.gradleProperty("ciUnsignedRelease").isPresent) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

if (keystorePropsFile.exists() && !providers.gradleProperty("ciUnsignedRelease").isPresent) {
    tasks.matching { it.name == "preReleaseBuild" }.configureEach {
        dependsOn(verifyCrashReportEndpoint)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)
    implementation(libs.media3.session)

    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.androidx.workmanager.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
