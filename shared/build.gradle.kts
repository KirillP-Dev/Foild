import org.jetbrains.kotlin.gradle.dsl.JsModuleKind
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { id("org.jetbrains.kotlin.multiplatform") }

kotlin {
    // For the Android app.
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    // For the browser extension, as one plain script. Only extension/build.sh asks for it, so the app builds without it.
    if (project.hasProperty("extension")) js {
        outputModuleName.set("foild")
        browser()
        binaries.executable()
        compilerOptions {
            moduleKind.set(JsModuleKind.MODULE_PLAIN)
            sourceMap.set(false)
        }
    }
}
