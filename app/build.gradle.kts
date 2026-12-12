import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.zygoteloader)
}

zygisk {
    packages(
        "tv.danmaku.bili",
        "tv.danmaku.bilibilihd",
        "com.bilibili.app.in",
        "com.bilibili.app.blue",
    )
    id = "bilicraft"
    name = "哔哩工坊 (BiliCraft)"
    author = "Night-stars-1"
    description = "哔哩哔哩净化与增强模块，支持 LSPosed 与 Zygisk 双模式"
    entrypoint = "io.github.bilimisc.xposed.ZygiskEntry"
    archiveName = "BiliCraft-zygisk"
    includeModuleApk = true
    moduleFiles("customize.d", "src/magisk/customize.d")
}

android {
    namespace = "io.github.bilimisc"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.bilimisc"
        minSdk = 26
        targetSdk = 37
        versionCode = 124
        versionName = "1.2.4"
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.exists()) {
            keystorePropsFile.inputStream().use { load(it) }
        }
    }
    val releaseKeystorePath = System.getenv("KEYSTORE_FILE")
        ?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty("storeFile").orEmpty()
    val releaseKeystoreFile = releaseKeystorePath.takeIf { it.isNotEmpty() }?.let { path ->
        val f = file(path)
        if (f.exists()) f else rootProject.file(path)
    }
    val hasReleaseKeystore = releaseKeystoreFile != null && releaseKeystoreFile.exists()

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                    ?.takeIf { it.isNotBlank() }
                    ?: keystoreProps.getProperty("storePassword").orEmpty()
                keyAlias = System.getenv("KEY_ALIAS")
                    ?.takeIf { it.isNotBlank() }
                    ?: keystoreProps.getProperty("keyAlias").orEmpty()
                keyPassword = System.getenv("KEY_PASSWORD")
                    ?.takeIf { it.isNotBlank() }
                    ?: keystoreProps.getProperty("keyPassword").orEmpty()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        additionalParameters += listOf("--allow-reserved-package-id", "--package-id", "0x15")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            merges += "META-INF/xposed/*"
            excludes += setOf(
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
            )
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(libs.hookbridge)
    implementation(libs.hookbridge.activity)
    implementation(libs.r8.annotations)
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
    implementation(libs.dexkit)

    implementation(libs.miuix.ui)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.icons)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}

/**
 * Compile-time guard: guarantees every UI feature toggle and every Xposed HookEnv.hook(...)
 * is covered by BiliMiscModule#reportFeatureHealthAsync() so new hooks or settings never
 * silently miss compatibility health reporting.
 */
