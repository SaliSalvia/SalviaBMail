package ir.salisec.autosender.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** You.com Search API endpoint migration (the retired host broke "all APIs" in 3.0.x). */
class YouEndpointMigrationTest {

    @Test
    fun defaultIsTheLiveEndpoint() {
        assertEquals("https://api.ydc-index.io/search", YOU_SEARCH_ENDPOINT)
    }

    @Test
    fun retiredHostsAreMigratedToTheLiveEndpoint() {
        assertEquals(YOU_SEARCH_ENDPOINT, migrateYouEndpointValue("https://ydc-index.io/v1/search"))
        assertEquals(YOU_SEARCH_ENDPOINT, migrateYouEndpointValue("https://api.ydc-index.io/v1/search"))
        assertEquals(YOU_SEARCH_ENDPOINT, migrateYouEndpointValue("https://api.you.com/api/search"))
        assertEquals(YOU_SEARCH_ENDPOINT, migrateYouEndpointValue("https://api.youdotcom.ai/search"))
        // bare host without scheme
        assertEquals(YOU_SEARCH_ENDPOINT, migrateYouEndpointValue("ydc-index.io/v1/search"))
    }

    @Test
    fun blankFallsBackToDefaultAndCustomEndpointsArePreserved() {
        assertEquals(YOU_SEARCH_ENDPOINT, migrateYouEndpointValue(null))
        assertEquals(YOU_SEARCH_ENDPOINT, migrateYouEndpointValue("   "))
        assertEquals(
            "https://my-proxy.example.com/search",
            migrateYouEndpointValue("https://my-proxy.example.com/search")
        )
    }
}
