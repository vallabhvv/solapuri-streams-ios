import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/** Android library with the shared SDK levels and JUnit for JVM unit tests. */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        extensions.configure<LibraryExtension> {
            configureAndroidCommon()
            testOptions.unitTests.isReturnDefaultValues = true
        }
        dependencies {
            add("testImplementation", libs.lib("junit"))
        }
    }
}

/** Library that also contains Compose code. */
class AndroidLibraryComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("streams.android.library")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        extensions.configure<LibraryExtension> {
            buildFeatures.compose = true
        }
        dependencies {
            add("implementation", platform(libs.lib("androidx-compose-bom")))
        }
    }
}

/** Room via KSP, with the schema exported to `<module>/schemas` for migration tracking. */
class AndroidRoomConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.google.devtools.ksp")
        extensions.configure<com.google.devtools.ksp.gradle.KspExtension> {
            arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.absolutePath)
            arg("room.generateKotlin", "true")
        }
        dependencies {
            add("implementation", libs.lib("androidx-room-runtime"))
            add("implementation", libs.lib("androidx-room-paging"))
            add("ksp", libs.lib("androidx-room-compiler"))
        }
    }
}
