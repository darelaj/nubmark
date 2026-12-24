import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.hilt)
}

room {
    schemaDirectory("$projectDir/schemas")
}

val localCloudUrl = providers.gradleProperty("nubmarkLocalCloudUrl").map { value ->
    val uri = URI(value)
    require(uri.scheme == "http" && uri.host == "127.0.0.1" && uri.port in 1..65535 &&
        uri.rawPath == "/" && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
    ) { "nubmarkLocalCloudUrl must be a loopback URL with a port and trailing slash." }
    value
}.orElse("")

android {
    namespace = "id.my.chromazone.nubmark"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "id.my.chromazone.nubmark"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "CLOUD_URL", "\"\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The upload key stays outside the repository. Without these variables, release builds are unsigned.
    providers.environmentVariable("NUBMARK_KEYSTORE_FILE").orNull?.let { keystore ->
        signingConfigs.create("upload") {
            storeFile = file(keystore)
            storePassword = providers.environmentVariable("NUBMARK_KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("NUBMARK_KEY_ALIAS").get()
            keyPassword = storePassword
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "CLOUD_URL", "\"${localCloudUrl.get()}\"")
        }
        release {
            signingConfig = signingConfigs.findByName("upload")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.serialization)
    implementation(libs.coil.compose)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
    // MigrationTestHelper's schema serializers run in the debug app's classloader.
    debugRuntimeOnly(libs.kotlinx.serialization.core)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.work.runtime)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
