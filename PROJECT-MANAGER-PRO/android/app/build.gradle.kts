plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
 namespace = "com.projectmanagerpro"
 compileSdk = 35
 defaultConfig { applicationId = "com.projectmanagerpro.compat"; minSdk = 26; targetSdk = 35; versionCode = providers.environmentVariable("APK_VERSION_CODE").orNull?.toInt() ?: 2; versionName = providers.environmentVariable("APK_VERSION_NAME").orNull ?: "0.1.1-compat" }
 buildTypes {
  // Separate, debug-signed APK; never replaces the installed release.
  create("pilot") {
   initWith(getByName("debug"))
   applicationIdSuffix = ".pilot"
   versionNameSuffix = "-pilot"
   // The trusted pilot workflow signs the unsigned APK after compilation.
   if (providers.environmentVariable("PILOT_UNSIGNED").orNull == "true") signingConfig = null
   matchingFallbacks += listOf("debug")
  }
  release {
   isMinifyEnabled = false
  }
 }
}
dependencies { testImplementation("junit:junit:4.13.2") }
dependencies { implementation("androidx.core:core:1.15.0") }

android.defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
dependencies {
 androidTestImplementation("androidx.test:runner:1.6.2")
 androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
