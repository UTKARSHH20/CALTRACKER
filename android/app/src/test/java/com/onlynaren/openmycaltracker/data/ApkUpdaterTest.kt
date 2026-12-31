package com.onlynaren.openmycaltracker.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The update prompt's own rule, kept out of the network code so it can be tested: an asset is
 * newer than the installed build when its upload time is past the install time by more than the
 * minute of slack the workflow needs between uploading and the phone recording the install.
 */
class ApkUpdaterTest {

    @Test
    fun `a fresh asset on a phone with an older install is newer`() {
        val installed = 1_000_000L
        assertTrue(ApkUpdater.isNewer(installed + 61_000L, installed))
        assertTrue(ApkUpdater.isNewer(installed + 86_400_000L, installed))
    }

    @Test
    fun `the build already installed is not newer`() {
        val installed = 1_000_000L
        assertFalse(ApkUpdater.isNewer(installed, installed))
        assertFalse(ApkUpdater.isNewer(installed + 30_000L, installed))
        assertFalse(ApkUpdater.isNewer(installed - 60_000L, installed))
    }

    @Test
    fun `the file name is the one the workflow uploads`() {
        assertTrue(ApkUpdater.UPDATE_FILE_NAME.endsWith(".apk"))
        assertTrue(ApkUpdater.APK_MIME == "application/vnd.android.package-archive")
    }
}
