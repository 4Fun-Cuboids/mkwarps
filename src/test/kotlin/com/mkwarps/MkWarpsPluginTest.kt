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
        assertEquals(NameValidation.VALID, validateWarpName("a".repeat(32), existing))
        assertEquals(NameValidation.VALID, validateWarpName("&a" + "a".repeat(32), existing))
        assertEquals(NameValidation.INVALID_LENGTH, validateWarpName("a".repeat(33), existing))
        assertEquals(NameValidation.DUPLICATE, validateWarpName("&eSKLEP", existing))
        assertEquals(NameValidation.VALID, validateWarpName("&eSKLEP", existing, id1))
        assertEquals(NameValidation.VALID, validateWarpName("&bNowy Warp!", existing))

        assertEquals(NameValidation.INVALID_LENGTH, validateWarpName("abcd", existing, lengthRange = 5..10))
        assertEquals(NameValidation.VALID, validateWarpName("abcde", existing, lengthRange = 5..10))
        assertEquals(NameValidation.VALID, validateWarpName("a".repeat(10), existing, lengthRange = 5..10))
        assertEquals(NameValidation.INVALID_LENGTH, validateWarpName("a".repeat(11), existing, lengthRange = 5..10))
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
    fun sanitizeSymbolFallsBackToCompassForInvalidMaterials() {
        assertEquals(Material.COMPASS, sanitizeSymbol(null, testValidSymbol))
        assertEquals(Material.COMPASS, sanitizeSymbol(Material.AIR, testValidSymbol))
        assertEquals(Material.BEACON, sanitizeSymbol(Material.BEACON, testValidSymbol))
    }

    @Test
    fun configRoundTripsBlockPosSymbolItemDotsColorsAndLegacyFormat() {
        class StubItem(private val mat: Material) : org.bukkit.inventory.ItemStack() {
            override fun getType(): Material = mat
            override fun getAmount(): Int = 1
            override fun isEmpty(): Boolean = false
            override fun equals(other: Any?): Boolean = other is StubItem && other.mat == mat
            override fun hashCode(): Int = mat.hashCode()
        }

        val yaml = YamlConfiguration()
        val id = UUID.randomUUID()
        val ownerId = UUID.randomUUID()
        val stubSymbol = StubItem(Material.NETHER_STAR)
        val warp = PlayerWarp(
            id = id,
            name = "&bSklep.v2 Żółć",
            description = "&7Tanio &ai szybko!",
            symbol = Material.NETHER_STAR,
            location = WarpLocation("world_nether", 123.5, 65.0, -45.5, 90.5f, 0f),
            ownerId = ownerId,
            blockPos = WarpBlockPos("world_nether", 123, 64, -46),
            symbolItem = stubSymbol,
        )

        saveWarpsToConfig(yaml, listOf(warp), encodeItem = { it.type.name })
        val reloaded = loadWarpsFromConfig(
            yaml,
            testValidSymbol,
            decodeItem = { raw -> Material.matchMaterial(raw)?.let(::StubItem) },
        )
        assertEquals(1, reloaded.size)
        assertEquals(warp, reloaded.single())
        assertEquals(stubSymbol, reloaded.single().symbolItem)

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
        assertNull(loadedLegacy.symbolItem)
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
        val nameLengthMsg = renderTemplate(
            yaml.getString("warp-name-length")!!,
            yaml.getString("prefix")!!,
            "min" to "3",
            "max" to "32",
        )
        assertEquals(
            "Warpy | Nazwa ma nieprawidłową długość, dozwolona ma od 3 do 32 znaków.",
            plain.serialize(nameLengthMsg),
        )

        val wtpHint = renderTemplate(yaml.getString("wtp-use-block")!!, yaml.getString("prefix")!!)
        assertTrue(plain.serialize(wtpHint).contains("Zakrzywiacz czasoprzestrzeni"))
        assertEquals("/pwarp", (firstClickEvent(wtpHint)?.payload() as? ClickEvent.Payload.Text)?.value())

        val playerLines = buildHelpLines(yaml, "1.0.0", isAdmin = false)
        assertEquals(4, playerLines.size)
        assertEquals("Warpy | MkWarps v1.0.0", plain.serialize(playerLines[0]))
        assertTrue(hasDarkGrayStrikethrough(playerLines[1]))

        val pwarpClick = firstClickEvent(playerLines[2])
        assertEquals(ClickEvent.Action.RUN_COMMAND, pwarpClick?.action())
        assertEquals("/pwarp", (pwarpClick?.payload() as? ClickEvent.Payload.Text)?.value())
        assertTrue(collectHovers(playerLines[2]).joinToString("\n").contains("kucając na bloku warpa"))

        assertTrue(plain.serialize(playerLines[3]).contains("Zakrzywiacz czasoprzestrzeni"))
        assertTrue(collectHovers(playerLines[3]).joinToString("\n").contains("Szmaragd"))
        assertFalse(playerLines.any { plain.serialize(it).contains("🔒") })

        val adminLines = buildHelpLines(yaml, "1.0.0", isAdmin = true)
        assertEquals(7, adminLines.size)
        val listClick = firstClickEvent(adminLines[4])
        assertEquals(ClickEvent.Action.RUN_COMMAND, listClick?.action())
        assertEquals("/mkwarps list", (listClick?.payload() as? ClickEvent.Payload.Text)?.value())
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

    @Test
    fun nameLengthConfigLoadsDefaultsCustomValuesAndSurvivesWarpSave() {
        val defaultStream = checkNotNull(javaClass.classLoader.getResourceAsStream("config.yml"))
        val defaultYaml = defaultStream.bufferedReader(Charsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        assertEquals(3..32, loadNameLengthRange(defaultYaml))

        assertEquals(3..32, loadNameLengthRange(YamlConfiguration()))

        val customYaml = YamlConfiguration().apply {
            set("name-length.min", 5)
            set("name-length.max", 20)
        }
        assertEquals(5..20, loadNameLengthRange(customYaml))

        val warp = PlayerWarp(
            id = UUID.randomUUID(),
            name = "Domowy",
            description = "Opis testowy",
            symbol = Material.COMPASS,
            location = WarpLocation("world", 0.5, 64.0, 0.5),
            ownerId = UUID.randomUUID(),
        )
        saveWarpsToConfig(customYaml, listOf(warp))
        assertEquals(5..20, loadNameLengthRange(customYaml))

        val negativeClamped = YamlConfiguration().apply {
            set("name-length.min", -2)
            set("name-length.max", 0)
        }
        assertEquals(1..1, loadNameLengthRange(negativeClamped))

        val swapped = YamlConfiguration().apply {
            set("name-length.min", 24)
            set("name-length.max", 8)
        }
        assertEquals(8..24, loadNameLengthRange(swapped))

        val nonNumericMin = YamlConfiguration().apply {
            set("name-length.min", "bad")
            set("name-length.max", 48)
        }
        assertEquals(3..48, loadNameLengthRange(nonNumericMin))
    }

    @Test
    fun beamTransformKeepsColumnCenteredAndScaled() {
        val core = beamTransform(0.20f, 64f)
        assertEquals(-0.10f, core.translation.x, 1e-6f)
        assertEquals(0f, core.translation.y, 1e-6f)
        assertEquals(-0.10f, core.translation.z, 1e-6f)
        assertEquals(0.20f, core.scale.x, 1e-6f)
        assertEquals(64f, core.scale.y, 1e-6f)
        assertEquals(0.20f, core.scale.z, 1e-6f)
        assertEquals(0f, core.leftRotation.x, 1e-6f)
        assertEquals(1f, core.leftRotation.w, 1e-6f)

        val aura = beamTransform(0.38f, 0.1f)
        assertEquals(-0.19f, aura.translation.x, 1e-6f)
        assertEquals(0.38f, aura.scale.x, 1e-6f)
        assertEquals(0.1f, aura.scale.y, 1e-6f)
    }

    @Test
    fun standingBlockPosDetectsWarpUnderFeetAndRejectsMidAir() {
        assertEquals(WarpBlockPos("world", 10, 64, -6), standingBlockPos("world", 10.5, 65.0, -5.2))
        assertEquals(WarpBlockPos("world", 0, -1, 0), standingBlockPos("world", 0.5, 0.0, 0.5))
        assertEquals(WarpBlockPos("world", -1, -64, -1), standingBlockPos("world", -0.2, -63.0, -0.8))

        assertEquals(WarpBlockPos("world", 10, 64, 2), standingBlockPos("world", 10.5, 65.0625, 2.5))
        assertEquals(WarpBlockPos("world", 10, 64, 2), standingBlockPos("world", 10.5, 65.125, 2.5))
        assertEquals(WarpBlockPos("world", 10, 64, 2), standingBlockPos("world", 10.5, 64.999, 2.5))

        assertNull(standingBlockPos("world", 10.5, 65.2, 2.5))
        assertNull(standingBlockPos("world", 10.5, 65.5, 2.5))
        assertNull(standingBlockPos("world", 10.5, 65.8, 2.5))
    }
}
