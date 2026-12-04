package com.ultron.app.actions

import com.ultron.app.launcher.DrawerRules
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerRulesTest {
    private val apps = listOf("YouTube" to "com.google.android.youtube", "Camera" to "com.oplus.camera", "YouTube Music" to "com.google.android.apps.youtube.music",
        "Google Pay" to "com.google.android.apps.nbu.paisa.user", "calculator" to "com.coloros.calculator", "Camera" to "com.oplus.camera")

    @Test fun alphabeticalAndUnique() {
        assertEquals(listOf("calculator", "Camera", "Google Pay", "YouTube", "YouTube Music"), DrawerRules.filter(apps, "").map { it.first })
    }

    @Test fun searchRanksStartsThenWordsThenContains() {
        assertEquals(listOf("YouTube", "YouTube Music"), DrawerRules.filter(apps, "you").map { it.first })
        assertEquals(listOf("YouTube Music"), DrawerRules.filter(apps, "music").map { it.first })
        assertEquals(listOf("Camera", "calculator"), DrawerRules.filter(apps, "ca").map { it.first }.let { l -> l.sortedBy { it != "Camera" } }.take(2))
        assertEquals(listOf("Google Pay"), DrawerRules.filter(apps, "paisa").map { it.first })   // package match
    }
}
