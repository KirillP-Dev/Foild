plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.foilcards"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.foilcards"
        minSdk = 26
        targetSdk = 36
        versionCode = 31
        versionName = "0.30.1"
    }
    // Builds signed with the same key install over each other. debug.keystore isn't in Git: without it, Android's own test key of
    // this computer signs the app, and the phone asks to remove an app signed with another key first.
    val sharedKey = file("debug.keystore")
    if (sharedKey.exists()) signingConfigs {
        getByName("debug") {
            storeFile = sharedKey
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        // Android runs debuggable apps much more slowly. Attach a debugger by removing this line.
        debug { isDebuggable = false }
    }
    // Masks, shaders and patterns are the same files as in the browser extension. Those in assets-personal may not be published
    // and aren't in Git: build with -Pstore to leave them out where they exist.
    sourceSets["main"].assets.srcDirs(
        listOfNotNull("src/main/assets", "../shared/assets", "../shared/assets-personal".takeUnless { project.hasProperty("store") }),
    )
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":shared"))
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
