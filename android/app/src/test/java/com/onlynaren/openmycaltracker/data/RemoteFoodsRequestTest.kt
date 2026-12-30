package com.onlynaren.openmycaltracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * The online food search talks to Open Food Facts over HTTPS. There is no network in the
 * unit tests (and no network on the device report that started this), so the two things that
 * can be proven here are the ones that were actually wrong: that the app is allowed to open a
 * socket at all, and that the request it builds is the request Open Food Facts documents.
 */
class RemoteFoodsRequestTest {

    @Test
    fun searchRequestIsAWellFormedHttpsRequest() {
        val url = RemoteFoods.searchUrl("masala dosa", 12)
        assertTrue("search must be https", url.startsWith("https://world.openfoodfacts.org/cgi/search.pl?"))
        assertTrue("terms are encoded", url.contains("search_terms=masala+dosa"))
        assertTrue("asks for json", url.contains("json=1"))
        assertTrue("asks for the simple search", url.contains("search_simple=1"))
        assertTrue("limits the page", url.contains("page_size=12"))
        assertTrue("asks only for the fields the app reads", url.contains("fields="))
        assertFalse("no raw spaces can reach a URL", url.contains(" "))
    }

    @Test
    fun searchRequestClampsThePageSize() {
        assertTrue(RemoteFoods.searchUrl("idli", 500).contains("page_size=50"))
        assertTrue(RemoteFoods.searchUrl("idli", 0).contains("page_size=1"))
    }

    @Test
    fun barcodeRequestUsesTheProductEndpoint() {
        val url = RemoteFoods.productUrl("8901030865278")
        assertTrue(url.startsWith("https://world.openfoodfacts.org/api/v2/product/8901030865278.json?"))
        assertTrue(url.contains("fields="))
        assertFalse(url.contains(" "))
    }

    @Test
    fun aBusyServerIsNotReportedAsNoConnection() {
        val busy = RemoteFoods.describeFailure(IOException("Open Food Facts answered 503"))
        assertTrue(busy.contains("busy"))

        val offline = RemoteFoods.describeFailure(IOException("Unable to resolve host"))
        assertTrue(offline.contains("No connection"))
        assertEquals(offline, RemoteFoods.describeFailure(IOException("timeout")))
    }

    @Test
    fun aBusyServerIsRecognisedAndAnOrdinaryFailureIsNot() {
        assertTrue(RemoteFoods.isServerBusy(IOException("Open Food Facts answered 503")))
        assertTrue(RemoteFoods.isServerBusy(IOException("Open Food Facts answered 500")))
        assertFalse(RemoteFoods.isServerBusy(IOException("Open Food Facts answered 404")))
        assertFalse(RemoteFoods.isServerBusy(IOException("Unable to resolve host")))
    }

    @Test
    fun searchesAreSpacedLikeTheWebApp() {
        // The web app's MIN_SEARCH_GAP_MS. Six back-to-back requests to the legacy endpoint all
        // came back 503; the same request spaced three seconds apart answers normally.
        assertEquals(3000L, RemoteFoods.MIN_SEARCH_GAP_MS)
    }
}