val verifyHookHealthCoverage = tasks.register("verifyHookHealthCoverage") {
    group = "verification"
    description = "Verify every UI featureKey and Xposed HookEnv.hook ID is covered by health checks"

    val javaRoot = layout.projectDirectory.dir("src/main/java/io/github/bilimisc").asFile
    val moduleFile = javaRoot.resolve("xposed/BiliHooks.kt")
    val subPagesFile = javaRoot.resolve("ui/SubPages.kt")
    val xposedDir = javaRoot.resolve("xposed")

    inputs.file(moduleFile)
    inputs.file(subPagesFile)
    inputs.dir(xposedDir)

    doLast {
        val moduleSrc = moduleFile.readText(Charsets.UTF_8)
        val subPagesSrc = subPagesFile.readText(Charsets.UTF_8)

        val keyPattern = Regex("""MiscPrefs\.(KEY_[A-Z0-9_]+)""")
        val uiFeatureKeys = Regex("""featureKey\s*=\s*MiscPrefs\.(KEY_[A-Z0-9_]+)""")
            .findAll(subPagesSrc)
            .map { it.groupValues[1] }
            .toSet()

        val allCheckedBlock = Regex(
            """ALL_CHECKED_FEATURE_KEYS\s*=\s*setOf\((.*?)\n\s*\)""",
            setOf(RegexOption.DOT_MATCHES_ALL),
        ).find(moduleSrc)?.groupValues?.get(1)
            ?: throw GradleException("Cannot find ALL_CHECKED_FEATURE_KEYS in BiliMiscModule.kt")
        val registeredKeys = keyPattern.findAll(allCheckedBlock).map { it.groupValues[1] }.toSet()

        val reportFnStart = moduleSrc.indexOf("private fun reportFeatureHealthAsync()")
        val reportFnEnd = moduleSrc.indexOf("private inline fun installSafe(", reportFnStart)
        if (reportFnStart < 0 || reportFnEnd <= reportFnStart) {
            throw GradleException("Cannot locate reportFeatureHealthAsync() in BiliMiscModule.kt")
        }
        val reportFnSrc = moduleSrc.substring(reportFnStart, reportFnEnd)
        val checkedKeys = keyPattern.findAll(reportFnSrc).map { it.groupValues[1] }.toSet()

        val errors = mutableListOf<String>()

        val uiMissingFromRegistry = uiFeatureKeys - registeredKeys
        if (uiMissingFromRegistry.isNotEmpty()) {
            errors += "UI 中使用了 featureKey 但未加入 ALL_CHECKED_FEATURE_KEYS: ${uiMissingFromRegistry.sorted()}"
        }
        val registeredWithoutCheck = registeredKeys - checkedKeys
        if (registeredWithoutCheck.isNotEmpty()) {
            errors += "ALL_CHECKED_FEATURE_KEYS 中登记但 reportFeatureHealthAsync() 未检测: ${registeredWithoutCheck.sorted()}"
        }
        val checkedNotInRegistry = checkedKeys - registeredKeys
        if (checkedNotInRegistry.isNotEmpty()) {
            errors += "reportFeatureHealthAsync() 已检测但未计入 ALL_CHECKED_FEATURE_KEYS: ${checkedNotInRegistry.sorted()}"
        }

        // Check every HookEnv.hook(..., id = "...") in xposed/ is covered by hasHook / hasHookPrefix or infra allowlist
        val exactCheckedHooks = Regex("""hasHook\("([^"]+)"\)""")
            .findAll(reportFnSrc)
            .map { it.groupValues[1] }
            .toSet()
        val prefixCheckedHooks = Regex("""hasHookPrefix\("([^"]+)"\)""")
            .findAll(reportFnSrc)
            .map { it.groupValues[1] }
            .toSet()

        // Pure infrastructure / auxiliary hooks that are not standalone feature toggles
        val infraExactAllowlist = setOf(
            "bili_app_on_create",
            "free_copy_suppress_toast",
        )
        val infraPrefixAllowlist = setOf(
            "blrouter_module_settings_",
            "free_copy_suppress_bili_toast_",
        )

        val hookCallPattern = Regex("""HookEnv\.hook\([^)]*id\s*=\s*"([^"]+)"\)""")
        val uncoveredHooks = mutableListOf<String>()
        xposedDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val content = file.readText(Charsets.UTF_8)
                hookCallPattern.findAll(content).forEach { m ->
                    val rawId = m.groupValues[1]
                    val staticPrefix = rawId.substringBefore('$')
                    val isCovered = rawId in exactCheckedHooks ||
                        rawId in infraExactAllowlist ||
                        prefixCheckedHooks.any { staticPrefix.startsWith(it) } ||
                        infraPrefixAllowlist.any { staticPrefix.startsWith(it) }
                    if (!isCovered) {
                        uncoveredHooks += "${file.name}: \"$rawId\""
                    }
                }
            }

        if (uncoveredHooks.isNotEmpty()) {
            errors += "以下新增 Hook 未纳入 reportFeatureHealthAsync() 健康检测（或基础设施白名单）:\n  - " +
                uncoveredHooks.sorted().joinToString("\n  - ")
        }

        if (errors.isNotEmpty()) {
            throw GradleException(
                "Hook 健康检测覆盖校验失败:\n" + errors.joinToString("\n"),
            )
        }
        logger.lifecycle(
            "verifyHookHealthCoverage: OK (${registeredKeys.size} features, all xposed HookEnv.hook IDs covered)",
        )
    }
}

tasks.configureEach {
    if (name == "preBuild") {
        dependsOn(verifyHookHealthCoverage)
    }
}
