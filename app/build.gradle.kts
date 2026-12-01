plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.evaluacion1"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.evaluacion1"
        minSdk = 25
        targetSdk = 37
        val ticketsUrl = providers.gradleProperty("ticketsUrl").orElse("http://127.0.0.1:8080/").get()
        buildConfigField("String", "TICKETS_URL", "\"" + ticketsUrl + "\"")
        val commentsUrl = providers.gradleProperty("commentsUrl").orElse("http://127.0.0.1:8081/").get()
        buildConfigField("String", "COMMENTS_URL", "\"" + commentsUrl + "\"")
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        val storeFilePath = providers.gradleProperty("PANALSUITE_STORE_FILE").orNull
        val storePasswordValue = providers.gradleProperty("PANALSUITE_STORE_PASSWORD").orNull
        val keyAliasValue = providers.gradleProperty("PANALSUITE_KEY_ALIAS").orNull
        val keyPasswordValue = providers.gradleProperty("PANALSUITE_KEY_PASSWORD").orNull
        if (listOf(storeFilePath, storePasswordValue, keyAliasValue, keyPasswordValue).all { !it.isNullOrBlank() }) {
            create("release") {
                storeFile = file(requireNotNull(storeFilePath))
                storePassword = requireNotNull(storePasswordValue)
                keyAlias = requireNotNull(keyAliasValue)
                keyPassword = requireNotNull(keyPasswordValue)
            }
        }
    }

    buildTypes {
        debug { enableUnitTestCoverage = true }
        release {
            signingConfig = signingConfigs.findByName("release")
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

gradle.taskGraph.whenReady {
    val requestsRelease = allTasks.any {
        it.path == ":app:assembleRelease" || it.path == ":app:bundleRelease"
    }
    val signingProperties = listOf(
        "PANALSUITE_STORE_FILE",
        "PANALSUITE_STORE_PASSWORD",
        "PANALSUITE_KEY_ALIAS",
        "PANALSUITE_KEY_PASSWORD"
    )
    if (requestsRelease && signingProperties.any { providers.gradleProperty(it).orNull.isNullOrBlank() }) {
        throw GradleException("Release signing is not configured. Set PANALSUITE_STORE_FILE, PANALSUITE_STORE_PASSWORD, PANALSUITE_KEY_ALIAS and PANALSUITE_KEY_PASSWORD in your local Gradle properties.")
    }
}

dependencies {
    implementation("androidx.work:work-runtime:2.10.1")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.composeMaterialIconsCore)
    implementation(libs.composeMaterialIconsExtended)
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
}
