plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Tenue à jour par release-please.
val appVersion = "0.2.0" // x-release-please-version

android {
    namespace = "fr.bifurk"
    compileSdk = 35
    buildToolsVersion = "35.0.0" // seule version présente dans le SDK Nix

    defaultConfig {
        applicationId = "fr.bifurk"
        minSdk = 26
        targetSdk = 35
        // 1.2.3 → 10203 : toujours croissant, comme Android l'exige.
        versionCode = appVersion.split(".").fold(0) { code, part -> code * 100 + part.toInt() }
        versionName = appVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Fond de carte : style MapLibre (OpenFreeMap, gratuit et sans clé). Modifiable ici.
        buildConfigField("String", "MAP_STYLE_URL", "\"https://tiles.openfreemap.org/styles/liberty\"")
        // Géocodage : instance publique de Photon (komoot), usage modéré. Modifiable ici.
        buildConfigField("String", "PHOTON_URL", "\"https://photon.komoot.io\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    // Robolectric : tests de la base Room sans émulateur.
    testOptions.unitTests.isIncludeAndroidResources = true
}

// Schémas de la base, versionnés : ils serviront à écrire et tester les migrations.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Profils de routage : source unique dans profiles/, copiée dans les assets sous « profiles/ ».
val syncProfiles by tasks.registering(Sync::class) {
    from(rootProject.layout.projectDirectory.dir("profiles")) {
        include("*.json", "*.brf", "LICENSE-brouter.txt")
        into("profiles")
    }
    into(layout.buildDirectory.dir("generated/bifurk-assets"))
}
android.sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/bifurk-assets"))
tasks.named("preBuild") { dependsOn(syncProfiles) }
// Les tests lisent aussi ces fichiers directement.
tasks.withType<Test>().configureEach {
    inputs.dir(rootProject.layout.projectDirectory.dir("profiles")).withPathSensitivity(PathSensitivity.RELATIVE)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    debugImplementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.maplibre.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
