package io.github.magisk317.smscode

import java.io.File

// Shared resolver for the source-reading contract tests in this module.
// Unit tests run with the module directory as the working directory, so each
// contract test used to carry its own private copy of this lookup. The
// repository root is located once by walking up to the settings script and
// every path resolves from there, which also keeps the tests runnable from an
// IDE that starts them from the repository root.

internal fun projectFile(relativePath: String): File =
    projectRoot.resolve(relativePath).also {
        require(it.isFile) { "Cannot resolve file: $relativePath" }
    }

/** Resolves a path without requiring it to exist; callers assert existence. */
internal fun projectPath(relativePath: String): File = projectRoot.resolve(relativePath)

private val projectRoot: File = generateSequence(File(".").canonicalFile) { it.parentFile }
    .firstOrNull { File(it, "settings.gradle.kts").isFile }
    ?: error("Cannot locate repository root from ${File(".").canonicalPath}")
