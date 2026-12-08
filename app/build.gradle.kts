import java.util.Properties
import org.gradle.api.GradleException

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.play.publisher)
}

// --- Versioning ------------------------------------------------------------
// Base marketing version. The integer versionCode that Play requires to increase on
// every upload is derived automatically: in CI it uses the build/run number (offset by
// a base so it always climbs), and locally it stays at 1 for convenience. Override the
// CI number with FOGGERZ_VERSION_CODE if you ever need an explicit value.
val baseVersionName = "0.1.0"
val versionCodeBase = 1            // bump only for intentional baseline resets
val resolvedVersionCode: Int = run {
    System.getenv("FOGGERZ_VERSION_CODE")?.toIntOrNull()?.let { return@run it }
    val ci = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
    if (ci != null) versionCodeBase + ci else versionCodeBase
}

// --- Release signing -------------------------------------------------------
// Credentials come from one of two places, in priority order:
//   1. A local `keystore.properties` (git-ignored) next to the project root.
//   2. Environment variables (used by CI):
//        FOGGERZ_KEYSTORE       absolute path to the .jks
//        FOGGERZ_KEYSTORE_PASSWORD, FOGGERZ_KEY_ALIAS, FOGGERZ_KEY_PASSWORD
// If neither is configured, release builds fall back to the debug signing key so
// they still assemble (handy for unsigned CI artifacts / local smoke tests).
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

fun signingValue(propKey: String, envKey: String): String? =
    (keystoreProps.getProperty(propKey) ?: System.getenv(envKey))?.takeIf { it.isNotBlank() }

val releaseStorePath = signingValue("storeFile", "FOGGERZ_KEYSTORE")
val hasReleaseSigning = releaseStorePath != null

