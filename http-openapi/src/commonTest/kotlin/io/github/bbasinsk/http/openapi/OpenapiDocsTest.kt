package io.github.bbasinsk.http.openapi

import kotlin.test.Test
import kotlin.test.assertContains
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

    @Test
    fun `every docs page puts the spec path in an escaped attribute`() {
        val specPath = "/openapi.json?a=1&b='2'"
        val escaped = "/openapi.json?a=1&amp;b=&#39;2&#39;"

        assertContains(swaggerHtml(specPath), "data-spec-url=\"$escaped\"")
        assertContains(redocHtml(specPath), "spec-url='$escaped'")
        assertContains(stoplightHtml(specPath), "apiDescriptionUrl=\"$escaped\"")
    }
}
