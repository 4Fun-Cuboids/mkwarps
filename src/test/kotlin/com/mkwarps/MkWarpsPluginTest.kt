package com.mkwarps

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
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
    fun nextDefaultWarpNameUsesBaseFirstAndNumbersCollisions() {
        val owner = UUID.randomUUID()
        val loc = WarpLocation("world", 0.0, 64.0, 0.0)

        assertEquals("Warp gracza Maciek", nextDefaultWarpName("Maciek", emptyList()))
        assertEquals(
            "Maciek's warp",
            nextDefaultWarpName("Maciek", emptyList(), "<player>'s warp", "<player>'s warp <number>"),
        )

        val warps = listOf(
            PlayerWarp(UUID.randomUUID(), "&aWarp gracza Maciek", "d", Material.LODESTONE, loc, owner),
            PlayerWarp(UUID.randomUUID(), "warp gracza maciek 2", "d", Material.LODESTONE, loc, owner),
        )
        assertEquals("Warp gracza Maciek 3", nextDefaultWarpName("Maciek", warps))
        assertEquals("Warp gracza Ania", nextDefaultWarpName("Ania", warps))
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
        assertEquals(25, page0.totalMatches)

        val pageLast = filterAndPage(warps, ownerFilter = null, searchTerm = null, page = 5, pageSize = 21)
        assertEquals(4, pageLast.items.size)
        assertEquals(1, pageLast.page)

        val own = filterAndPage(warps, ownerFilter = ownerA, searchTerm = "sklep", page = 0, pageSize = 21)
        assertEquals(5, own.items.size)
        assertEquals(5, own.totalMatches)
        assertTrue(own.items.all { it.ownerId == ownerA })

        val empty = filterAndPage(warps, ownerFilter = null, searchTerm = "brak", page = 3, pageSize = 21)
        assertTrue(empty.items.isEmpty())
        assertEquals(1, empty.totalPages)
        assertEquals(0, empty.page)
        assertEquals(0, empty.totalMatches)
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
    fun configRoundTripsBlockPosDotsColorsAndLegacyFormat() {
        val yaml = YamlConfiguration()
        val id = UUID.randomUUID()
        val ownerId = UUID.randomUUID()
        val warp = PlayerWarp(
            id = id,
            name = "&bSklep.v2 Żółć",
            description = "&7Tanio &ai szybko!",
            symbol = Material.LODESTONE,
            location = WarpLocation("world_nether", 123.5, 65.0, -45.5, 90.5f, 0f),
            ownerId = ownerId,
            blockPos = WarpBlockPos("world_nether", 123, 64, -46),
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
        assertNull(loadedLegacy.blockPos)
    }

    @Test
    fun messagesAndHelpLinesRenderPolishTranslationsAndPermissions() {
        val stream = checkNotNull(javaClass.classLoader.getResourceAsStream("messages.yml"))
        val yaml = stream.bufferedReader(Charsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        val plain = PlainTextComponentSerializer.plainText()

        fun firstClickEvent(c: Component): ClickEvent<*>? =
            c.clickEvent() ?: c.children().firstNotNullOfOrNull(::firstClickEvent)

        fun collectHovers(c: Component): List<String> {
            val here = (c.hoverEvent()?.value() as? Component)?.let { listOf(plain.serialize(it)) } ?: emptyList()
            return here + c.children().flatMap(::collectHovers)
        }

        fun hasDarkGrayStrikethrough(
            c: Component,
            inheritedDarkGray: Boolean = false,
            inheritedStrike: Boolean = false,
        ): Boolean {
            val darkGray = c.color()?.let { it == NamedTextColor.DARK_GRAY } ?: inheritedDarkGray
            val strike = when (c.decoration(TextDecoration.STRIKETHROUGH)) {
                TextDecoration.State.TRUE -> true
                TextDecoration.State.FALSE -> false
                TextDecoration.State.NOT_SET -> inheritedStrike
            }
            return (darkGray && strike) || c.children().any { hasDarkGrayStrikethrough(it, darkGray, strike) }
        }

        val blockName = renderTemplate(yaml.getString("warp-block-name")!!, yaml.getString("prefix")!!)
        assertEquals("Zakrzywiacz czasoprzestrzeni", plain.serialize(blockName))
        assertEquals("Warp gracza <player>", yaml.getString("default-warp-name"))
        assertEquals("Warp gracza <player> <number>", yaml.getString("default-warp-name-numbered"))

        val playerLines = buildHelpLines(yaml, "1.0.0", isAdmin = false)
        assertEquals(5, playerLines.size)
        assertEquals("Warpy | MkWarps v1.0.0", plain.serialize(playerLines[0]))
        assertTrue(hasDarkGrayStrikethrough(playerLines[1]))

        val pwarpClick = firstClickEvent(playerLines[2])
        assertEquals(ClickEvent.Action.RUN_COMMAND, pwarpClick?.action())
        assertEquals("/pwarp", (pwarpClick?.payload() as? ClickEvent.Payload.Text)?.value())
        assertTrue(collectHovers(playerLines[2]).isNotEmpty())

        assertTrue(plain.serialize(playerLines[3]).contains("/wtp <nazwa>"))
        val wtpClick = firstClickEvent(playerLines[3])
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, wtpClick?.action())
        assertEquals("/wtp ", (wtpClick?.payload() as? ClickEvent.Payload.Text)?.value())
        assertTrue(collectHovers(playerLines[3]).joinToString("\n").contains("/przenies"))

        assertTrue(plain.serialize(playerLines[4]).contains("Zakrzywiacz czasoprzestrzeni"))
        assertTrue(collectHovers(playerLines[4]).joinToString("\n").contains("Szmaragd"))
        assertFalse(playerLines.any { plain.serialize(it).contains("🔒") })

        val adminLines = buildHelpLines(yaml, "1.0.0", isAdmin = true)
        assertEquals(7, adminLines.size)
        assertTrue(plain.serialize(adminLines[5]).contains("🔒"))
        assertTrue(plain.serialize(adminLines[5]).contains("/mkwarps give [gracz] [ilość]"))
        val giveClick = firstClickEvent(adminLines[5])
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, giveClick?.action())
        assertEquals("/mkwarps give ", (giveClick?.payload() as? ClickEvent.Payload.Text)?.value())
        assertTrue(collectHovers(adminLines[5]).joinToString("\n").contains("mkwarps.admin"))
        assertTrue(plain.serialize(adminLines[6]).contains("🔒"))
        assertTrue(collectHovers(adminLines[6]).joinToString("\n").contains("mkwarps.admin"))

        val userYaml = YamlConfiguration().apply { setDefaults(yaml) }
        val fallbackLines = buildHelpLines(userYaml, "1.0.0", isAdmin = false)
        assertEquals("Warpy | MkWarps v1.0.0", plain.serialize(fallbackLines[0]))
    }
}
