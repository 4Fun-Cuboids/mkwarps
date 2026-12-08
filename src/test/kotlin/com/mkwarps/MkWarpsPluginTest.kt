package com.mkwarps

import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class MkWarpsPluginTest {

    private val testValidSymbol: (Material) -> Boolean = { mat ->
        mat != Material.AIR && mat != Material.CAVE_AIR && mat != Material.VOID_AIR && mat != Material.WATER
    }

    @Test
    fun colorStrippingHandlesLegacyHexAndPolish() {
        assertEquals("Sklep Żabka", stripColorCodes("&a&lSklep &eŻabka"))
        assertEquals("Baza Dom", stripColorCodes("&#38bdf8Baza &7Dom"))
        assertEquals("", stripColorCodes("&c&l"))
    }

    @Test
    fun warpNameValidationEnforcesLengthAndUniqueness() {
        val id1 = UUID.randomUUID()
        val existing = listOf(
            PlayerWarp(id1, "&aSklep", "Opis", Material.EMERALD, WarpLocation("world", 0.0, 64.0, 0.0), UUID.randomUUID()),
        )

        assertEquals(NameValidation.INVALID_LENGTH, validateWarpName("ab", existing))
        assertEquals(NameValidation.INVALID_LENGTH, validateWarpName("&a&l", existing))
        assertEquals(NameValidation.INVALID_LENGTH, validateWarpName("a".repeat(17), existing))
        assertEquals(NameValidation.DUPLICATE, validateWarpName("&eSKLEP", existing))
        assertEquals(NameValidation.VALID, validateWarpName("&eSKLEP", existing, id1))
        assertEquals(NameValidation.VALID, validateWarpName("&bNowy Warp!", existing))
    }

    @Test
    fun descriptionValidationChecksPlainLength() {
        assertFalse(validateWarpDescription("ab"))
        assertFalse(validateWarpDescription("&a&lxy"))
        assertTrue(validateWarpDescription("&aKrótki opis"))
        assertTrue(validateWarpDescription("x".repeat(40)))
        assertFalse(validateWarpDescription("x".repeat(41)))
    }

    @Test
    fun nextDefaultWarpNameSkipsTakenNumbers() {
        val owner = UUID.randomUUID()
        val loc = WarpLocation("world", 0.0, 64.0, 0.0)
        val warps = listOf(
            PlayerWarp(UUID.randomUUID(), "&aWarp gracza Maciek #1", "d", Material.COMPASS, loc, owner),
            PlayerWarp(UUID.randomUUID(), "warp gracza maciek #2", "d", Material.COMPASS, loc, owner),
        )
        assertEquals("Warp gracza Maciek #3", nextDefaultWarpName("Maciek", warps))
        assertEquals("Warp gracza Ania #1", nextDefaultWarpName("Ania", warps))
    }

    @Test
    fun filteringAndPaginationClampOutOfBounds() {
        val ownerA = UUID.randomUUID()
        val ownerB = UUID.randomUUID()
        val loc = WarpLocation("world", 0.0, 64.0, 0.0)
        val warps = (1..25).map { i ->
            PlayerWarp(
                id = UUID.randomUUID(),
                name = if (i % 2 == 0) "&bWarp $i" else "Sklep $i",
                description = "Opis $i",
                symbol = Material.COMPASS,
                location = loc,
                ownerId = if (i <= 10) ownerA else ownerB,
            )
        }

        val page0 = filterAndPage(warps, ownerFilter = null, searchTerm = null, page = 0, pageSize = 21)
        assertEquals(21, page0.items.size)
        assertEquals(0, page0.page)
        assertEquals(2, page0.totalPages)

        val pageLast = filterAndPage(warps, ownerFilter = null, searchTerm = null, page = 5, pageSize = 21)
        assertEquals(4, pageLast.items.size)
        assertEquals(1, pageLast.page)

        val own = filterAndPage(warps, ownerFilter = ownerA, searchTerm = "sklep", page = 0, pageSize = 21)
        assertEquals(5, own.items.size)
        assertTrue(own.items.all { it.ownerId == ownerA })

        val empty = filterAndPage(warps, ownerFilter = null, searchTerm = "brak", page = 3, pageSize = 21)
        assertTrue(empty.items.isEmpty())
        assertEquals(1, empty.totalPages)
        assertEquals(0, empty.page)
    }

    @Test
    fun findWarpByNameIgnoresColorAndCase() {
        val loc = WarpLocation("world", 0.0, 64.0, 0.0)
        val target = PlayerWarp(UUID.randomUUID(), "&aMój &fSklep", "d", Material.EMERALD, loc, UUID.randomUUID())
        assertEquals(target.id, findWarpByName(listOf(target), "  mój sklep ")?.id)
        assertNull(findWarpByName(listOf(target), "   "))
    }

    @Test
    fun symbolParsingAndSanitizationHandleInvalidInputs() {
        assertEquals(Material.DIAMOND, parseSymbol("diamond", testValidSymbol))
        assertEquals(Material.EMERALD_BLOCK, parseSymbol("minecraft:emerald block", testValidSymbol))
        assertNull(parseSymbol("air", testValidSymbol))
        assertNull(parseSymbol("water", testValidSymbol))
        assertNull(parseSymbol("   ", testValidSymbol))
        assertNull(parseSymbol("nie_ma_takiego", testValidSymbol))

        assertEquals(Material.COMPASS, sanitizeSymbol(null, testValidSymbol))
        assertEquals(Material.COMPASS, sanitizeSymbol(Material.AIR, testValidSymbol))
        assertEquals(Material.BEACON, sanitizeSymbol(Material.BEACON, testValidSymbol))
    }

    @Test
    fun configRoundTripsDotsColorsOrientationAndLegacyNaWarpyFormat() {
        val yaml = YamlConfiguration()
        val id = UUID.randomUUID()
        val ownerId = UUID.randomUUID()
        val warp = PlayerWarp(
            id = id,
            name = "&bSklep.v2 Żółć",
            description = "&7Tanio &ai szybko!",
            symbol = Material.EMERALD,
            location = WarpLocation("world_nether", 123.5, 64.25, -45.75, 90.5f, -15.25f),
            ownerId = ownerId,
        )

        saveWarpsToConfig(yaml, listOf(warp))
        val reloaded = loadWarpsFromConfig(yaml, testValidSymbol)
        assertEquals(1, reloaded.size)
        assertEquals(warp, reloaded.single())

        val legacy = YamlConfiguration().apply {
            set("warps.Baza.description", "Moja baza")
            set("warps.Baza.symbol", "DIAMOND_BLOCK")
            set("warps.Baza.owner", ownerId.toString())
            set("warps.Baza.location.world", "world")
            set("warps.Baza.location.x", 10.0)
            set("warps.Baza.location.y", 70.0)
            set("warps.Baza.location.z", -20.0)
        }
        val migrated = loadWarpsFromConfig(legacy, testValidSymbol)
        assertEquals(1, migrated.size)
        val loadedLegacy = migrated.single()
        assertNotNull(loadedLegacy.id)
        assertEquals("Baza", loadedLegacy.name)
        assertEquals(Material.DIAMOND_BLOCK, loadedLegacy.symbol)
        assertEquals(-20.0, loadedLegacy.location.z)
    }
}
