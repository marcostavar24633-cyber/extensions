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


// The same source used by the Firefox target; no copied JS implementation.
val modelPickerAssets = layout.buildDirectory.dir("generated/model-picker-assets")
val syncModelPickerAsset by tasks.registering(Sync::class) {
    from("../../shared/model-picker.js", "../../shared/webview-quick.js", "../../shared/webview-chat-scroll.js", "../../shared/recommendation.js", "../../shared/response-watcher.js", "../../shared/webview-model-next.js")
    into(modelPickerAssets)
}
android.sourceSets.getByName("main").assets.srcDir(modelPickerAssets)
tasks.named("preBuild").configure { dependsOn(syncModelPickerAsset) }
