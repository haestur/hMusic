package com.haudio.navigation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MainTabTest {

    @Test
    fun `navigation bar defines four expected primary tabs in order`() {
        val routes = MainTab.entries.map { it.route }

        assertEquals(
            listOf("library", "folders", "playlists", "sources"),
            routes,
        )
    }
}
