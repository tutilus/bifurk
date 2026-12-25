plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Tenue à jour par release-please.
val appVersion = "0.3.0" // x-release-please-version

// Clé de signature, hors du dépôt : créée par `task apk:key`, recréée depuis les secrets par la CI.
val signingDir = File(System.getenv("BIFURK_SIGNING_DIR") ?: "${System.getProperty("user.home")}/.config/bifurk")
val signingStore = signingDir.resolve("release.p12")
val signingPassword = signingDir.resolve("release.password")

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
        // Points d'intérêt de France, publiés chaque semaine par .github/workflows/poi.yml (voir poi/README.md).
        // -Pbifurk.poiUrl=http://10.0.2.2:8123/poi-france.tsv.gz pour essayer un fichier local sur l'émulateur.
        val poiUrl = (findProperty("bifurk.poiUrl") as String?)
            ?: "https://github.com/tutilus/bifurk/releases/download/points-interet/poi-france.tsv.gz"
        buildConfigField("String", "POI_URL", "\"$poiUrl\"")
    }

    signingConfigs {
        // Sans clé, l'APK release est compilé mais pas signé : Android refuse de l'installer.
        if (signingStore.exists() && signingPassword.exists()) {
            create("release") {
                storeFile = signingStore
                storeType = "PKCS12"
                storePassword = signingPassword.readText().trim()
                keyAlias = "bifurk"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        debug {
            // Application distincte (« Bifurk dev ») : elle cohabite avec la version signée et ses trajets.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            // Téléphones seulement ; -Pbifurk.abi=x86_64 pour essayer cette version sur l'émulateur.
            ndk { abiFilters += (findProperty("bifurk.abi") as String?) ?: "arm64-v8a" }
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

// Profils de routage et catégories de points d'intérêt : sources uniques dans profiles/ et poi/, copiées dans les assets.
val syncProfiles by tasks.registering(Sync::class) {
    from(rootProject.layout.projectDirectory.dir("profiles")) {
        include("*.json", "*.brf", "LICENSE-brouter.txt")
        into("profiles")
    }
    from(rootProject.layout.projectDirectory.dir("poi")) {
        include("categories.json")
        into("poi")
    }
    into(layout.buildDirectory.dir("generated/bifurk-assets"))
}
android.sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/bifurk-assets"))
tasks.named("preBuild") { dependsOn(syncProfiles) }
// Les tests lisent aussi ces fichiers directement.
tasks.withType<Test>().configureEach {
    inputs.dir(rootProject.layout.projectDirectory.dir("profiles")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(rootProject.layout.projectDirectory.file("poi/categories.json")).withPathSensitivity(PathSensitivity.RELATIVE)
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
