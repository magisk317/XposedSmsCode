import org.gradle.api.initialization.resolve.RepositoriesMode

// Artifact-first Wave 0 (canonical/ci-release/artifact-first-kit-rollout-2026-12.md):
// the magisk.* convention plugins resolve as artifacts from the magisk-build-logic
// project's GitLab Maven package registry (public project; anonymous reads need no
// credentials). Escape hatch for kit-side development: -PbuildLogicSource=true
// restores the composite build over a manual clone of shared/magisk-build-logic
// placed at build-logic/ (the gitlink itself retired with Wave 0); -PbuildLogicVersion pins
// a different artifact version for smoke tests.
pluginManagement {
    // Read inside the block on purpose: pluginManagement is evaluated before the
    // rest of the settings script, so script-level vals are out of scope here.
    val buildLogicSource = providers.gradleProperty("buildLogicSource").orNull?.toBoolean() == true
    val buildLogicVersion = providers.gradleProperty("buildLogicVersion").getOrElse("1.0.0")
    if (buildLogicSource) {
        includeBuild("build-logic")
    } else {
        repositories {
            // GitLab Maven package registry of magisk3171/shared/magisk-build-logic.
            maven("https://gitlab.com/api/v4/projects/83955125/packages/maven")
        }
        resolutionStrategy {
            eachPlugin {
                if (requested.id.id.startsWith("magisk.")) {
                    useVersion(buildLogicVersion)
                }
            }
        }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") {
            name = "JitPack"
            content {
                includeGroupByRegex("com\\.github\\..*")
            }
        }
    }
}

include(
    ":app",
    ":hook",
    ":runtime",
    ":presentation",
    ":smscode-core:hook",
    ":smscode-core:domain",
    ":smscode-core:runtime",
    ":smscode-core:contract",
    ":smscode-core:rule",
    ":smscode-core:verification",
    ":smscode-core:verification-runtime",
    ":smscode-core:db",
    ":magisk-ui-kit",
    ":magisk-ui-kit:billing",
    ":magisk-ui-kit:governance",
    ":magisk-ui-kit:backup",
    ":magisk-xposed-kit",
    ":magisk-xposed-kit:contract",
    ":magisk-xposed-kit:logging",
    ":magisk-xposed-kit:diagnostics",
    ":magisk-xposed-kit:capability",
    ":magisk-xposed-kit:runtime",
    ":magisk-xposed-kit:permission",
    ":magisk-xposed-kit:service",
    ":magisk-xposed-kit:backup",
    ":magisk-xposed-kit:backup-webdav",
    ":magisk-xposed-kit:install",
)

project(":smscode-core:hook").projectDir = file("smscode/core/hook")
project(":smscode-core:domain").projectDir = file("smscode/core/domain")
project(":smscode-core:runtime").projectDir = file("smscode/core/runtime")
project(":smscode-core:contract").projectDir = file("smscode/core/contract")
project(":smscode-core:rule").projectDir = file("smscode/core/rule")
project(":smscode-core:verification").projectDir = file("smscode/core/verification")
project(":smscode-core:verification-runtime").projectDir = file("smscode/core/verification-runtime")
project(":smscode-core:db").projectDir = file("smscode/core/db")
project(":smscode-core").projectDir = file("smscode/core")
project(":magisk-xposed-kit:contract").projectDir = file("magisk-xposed-kit/contract")
project(":magisk-xposed-kit:logging").projectDir = file("magisk-xposed-kit/logging")
project(":magisk-xposed-kit:diagnostics").projectDir = file("magisk-xposed-kit/diagnostics")
project(":magisk-xposed-kit:capability").projectDir = file("magisk-xposed-kit/capability")
project(":magisk-xposed-kit:runtime").projectDir = file("magisk-xposed-kit/runtime")
project(":magisk-xposed-kit:permission").projectDir = file("magisk-xposed-kit/permission")
project(":magisk-xposed-kit:service").projectDir = file("magisk-xposed-kit/service")
project(":magisk-xposed-kit:backup").projectDir = file("magisk-xposed-kit/backup")
project(":magisk-xposed-kit:backup-webdav").projectDir = file("magisk-xposed-kit/backup-webdav")
project(":magisk-xposed-kit:install").projectDir = file("magisk-xposed-kit/install")
project(":magisk-ui-kit:billing").projectDir = file("magisk-ui-kit/billing")
project(":magisk-ui-kit:governance").projectDir = file("magisk-ui-kit/governance")
project(":magisk-ui-kit:backup").projectDir = file("magisk-ui-kit/backup")
