plugins {
    id("magisk.android.application")
    id("magisk.android.distribution")
    id("magisk.app.signing")
    id("magisk.app.packaging")
    id(libs.plugins.kotlin.parcelize.get().pluginId)
    id("magisk.android.room")
    id("magisk.android.compose")
    id(libs.plugins.kotlin.serialization.get().pluginId)
}

val versionNameStr = providers.gradleProperty("versionName")
    .orElse(libs.versions.versionName)
    .get()
val versionCodeInt = providers.gradleProperty("versionCode")
    .map { requireNotNull(it.toIntOrNull()) { "Invalid -PversionCode=$it" } }
    .orElse(libs.versions.versionCode.map { it.toInt() })
    .get()
val ndkVersionStr = libs.versions.ndk.get()
val relayDownloadUrl = "https://github.com/magisk3171/xinyi-relay"
val allowConflictBypass = findProperty("allowConflictBypass")
    ?.toString()
    ?.toBooleanStrictOrNull()
    ?: false
// Wave 3 artifact-first: the SMS-parser plaintext-log contract mirrors the kit's own
// verification-runtime test. Source-shaped builds (-PsmscodeCoreSource) export the kit
// checkout so the host-side mirror assertion runs for real; artifact builds resolve no
// source and defer to the kit-side contract (see LogChannelContractTest).
providers.gradleProperty("smscodeCoreSource").orNull?.let { smscodeKitSourcesRoot ->
    tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
        systemProperty("xsc.smscodeKitSourcesRoot", smscodeKitSourcesRoot)
    }
}

val generatedSmsCodeRulesAssetsDir = layout.buildDirectory.dir("generated/smscodeRulesAssets")
val syncSmsCodeRulesAssets = tasks.register<Sync>("syncSmsCodeRulesAssets") {
    val rulesRoot = rootProject.layout.projectDirectory.dir("smscode/rules")
    from(rulesRoot.dir("_meta")) {
        into("meta")
    }
    from(rulesRoot.dir("rules")) {
        into("rules")
    }
    into(generatedSmsCodeRulesAssetsDir.map { it.dir("smscode-rules") })
}

val verifySmsCodeRulesIndex = tasks.register<org.gradle.api.tasks.Exec>("verifySmsCodeRulesIndex") {
    group = "verification"
    inputs.file(rootProject.layout.projectDirectory.file("smscode/rules/_meta/rules-index.json"))
    workingDir(rootProject.layout.projectDirectory.dir("smscode/rules").asFile)
    commandLine("python3", "tools/build_index.py", "--check")
}

android {
    namespace = "com.github.tianma8023.xposed.smscode"
    ndkVersion = ndkVersionStr


    androidResources {
        localeFilters.addAll(listOf("en", "ru", "zh-rCN", "zh-rTW"))
    }

    defaultConfig {
        applicationId = "com.github.tianma8023.xposed.smscode"
        versionCode = versionCodeInt
        versionName = versionNameStr

        buildConfigField("String", "LOG_TAG", "\"smscode\"")
        buildConfigField("int", "MODULE_VERSION", "$versionCodeInt")
        buildConfigField("boolean", "ALLOW_CONFLICT_BYPASS", allowConflictBypass.toString())
        buildConfigField("String", "B_DOWNLOAD_URL", "\"$relayDownloadUrl\"")
    }


    buildFeatures {
        buildConfig = true
        compose = true
    }

    // Play and github differ in two store-facing SDK decisions. CI passes
    // -PcompileSdk=DEV for the github jobs and leaves the stable 37.2 platform
    // for the Play bundle, so AGP never stamps android:testOnly into the artifact
    // that goes to the store. The Play artifact also has to declare an SDK level
    // Google Play accepts: Play has not opened Android 38 yet and rejects a
    // targetSdk 38 bundle with "SDK version used by APK is too high", so only the
    // play flavor is pinned while github keeps the catalog level (38).
    productFlavors {
        named("play") {
            targetSdk = 37
        }
    }

    sourceSets {
        getByName("main") {
            assets.directories.add(generatedSmsCodeRulesAssetsDir.get().asFile.absolutePath)
        }
        // Sources live under src/<name>/kotlin. AGP compiles src/<name>/java by default, so
        // each source set is pointed at the kotlin directory explicitly.
        listOf("main", "test", "github", "play").forEach { name ->
            findByName(name)?.kotlin?.directories?.add("src/$name/kotlin")
        }
    }
    packaging {
        resources {
            excludes += "**/*.kotlin_*"
            excludes += "META-INF/NOTICE.md"
            excludes += "META-INF/LICENSE.md"
            excludes += "META-INF/INDEX.LIST"
            merges += "META-INF/xposed/*"
        }
    }

}

tasks.named("preBuild") {
    dependsOn(syncSmsCodeRulesAssets, verifySmsCodeRulesIndex)
}


tasks.named("check") {
    dependsOn(verifySmsCodeRulesIndex)
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))
    implementation(project(":presentation"))
    implementation(libs.ui.kit)
    implementation(libs.uikit.governance.github)
    implementation(project(":hook"))
    implementation(project(":runtime"))
    implementation(libs.smscode.domain)
    implementation(libs.smscode.runtime)
    implementation(libs.smscode.verification.runtime)
    implementation(libs.smscode.rule)
    implementation(libs.smscode.db)
    implementation(libs.smscode.verification.asProvider())
    implementation(libs.smscode.hook)
    implementation(libs.xposed.kit)
    implementation(libs.xposed.capability)
    implementation(libs.xposed.runtime)
    implementation(libs.xposed.logging)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    compileOnly(libs.libxposed.api)
    implementation(libs.xposed.service)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.compose.runtime.livedata)
    implementation(libs.androidx.compose.material3.windowSizeClass)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material3.adaptive.navigation)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.mockk)
    implementation(libs.timber)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.collections.immutable)

    // R8-only classpath shim: kotlinx-datetime 0.9.x calls
    // java.time.zone.ZoneRulesProvider.getVersions(), a JDK-internal class that
    // android.jar does not expose. compileOnly keeps it out of the APK.
    compileOnly(files(rootProject.file("gradle/r8-shim/java-time-zone-shim.jar")))
}

val verifyNoLocalVerificationEngine = tasks.register("verifyNoLocalVerificationEngine") {
    group = "verification"
    description = "Ensure the app shell owns neither hook runtime code nor a local verification engine."

    val projectRoot = layout.projectDirectory.asFile
    val sourceRoots = listOf("src/main/kotlin", "src/main/java").map(projectRoot::resolve)
    val forbiddenPackagePath = "/io/github/magisk317/smscode/xp/"

    inputs.files(sourceRoots)

    doLast {
        val violations = sourceRoots.flatMap { root ->
            if (!root.exists()) return@flatMap emptyList()
            root.walkTopDown()
                .filter { it.isFile && it.extension in setOf("kt", "java") }
                .filter { it.path.replace(File.separatorChar, '/').contains(forbiddenPackagePath) }
                .map { it.relativeTo(projectRoot).path }
                .toList()
        }

        if (violations.isNotEmpty()) {
            error(
                buildString {
                    appendLine("App shell must not own Xposed runtime or local verification engine code; use :hook or smscode-core:")
                    violations.distinct().sorted().forEach { appendLine(it) }
                },
            )
        }
    }
}

tasks.named("check").configure {
    dependsOn(verifyNoLocalVerificationEngine)
}
