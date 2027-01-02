plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "app.flash"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    applicationId = "app.flash"
    minSdk = 24
    targetSdk = 37
    versionCode = 24
    versionName = "1.7.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Release signing reads the keystore from env vars set by GitHub Actions (never committed).
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH")
      if (keystorePath != null) {
        storeFile = file(keystorePath)
        storePassword = System.getenv("KEYSTORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS") ?: "ponslauncher"
        keyPassword = System.getenv("KEY_PASSWORD")
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      // -PpreR8 builds the same release code without R8 to measure the size baseline (see ci.yml).
      val preR8 = providers.gradleProperty("preR8").isPresent
      isMinifyEnabled = !preR8
      isShrinkResources = !preR8
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (System.getenv("KEYSTORE_PATH") != null) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
    debug {
      // Use the normal debug key for debug builds.
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    // BuildConfig is used by CrashReporter for versionName/versionCode.
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  packaging {
    resources {
      excludes += setOf(
        "/META-INF/DISCLAIMER",
        "/META-INF/DEPENDENCIES",
        "/META-INF/NOTICE",
        "/META-INF/NOTICE.txt",
        "/META-INF/LICENSE",
        "/META-INF/LICENSE.txt",
        "/META-INF/versions/9/OSGI-INF/MANIFEST.MF",
        "/META-INF/BCKEY.DSA",
        "/META-INF/BCKEY.SF",
        "/META-INF/AL2.0",
        "/META-INF/LGPL2.1"
      )
    }
  }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigationevent)
  implementation("androidx.navigationevent:navigationevent-compose:1.2.0")
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.miuix.ui)
  implementation(libs.miuix.preference)
  implementation(libs.miuix.icons.symbol)
  implementation(libs.miuix.nav)
  implementation(libs.miuix.squircle)
  implementation(libs.okhttp)
  implementation(libs.web3j.core)
  implementation(libs.zxing.core)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}

// Robolectric downloads its Android runtime jar (android-all-instrumented) itself at test time, outside Gradle.
// Fetch it through Gradle instead, so it is cached, retried and available offline (prevents Maven Central 429s in CI).
val robolectricRuntime by configurations.creating
dependencies { robolectricRuntime("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7") }
val robolectricJarsDir = layout.buildDirectory.dir("robolectric-jars")
val prepareRobolectricJars by tasks.registering(Copy::class) {
  from(robolectricRuntime)
  into(robolectricJarsDir)
}
tasks.withType<Test>().configureEach {
  dependsOn(prepareRobolectricJars)
  systemProperty("robolectric.offline", "true")
  systemProperty("robolectric.dependency.dir", robolectricJarsDir.get().asFile.absolutePath)
}
