import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Kotlin Multiplatform library shared by the Android apps and the iOS app: Android (same SDK levels as the other
 * modules) + iOS device/simulator. Code lives in commonMain; androidMain/iosMain hold the platform pieces.
 * Tests in commonTest run on the JVM (Android host tests) and, on macOS, in the iOS simulator.
 * Each module sets its namespace: `kotlin { android { namespace = "..." } }`.
 */
class KmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        pluginManager.apply("com.android.kotlin.multiplatform.library")
        extensions.configure<KotlinMultiplatformExtension> {
            (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget> {
                compileSdk { version = release(StreamsSdk.COMPILE) { minorApiLevel = StreamsSdk.COMPILE_MINOR } }
                minSdk = StreamsSdk.MIN
                compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
                withHostTest { isReturnDefaultValues = true }
            }
            iosArm64()
            iosSimulatorArm64()
            compilerOptions.freeCompilerArgs.add("-Xexpect-actual-classes")
            sourceSets.getByName("commonTest").dependencies { implementation(kotlin("test")) }
        }
    }
}
