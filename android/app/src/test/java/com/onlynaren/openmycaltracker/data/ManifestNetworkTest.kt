package com.onlynaren.openmycaltracker.data

import android.Manifest
import android.content.pm.PackageManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The device reported "No connection to Open Food Facts" on working wifi. The permission was
 * in the manifest all along, so this test pins that down: if a later manifest edit drops it,
 * the build fails here instead of on his phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManifestNetworkTest {

    private fun requestedPermissions(): List<String> {
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        return info.requestedPermissions?.toList() ?: emptyList()
    }

    @Test
    fun manifestDeclaresInternet() {
        assertTrue(
            "INTERNET must be in the merged manifest or every online lookup fails on the device",
            requestedPermissions().contains(Manifest.permission.INTERNET)
        )
    }

    @Test
    fun manifestDeclaresTheCameraItUses() {
        assertTrue(requestedPermissions().contains(Manifest.permission.CAMERA))
    }

    @Test
    fun everyRemoteEndpointIsHttps() {
        // targetSdk 35 blocks cleartext by default, so an http:// endpoint would fail on the
        // device and pass every local test. This keeps the two in step.
        listOf(
            RemoteFoods.searchUrl("idli"),
            RemoteFoods.productUrl("8901030865278")
        ).forEach { url ->
            assertTrue("not https: $url", url.startsWith("https://"))
        }
    }
}
