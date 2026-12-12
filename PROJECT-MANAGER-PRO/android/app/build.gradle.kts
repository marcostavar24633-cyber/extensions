plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
 namespace = "com.projectmanagerpro"
 compileSdk = 35
 defaultConfig { applicationId = "com.projectmanagerpro.compat"; minSdk = 26; targetSdk = 35; versionCode = 2; versionName = "0.1.1-compat" }
 sourceSets.getByName("lite").java.setSrcDirs(listOf("src/lite/java"))
 flavorDimensions += "edition"
 productFlavors {
  create("full") { dimension = "edition" }
  create("lite") { dimension = "edition"; applicationId = "com.projectmanagerpro.lite" }
 }
}
