package com.onlynaren.openmycaltracker.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The rule that turns a Health Connect writer into something a screen may show. The case that
 * matters is the opaque one: Health Connect can report a writer id that is not a package name at
 * all, and a raw identifier once reached the activity card because the fallback printed whatever
 * it was given.
 */
class HealthSourceLabelTest {

    @Test
    fun installedAppUsesItsOwnName() {
        val label = HealthConnectManager.sourceLabel("com.example.tracker") { "My Tracker" }
        assertEquals("My Tracker", label)
    }

    @Test
    fun packageNameWithNoResolvableLabelIsShownAsThePackage() {
        val label = HealthConnectManager.sourceLabel("com.example.tracker") { null }
        assertEquals("com.example.tracker", label)
    }

    @Test
    fun googleHealthIsTheFitbitPackage() {
        assertEquals("Google Health", HealthConnectManager.sourceLabel("com.fitbit.FitbitMobile") { null })
    }

    @Test
    fun googleFitKeepsItsOwnName() {
        assertEquals("Google Fit", HealthConnectManager.sourceLabel("com.google.android.apps.fitness") { null })
    }

    @Test
    fun thePhonesOwnSourceIsNamedNotPrinted() {
        val device = "com.android.healthconnect.phone.j79798131853239cda344bff29237e768"
        assertEquals("Your phone", HealthConnectManager.sourceLabel(device) { null })
    }

    @Test
    fun opaqueWriterIdBecomesUnknownSource() {
        val opaque = "J79798131853239cda344bff29237e768"
        assertEquals(33, opaque.length)
        assertEquals("unknown source", HealthConnectManager.sourceLabel(opaque) { null })
    }

    @Test
    fun blankBecomesUnknownSource() {
        assertEquals("unknown source", HealthConnectManager.sourceLabel("   ") { "anything" })
    }

    @Test
    fun aResolverThatThrowsDoesNotPrintTheRawValue() {
        val label = HealthConnectManager.sourceLabel("J79798131853239cda344bff29237e768") {
            throw IllegalStateException("package not found")
        }
        assertEquals("unknown source", label)
    }

    @Test
    fun aBlankResolvedNameFallsThroughToThePackage() {
        assertEquals("com.example.tracker", HealthConnectManager.sourceLabel("com.example.tracker") { "  " })
    }
}
