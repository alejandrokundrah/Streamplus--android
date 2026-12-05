package com.nuvio.app.features.addons

import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultAddonsTest {
    @Test
    fun `a new profile gets the default addons in order`() {
        assertEquals(DefaultAddonManifestUrls, initialAddonUrls(emptyList(), hasSavedList = false))
    }

    @Test
    fun `removed addons stay removed`() {
        assertEquals(emptyList(), initialAddonUrls(emptyList(), hasSavedList = true))
    }

    @Test
    fun `an existing list is left alone`() {
        val saved = listOf("https://example.com/manifest.json")
        assertEquals(saved, initialAddonUrls(saved, hasSavedList = true))
    }
}
