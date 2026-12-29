plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("dev.flutter.flutter-gradle-plugin")
}

android {
    namespace = "dev.peachycad.lumositty"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    ndkVersion = "28.2.13676358"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    defaultConfig {
        applicationId = namespace
        minSdk = 26
        targetSdk = 36
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }
    flavorDimensions += "device"
    productFlavors {
        create("tv") { dimension = "device" }
        create("phone") {
            dimension = "device"
            applicationIdSuffix = ".remote"
        }
    }
    sourceSets["tv"].assets.directories.add("../../build/embedded")
    sourceSets.getByName("test").resources.directories.add("../../../contract")
    buildFeatures { compose = true }
    packaging.resources.excludes += setOf("META-INF/INDEX.LIST", "META-INF/*.kotlin_module", "META-INF/io.netty.versions.properties")
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
}

kotlin { compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
flutter { source = "../.." }

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.foundation:foundation:1.13.1")
    "tvImplementation"("io.ktor:ktor-server-cio:3.6.3")
    "tvImplementation"("io.ktor:ktor-server-websockets:3.6.3")
    "tvImplementation"("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    "phoneImplementation"("androidx.compose.material3:material3:1.5.0")
    "phoneImplementation"("com.journeyapps:zxing-android-embedded:4.3.0")
    "testTvImplementation"("com.squareup.okhttp3:okhttp:5.5.1")
    testImplementation("junit:junit:4.13.2")
}

// Keep JVM tests available for both release flavors used by tools/check.sh.
androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        variant.hostTests.getValue(com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE).enable = true
    }
}
