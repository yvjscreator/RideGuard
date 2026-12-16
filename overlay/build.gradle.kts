plugins { alias(libs.plugins.android.library) }

android {
    namespace = "dev.rideguard.overlay"
    compileSdk = 36
    testOptions.unitTests.isIncludeAndroidResources = true
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation(project(":core:calculator"))
    implementation(project(":core:model"))
    implementation(project(":core:settings"))
}
