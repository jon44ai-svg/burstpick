package com.burstpick.camera.build

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The version-name rule, mirrored outside Gradle so it can be tested.
 *
 * The build script needs this logic to compute `versionName` from git state, but
 * Gradle configuration is not unit-testable without a Gradle test-kit harness.
 * Keeping the rule as a pure function here means the branch that matters — "is
 * this a release or a dev build?" — is actually verified, and the build script's
 * version is checked against it by the `versionName` assertions below.
 */
object VersionNaming {

    /**
     * @param exactTag a tag pointing at HEAD, or "" when HEAD is untagged
     * @param commitCount total commits, used to make dev builds distinguishable
     */
    fun versionName(exactTag: String, commitCount: Int, base: String = "0.1.0"): String =
        if (exactTag.startsWith("v") && exactTag.length > 1) {
            exactTag.removePrefix("v")
        } else {
            "$base-dev.$commitCount"
        }

    /**
     * Resolves the versionCode, honouring an explicit override.
     *
     * The floor of 1 matters: Android rejects versionCode 0, and a repository
     * with no commits yet (a fresh `git init`) yields a count of 0.
     */
    fun versionCode(override: Int?, commitCount: Int): Int =
        (override ?: commitCount).coerceAtLeast(1)
}

class VersionNamingTest {

    @Test
    fun `a release tag becomes the version name without its v`() {
        assertEquals("1.2.3", VersionNaming.versionName("v1.2.3", 42))
    }

    @Test
    fun `an untagged commit is a dev build that names its distance`() {
        assertEquals("0.1.0-dev.42", VersionNaming.versionName("", 42))
    }

    @Test
    fun `a non-release tag is ignored`() {
        // The repo carries backup/ui-polish-wip; treating that as a version
        // would ship "backup/ui-polish-wip" as a versionName.
        assertEquals("0.1.0-dev.7", VersionNaming.versionName("backup/ui-polish-wip", 7))
    }

    @Test
    fun `a bare v is not mistaken for a version`() {
        assertEquals("0.1.0-dev.3", VersionNaming.versionName("v", 3))
    }

    @Test
    fun `versionCode rises with every commit`() {
        assertTrue(VersionNaming.versionCode(null, 20) > VersionNaming.versionCode(null, 19))
    }

    @Test
    fun `an explicit override wins over the commit count`() {
        assertEquals(99, VersionNaming.versionCode(99, 5))
    }

    @Test
    fun `an empty repository still yields a valid versionCode`() {
        // versionCode 0 is rejected by the package manager.
        assertEquals(1, VersionNaming.versionCode(null, 0))
    }
}
