/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.androidx.build

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * What this fork publishes under. extended/COORDINATES.md holds the same table for people;
 * this holds it for the build, so the two cannot drift without a test saying so.
 */
@RunWith(JUnit4::class)
class JetBrainsPublicationTest {

    @Test
    fun everyPublishedGroupIsUnderTheForkPrefix() {
        for (path in JetBrainsPublication.projectPathToComponent.keys) {
            val group = JetBrainsPublication.mavenGroupFor(path)
            assertTrue(
                "$path is published as $group, which is not under org.thisisthepy.compose",
                group.startsWith("org.thisisthepy.compose."),
            )
        }
    }

    @Test
    fun composeGroupsKeepTheirNameUnderTheForkPrefix() {
        assertEquals("org.thisisthepy.compose.ui", JetBrainsPublication.mavenGroupFor(":compose:ui:ui"))
        assertEquals(
            "org.thisisthepy.compose.foundation",
            JetBrainsPublication.mavenGroupFor(":compose:foundation:foundation-layout"),
        )
        assertEquals(
            "org.thisisthepy.compose.material3.adaptive",
            JetBrainsPublication.mavenGroupFor(":compose:material3:adaptive:adaptive-layout"),
        )
        assertEquals(
            "org.thisisthepy.compose.desktop",
            JetBrainsPublication.mavenGroupFor(":compose:desktop:desktop"),
        )
    }

    @Test
    fun androidxLibrariesGoUnderTheForkAndroidxPrefix() {
        assertEquals(
            "org.thisisthepy.compose.androidx.navigation",
            JetBrainsPublication.mavenGroupFor(":navigation:navigation-compose"),
        )
        assertEquals(
            "org.thisisthepy.compose.androidx.navigation3",
            JetBrainsPublication.mavenGroupFor(":navigation3:navigation3-ui"),
        )
    }

    /**
     * What upstream stopped publishing (#3151, #3357) is not published here either: Google's
     * androidx artifacts of these cover every target this fork ships.
     */
    @Test
    fun theLibrariesUpstreamStoppedPublishingAreNotPublished() {
        for (path in listOf(
            ":annotation:annotation",
            ":collection:collection",
            ":lifecycle:lifecycle-runtime-compose",
            ":navigationevent:navigationevent-compose",
            ":savedstate:savedstate",
            ":window:window-core",
        )) {
            assertFalse("$path is published", JetBrainsPublication.shouldPublish(path))
        }
    }

    @Test
    fun everyPublishedGroupMapsBackToItsProject() {
        for (path in JetBrainsPublication.projectPathToComponent.keys) {
            val group = JetBrainsPublication.mavenGroupFor(path)
            val name = path.substringAfterLast(":")
            assertEquals(
                "$group:$name does not map back to $path",
                path,
                JetBrainsPublication.projectPathForCoordinates(group, name),
            )
        }
    }

    @Test
    fun jetBrainsCoordinatesStillMapToTheirProjects() {
        assertEquals(
            ":compose:ui:ui",
            JetBrainsPublication.projectPathForCoordinates("org.jetbrains.compose.ui", "ui"),
        )
        assertEquals(
            ":navigation:navigation-common",
            JetBrainsPublication.projectPathForCoordinates(
                "org.jetbrains.androidx.navigation",
                "navigation-common",
            ),
        )
    }

    @Test
    fun everyPublishedProjectHasAnUpstreamJetBrainsGroupThatMapsBack() {
        assertEquals(
            "org.jetbrains.compose.ui",
            JetBrainsPublication.jetBrainsUpstreamGroupFor(":compose:ui:ui"),
        )
        assertEquals(
            "org.jetbrains.androidx.navigation3",
            JetBrainsPublication.jetBrainsUpstreamGroupFor(":navigation3:navigation3-ui"),
        )
        for (path in JetBrainsPublication.projectPathToComponent.keys) {
            val upstreamGroup = JetBrainsPublication.jetBrainsUpstreamGroupFor(path)
            val name = path.substringAfterLast(":")
            assertTrue(
                "$upstreamGroup is not recognized as an upstream JetBrains group",
                JetBrainsPublication.isJetBrainsUpstreamGroup(upstreamGroup),
            )
            assertEquals(
                "$upstreamGroup:$name does not map back to $path",
                path,
                JetBrainsPublication.projectPathForCoordinates(upstreamGroup, name),
            )
        }
        assertFalse(JetBrainsPublication.isJetBrainsUpstreamGroup("org.thisisthepy.compose.ui"))
        assertFalse(JetBrainsPublication.isJetBrainsUpstreamGroup("androidx.compose.ui"))
    }

    /**
     * The Android variant of every published module points at the androidx artifact: the group
     * its build-fork.gradle names in `redirect(...)`. One that names another group points the
     * Android variant at an artifact of another library.
     */
    @Test
    fun everyPublishedModuleRedirectsToItsAndroidxGroup() {
        val root = repositoryRoot()
        val redirect = Regex("""redirect\("([^"]+)"\)""")
        for (path in JetBrainsPublication.projectPathToComponent.keys) {
            val buildFile = File(root, path.removePrefix(":").replace(":", "/") + "/build-fork.gradle")
            if (!buildFile.isFile) continue
            val named = redirect.find(buildFile.readText())?.groupValues?.get(1) ?: continue
            val expected = "androidx." + path.removePrefix(":").substringBeforeLast(":").replace(":", ".")
            assertTrue(
                "${buildFile.relativeTo(root)} redirects to $named, not under $expected",
                expected == named || expected.startsWith("$named."),
            )
        }
    }

    private fun repositoryRoot(): File {
        var directory: File? = File("").absoluteFile
        while (directory != null) {
            if (File(directory, "settings-fork.gradle").isFile && File(directory, "buildSrc-fork").isDirectory) {
                return directory
            }
            directory = directory.parentFile
        }
        error("the tests did not run inside a checkout of this repository")
    }
}