android {
    namespace = "com.foggerz.studio"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.foggerz.studio"
        minSdk = 26          // Android 8.0 — tablet/stylus-first
        targetSdk = 34
        versionCode = resolvedVersionCode
        versionName = baseVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStorePath!!)
                storePassword = signingValue("storePassword", "FOGGERZ_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "FOGGERZ_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "FOGGERZ_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Use the real release key when configured; otherwise fall back to debug so
            // the build still produces an installable (debug-signed) artifact.
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Build identity for the in-app REPORT (device report #5): which APK is
    // this? CI passes GITHUB_SHA / GITHUB_REF_NAME (GITHUB_HEAD_REF on PRs);
    // local builds ask git; otherwise "unknown".
    fun gitOut(vararg args: String): String? = runCatching {
        val p = ProcessBuilder("git", *args).directory(rootProject.projectDir).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        if (p.waitFor() == 0 && out.isNotBlank()) out else null
    }.getOrNull()
    val foggerzGitSha: String = System.getenv("GITHUB_SHA")?.takeIf { it.isNotBlank() }?.take(8)
        ?: gitOut("rev-parse", "--short=8", "HEAD") ?: "unknown"
    val foggerzBranch: String = System.getenv("GITHUB_HEAD_REF")?.takeIf { it.isNotBlank() }
        ?: System.getenv("GITHUB_REF_NAME")?.takeIf { it.isNotBlank() }
        ?: gitOut("rev-parse", "--abbrev-ref", "HEAD") ?: "unknown"
    defaultConfig {
        buildConfigField("String", "FOGGERZ_GIT_SHA", "\"$foggerzGitSha\"")
        buildConfigField("String", "FOGGERZ_BRANCH", "\"$foggerzBranch\"")
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

dependencies {
    implementation(project(":core-common"))
    implementation(project(":core-model"))
    implementation(project(":engine-gl"))
    implementation(project(":feature-canvas"))
    implementation(project(":feature-timeline"))
    implementation(project(":feature-layers"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.coroutines.android)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}

// --- Architecture guardrails (AGENTS.md §3) ----------------------------------
// These gates exist so no agent (or human) can silently revert this app to
// the ProCraft app's UI, a boilerplate shell, or a WebView: they run inside
// assembleDebug/assembleRelease, which CI already builds. Do not delete,
// disable, or bypass them — see AGENTS.md.

// Gate 1: the merged manifest must keep com.foggerz.studio.MainActivity as
// the MAIN/LAUNCHER entry and carry no ProCraft-app references.
tasks.register("verifyFoggerzManifest") {
    group = "verification"
    description = "Fails if the merged manifest loses the Foggerz launcher or gains ProCraft-app references."
    dependsOn("processDebugMainManifest")
    doLast {
        val buildDir = layout.buildDirectory.get().asFile
        val candidates = listOf(
            "intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml",
            "intermediates/merged_manifests/debug/processDebugMainManifest/AndroidManifest.xml",
        ).map { File(buildDir, it) }
        val manifestFile = candidates.firstOrNull { it.exists() }
            ?: buildDir.walkTopDown().firstOrNull {
                it.isFile && it.name == "AndroidManifest.xml" && it.path.contains("merged_manifest")
            }
            ?: throw GradleException("Merged AndroidManifest.xml not found under $buildDir")
        val xml = manifestFile.readText()
        val required = listOf(
            "com.foggerz.studio",
            "MainActivity",
            "android.intent.action.MAIN",
            "android.intent.category.LAUNCHER",
        )
        for (entry in required) {
            if (!xml.contains(entry)) {
                throw GradleException(
                    "ARCHITECTURE VIOLATION: merged manifest is missing '$entry'. " +
                        "The launcher must stay com.foggerz.studio.MainActivity (Glass Horizon). See AGENTS.md."
                )
            }
        }
        val forbidden = listOf("io.github.artcraftandroid", "procraft")
        for (entry in forbidden) {
            if (xml.contains(entry, ignoreCase = true)) {
                throw GradleException(
                    "ARCHITECTURE VIOLATION: merged manifest contains forbidden reference '$entry'. " +
                        "The ProCraft app (android/) must never become this app's UI. See AGENTS.md."
                )
            }
        }
        println("PASS [verifyFoggerzManifest]: launcher is com.foggerz.studio.MainActivity, no ProCraft-app references.")
    }
}

// Gate 2: Foggerz module sources must not import the ProCraft app's package
// or any WebView API (the InkFrame port is native — no HTML, no WebView).
tasks.register("verifyFoggerzSourceImports") {
    group = "verification"
    description = "Fails if Foggerz sources import io.github.artcraftandroid.* or android.webkit.*."
    doLast {
        val modules = listOf(
            "app", "core-common", "core-model", "engine-gl",
            "feature-canvas", "feature-timeline", "feature-layers",
        )
        val forbidden = listOf(
            Regex("""import\s+io\.github\.artcraftandroid\."""),
            Regex("""import\s+android\.webkit\."""),
        )
        val violations = mutableListOf<String>()
        for (module in modules) {
            val srcDir = rootProject.file("$module/src/main")
            if (!srcDir.exists()) continue
            srcDir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { ktFile ->
                    ktFile.readLines().forEachIndexed { i, line ->
                        val trimmed = line.trim()
                        if (trimmed.startsWith("import ")) {
                            for (pattern in forbidden) {
                                if (pattern.containsMatchIn(trimmed)) {
                                    violations.add("${ktFile.path}:${i + 1} -> $trimmed")
                                }
                            }
                        }
                    }
                }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "ARCHITECTURE VIOLATION: Foggerz sources must not import the ProCraft app " +
                    "package or WebView APIs:\n" + violations.joinToString("\n")
            )
        }
        println("PASS [verifyFoggerzSourceImports]: zero forbidden imports in Foggerz modules.")
    }
}

tasks.register("verifyFoggerzArchitecture") {
    group = "verification"
    description = "Runs all Foggerz architecture guardrail gates."
    dependsOn("verifyFoggerzManifest", "verifyFoggerzSourceImports")
}

// Enforce automatically on every APK build (debug + release).
tasks.matching { it.name == "assembleDebug" || it.name == "assembleRelease" }.configureEach {
    dependsOn("verifyFoggerzArchitecture")
}

// --- Google Play publishing (Triple-T Gradle Play Publisher) ----------------
// Uploads the signed .aab to a Play track via the `publishReleaseBundle` task. The
// service-account JSON is supplied by CI through PLAY_SERVICE_ACCOUNT_JSON_FILE (a path
// written by the workflow) or a local `play-service-account.json` (git-ignored). When
// neither is present the plugin is disabled so ordinary builds are unaffected.
run {
    val saJson = System.getenv("PLAY_SERVICE_ACCOUNT_JSON_FILE")
        ?: rootProject.file("play-service-account.json").takeIf { it.exists() }?.absolutePath
    play {
        if (saJson != null) {
            serviceAccountCredentials.set(file(saJson))
        } else {
            // No credentials -> don't wire publishing into this build.
            enabled.set(false)
        }
        // Default to the internal testing track for fast on-device iteration.
        track.set(System.getenv("PLAY_TRACK") ?: "internal")
        // Treat uploads as completed releases (use a fraction for staged rollouts).
        releaseStatus.set(com.github.triplet.gradle.androidpublisher.ReleaseStatus.COMPLETED)
    }
}
