package io.github.bbasinsk.http.openapi

import kotlin.test.Test
import kotlin.test.assertTrue

class OpenapiDocsTest {

    @Test
    fun `every library a docs page loads names an exact version`() {
        val pages = listOf(swaggerHtml("/openapi.json"), redocHtml("/openapi.json"), stoplightHtml("/openapi.json"))

        for (page in pages) {
            val libraries = Regex("""https://[^"]+""").findAll(page).map { it.value }.toList()
            assertTrue(libraries.isNotEmpty(), page)
            assertTrue(libraries.all { Regex("""@\d+\.\d+\.\d+/""").containsMatchIn(it) }, libraries.toString())
        }
    }
}
