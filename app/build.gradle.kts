import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.plugin)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.proto)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
    alias(libs.plugins.crashlytics)
}

room {
    schemaDirectory(layout.projectDirectory.dir("schemas"))
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.stnd.get().toString()
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                create("kotlin") {
                    option("lite")
                }
                create("java") {
                    option("lite")
                }
            }
        }
    }
}

android {
    namespace = "agdesigns.elevatefitness"
    compileSdk = 37

    defaultConfig {
        applicationId = "agdesigns.elevatefitness"
        minSdk = 26
        // wait on targeting sdk 37 as it will break volume change from watch when workout not in foreground
        targetSdk = 36
        versionCode = 41
        versionName = "0.1.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables {
            useSupportLibrary = true
        }

        // Deep link schemes used between phone and watch. Debug builds use their own so that
        // debug and release installed side by side don't both match a link: the system would
        // then show an app chooser, which closes itself when the phone is locked.
        manifestPlaceholders["phoneScheme"] = "elevatefitness"
        manifestPlaceholders["wearScheme"] = "elevatefitnesswear"
        buildConfigField("String", "PHONE_SCHEME", "\"elevatefitness\"")
        buildConfigField("String", "WEAR_SCHEME", "\"elevatefitnesswear\"")

    }

    buildTypes {
        release {
            isDebuggable = false

            // Enables code-related app optimization.
            isMinifyEnabled = true
            // Enables resource shrinking.
            isShrinkResources = true

            // Bundle native debug symbols (from dependencies' .so files) for Play Console
            ndk {
                debugSymbolLevel = "FULL"
            }

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Override the app name
            resValue("string", "app_name", "EF (Debug)")
            manifestPlaceholders["phoneScheme"] = "elevatefitnessdebug"
            manifestPlaceholders["wearScheme"] = "elevatefitnessweardebug"
            buildConfigField("String", "PHONE_SCHEME", "\"elevatefitnessdebug\"")
            buildConfigField("String", "WEAR_SCHEME", "\"elevatefitnessweardebug\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
            freeCompilerArgs = listOf("-XXLanguage:+ContextParameters")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes.add("/META-INF/{AL2.0,LGPL2.1}")
        }
    }
}

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)

    implementation(libs.health.connect)
    implementation(libs.mlkit.genai.prompt)
    implementation(libs.vico.compose)
    implementation(libs.maplibre.android)
    implementation(libs.vico.compose.m3)
    implementation(project(":shared"))
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.wear.remote.interactions)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.accompanist.permissions)
    implementation(libs.material3.adaptive.navigation.suite)
    implementation(libs.adaptive)
    implementation(libs.androidx.adaptive.navigation3)
    implementation(libs.reorderable)

    implementation(libs.wearable.play.services)
    implementation(libs.graphs) {
        // the library wrongly declares its test dependency as a runtime one: it would ship in
        // the app and pin the instrumented tests to an old androidx.test version
        exclude(group = "androidx.test.ext")
    }
    implementation(libs.palette.ktx)
    implementation(libs.coil.compose)

    implementation(libs.gson)
    implementation(libs.datastore.preferences)
    implementation(libs.datastore.proto)
    implementation(libs.protobuf.kotlin.lite)
    implementation(libs.protobuf.protoc.stnd)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.dagger)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.core.ktx)
    implementation(libs.work.runtime)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.activity.compose)
    implementation(libs.horologist.datalayer.phone)
    implementation(libs.horologist.datalayer)
    implementation(libs.horologist.datalayer.grpc)
    // widgets
    implementation(libs.compose.remote.creation)
    implementation(libs.compose.remote.core)
    implementation(libs.compose.remote.player.view)
    implementation(libs.compose.remote.player.core)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.room.testing)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.test.manifest)
}
