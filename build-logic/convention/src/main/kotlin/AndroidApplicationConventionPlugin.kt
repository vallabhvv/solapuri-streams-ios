import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * Phone and TV apps: shared SDK levels, Compose, the brand x distribution flavors and build types.
 * Each brand flavor sets its applicationId and depends on its `:brands:<id>` module.
 */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

        extensions.configure<ApplicationExtension> {
            configureAndroidCommon()
            defaultConfig.targetSdk = StreamsSdk.TARGET

            flavorDimensions += listOf("brand", "distribution")
            productFlavors {
                // -Pstreams.updateUrl=... overrides the update manifest address (local testing).
                val updateUrlOverride = providers.gradleProperty("streams.updateUrl").orNull
                StreamsBrands.all.forEach { brand ->
                    create(brand.id) {
                        dimension = "brand"
                        applicationId = brand.applicationId
                        buildConfigField("String", "UPDATE_URL", "\"${updateUrlOverride ?: brand.updateUrl}\"")
                    }
                }
                create("play") {
                    dimension = "distribution"
                    buildConfigField("String", "DISTRIBUTION", "\"play\"")
                }
                create("direct") {
                    dimension = "distribution"
                    versionNameSuffix = "-direct"
                    buildConfigField("String", "DISTRIBUTION", "\"direct\"")
                }
            }

            // Permanent release key (created once by tools/release/create-release-key.ps1, kept outside the repo).
            // -Pstreams.signingProperties=... points elsewhere. Without it, release builds are left unsigned.
            val signingProps = providers.gradleProperty("streams.signingProperties").orNull?.let { file(it) }
                ?: rootProject.file("../signing/keystore.properties")
            val releaseSigning = if (signingProps.isFile) {
                val p = java.util.Properties().apply { signingProps.reader(Charsets.UTF_8).use { load(it) } }
                signingConfigs.create("release") {
                    storeFile = signingProps.parentFile.resolve(p.getProperty("storeFile"))
                    storePassword = p.getProperty("storePassword")
                    keyAlias = p.getProperty("keyAlias")
                    keyPassword = p.getProperty("keyPassword")
                    storeType = "PKCS12"
                }
            } else {
                null
            }

            buildTypes {
                getByName("debug") {
                    applicationIdSuffix = ".debug"
                    versionNameSuffix = "-debug"
                }
                getByName("release") {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
                    releaseSigning?.let { signingConfig = it }
                }
                // Release speed for testing on a device: optimised and shrunk like release, but signed with the
                // debug key and installed over the debug app (same id), so test playlists stay. Not for publishing.
                create("perf") {
                    initWith(getByName("release"))
                    applicationIdSuffix = ".debug"
                    versionNameSuffix = "-perf"
                    signingConfig = signingConfigs.getByName("debug")
                    matchingFallbacks += "release"
                    isDebuggable = false
                }
            }

            buildFeatures.compose = true
            buildFeatures.buildConfig = true
        }

        // -Pstreams.versionCode / -Pstreams.versionName override the app version (testing in-app updates).
        val codeOverride = providers.gradleProperty("streams.versionCode").orNull?.toIntOrNull()
        val nameOverride = providers.gradleProperty("streams.versionName").orNull
        if (codeOverride != null || nameOverride != null) {
            extensions.configure<com.android.build.api.variant.ApplicationAndroidComponentsExtension> {
                onVariants { variant ->
                    variant.outputs.forEach { output ->
                        codeOverride?.let { output.versionCode.set(it) }
                        nameOverride?.let { output.versionName.set(it) }
                    }
                }
            }
        }

        dependencies {
            StreamsBrands.all.forEach { brand ->
                add("${brand.id}Implementation", project(":brands:${brand.id}"))
            }
            add("implementation", platform(libs.lib("androidx-compose-bom")))
            add("debugImplementation", libs.lib("androidx-compose-ui-tooling"))
        }
    }
}
