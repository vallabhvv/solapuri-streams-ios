import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

/** Single place for SDK levels and Java target shared by every Android module. */
object StreamsSdk {
    const val COMPILE = 37
    const val COMPILE_MINOR = 2 // AndroidX (Compose 1.13) requires compile SDK 37.1+
    const val TARGET = 36
    const val MIN = 24
    val JAVA = JavaVersion.VERSION_17
}

/**
 * White-label brand registry. Each entry needs a `:brands:<id>` module exposing `top.iptv18.streams.brand.Brand`.
 * Adding a brand = add an entry here + create its module + include it in settings.gradle.kts.
 */
object StreamsBrands {
    /** [updateUrl]: update manifest for direct (non-Play) builds, on the brand's website. */
    data class BrandDef(val id: String, val applicationId: String, val updateUrl: String)

    val all = listOf(
        BrandDef(
            id = "solapuristreams",
            applicationId = "solapuristreams.iptv18.top",
            updateUrl = "https://solapuristreams.iptv18.top/app/update.json",
        ),
    )
}

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.lib(alias: String) = findLibrary(alias).get()

internal fun CommonExtension.configureAndroidCommon() {
    compileSdk = StreamsSdk.COMPILE
    compileSdkMinor = StreamsSdk.COMPILE_MINOR
    defaultConfig.minSdk = StreamsSdk.MIN
    compileOptions.sourceCompatibility = StreamsSdk.JAVA
    compileOptions.targetCompatibility = StreamsSdk.JAVA
}
