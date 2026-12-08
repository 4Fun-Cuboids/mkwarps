package com.mkwarps

import com.mojang.brigadier.Command
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CompletableFuture

private val MINI_MESSAGE: MiniMessage = MiniMessage.miniMessage()
private val LEGACY_AMPERSAND: LegacyComponentSerializer =
    LegacyComponentSerializer.builder().character('&').hexColors().build()
private val PLAIN_SERIALIZER: PlainTextComponentSerializer = PlainTextComponentSerializer.plainText()

internal val DEFAULT_SYMBOL_CHECK: (Material) -> Boolean = { it.isItem && !it.isAir }

data class WarpLocation(
    val worldName: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float = 0f,
    val pitch: Float = 0f,
) {
    fun toBukkitLocation(worldLookup: (String) -> World? = Bukkit::getWorld): Location? {
        val world = worldLookup(worldName) ?: return null
        return Location(world, x, y, z, yaw, pitch)
    }

    companion object {
        fun from(location: Location): WarpLocation = WarpLocation(
            worldName = location.world.name,
            x = location.x,
            y = location.y,
            z = location.z,
            yaw = location.yaw,
            pitch = location.pitch,
        )
    }
}

data class PlayerWarp(
    val id: UUID,
    var name: String,
    var description: String,
    var symbol: Material,
    var location: WarpLocation,
    val ownerId: UUID,
) {
    val plainName: String
        get() = stripColorCodes(name)
}

enum class NameValidation {
    VALID,
    INVALID_LENGTH,
    DUPLICATE,
}

data class WarpPage(
    val items: List<PlayerWarp>,
    val page: Int,
    val totalPages: Int,
    val totalMatches: Int,
)

internal fun stripColorCodes(text: String): String =
    PLAIN_SERIALIZER.serialize(LEGACY_AMPERSAND.deserialize(text))

internal fun parseLegacy(text: String): Component =
    LEGACY_AMPERSAND.deserialize(text).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)

internal fun mm(text: String): Component = MINI_MESSAGE.deserialize(text)

internal fun sanitizeSymbol(
    material: Material?,
    isValidItem: (Material) -> Boolean = DEFAULT_SYMBOL_CHECK,
): Material = if (material != null && isValidItem(material)) material else Material.COMPASS

internal fun parseSymbol(
    input: String,
    isValidItem: (Material) -> Boolean = DEFAULT_SYMBOL_CHECK,
): Material? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    return Material.matchMaterial(trimmed)?.takeIf(isValidItem)
}

internal fun validateWarpName(
    raw: String,
    existing: Collection<PlayerWarp>,
    excludeId: UUID? = null,
): NameValidation {
    val plain = stripColorCodes(raw.trim()).trim()
    if (plain.length !in 3..16) return NameValidation.INVALID_LENGTH

    val duplicate = existing.any { other ->
        other.id != excludeId && other.plainName.trim().equals(plain, ignoreCase = true)
    }
    return if (duplicate) NameValidation.DUPLICATE else NameValidation.VALID
}

internal fun validateWarpDescription(raw: String): Boolean =
    stripColorCodes(raw.trim()).trim().length in 3..40

internal fun nextDefaultWarpName(ownerName: String, existing: Collection<PlayerWarp>): String {
    val taken = existing.mapTo(HashSet(existing.size)) { it.plainName.trim().lowercase(Locale.ROOT) }
    var index = 1
    while (true) {
        val candidate = "Warp gracza $ownerName #$index"
        if (candidate.lowercase(Locale.ROOT) !in taken) return candidate
        index++
    }
}

internal fun filterAndPage(
    warps: List<PlayerWarp>,
    ownerFilter: UUID?,
    searchTerm: String?,
    page: Int,
    pageSize: Int,
): WarpPage {
    val query = searchTerm?.trim()?.takeIf { it.isNotEmpty() }
    val filtered = warps.filter { warp ->
        (ownerFilter == null || warp.ownerId == ownerFilter) &&
            (query == null || warp.plainName.contains(query, ignoreCase = true))
    }
    val safeSize = maxOf(1, pageSize)
    val totalPages = maxOf(1, (filtered.size + safeSize - 1) / safeSize)
    val clampedPage = page.coerceIn(0, totalPages - 1)
    val from = clampedPage * safeSize
    val to = minOf(from + safeSize, filtered.size)
    val slice = if (from < to) filtered.subList(from, to) else emptyList()
    return WarpPage(slice, clampedPage, totalPages, filtered.size)
}

internal fun findWarpByName(warps: List<PlayerWarp>, query: String): PlayerWarp? {
    val normalized = stripColorCodes(query).trim()
    if (normalized.isEmpty()) return null
    return warps.firstOrNull { it.plainName.trim().equals(normalized, ignoreCase = true) }
}

internal fun loadWarpsFromConfig(
    config: ConfigurationSection,
    isValidItem: (Material) -> Boolean = DEFAULT_SYMBOL_CHECK,
): MutableList<PlayerWarp> {
    val root = config.getConfigurationSection("warps") ?: return ArrayList()
    val loaded = ArrayList<PlayerWarp>()
    for (key in root.getKeys(false)) {
        if (key == "location") continue
        val entry = root.getConfigurationSection(key) ?: continue
        val id = parseUuid(key) ?: UUID.randomUUID()
        val name = entry.getString("name")?.takeIf { it.isNotBlank() } ?: key
        val description = entry.getString("description") ?: continue
        val ownerId = entry.getString("owner")?.let(::parseUuid) ?: continue
        val loc = entry.getConfigurationSection("location") ?: continue
        val world = loc.getString("world")?.takeIf { it.isNotBlank() } ?: continue
        if (!loc.isNumeric("x") || !loc.isNumeric("y") || !loc.isNumeric("z")) continue

        val symbol = sanitizeSymbol(entry.getString("symbol")?.let(Material::matchMaterial), isValidItem)
        val warpLoc = WarpLocation(
            worldName = world,
            x = loc.getDouble("x"),
            y = loc.getDouble("y"),
            z = loc.getDouble("z"),
            yaw = loc.getDouble("yaw", 0.0).toFloat(),
            pitch = loc.getDouble("pitch", 0.0).toFloat(),
        )
        loaded.add(PlayerWarp(id, name, description, symbol, warpLoc, ownerId))
    }
    return loaded
}

internal fun saveWarpsToConfig(config: ConfigurationSection, warps: List<PlayerWarp>) {
    config.set("warps", null)
    val root = config.createSection("warps")
    for (warp in warps) {
        val section = root.createSection(warp.id.toString())
        section.set("name", warp.name)
        section.set("description", warp.description)
        section.set("symbol", warp.symbol.name)
        section.set("owner", warp.ownerId.toString())

        val loc = section.createSection("location")
        loc.set("world", warp.location.worldName)
        loc.set("x", warp.location.x)
        loc.set("y", warp.location.y)
        loc.set("z", warp.location.z)
        loc.set("yaw", warp.location.yaw.toDouble())
        loc.set("pitch", warp.location.pitch.toDouble())
    }
}

private fun parseUuid(raw: String): UUID? = try {
    UUID.fromString(raw)
} catch (_: IllegalArgumentException) {
    null
}

private fun ConfigurationSection.isNumeric(key: String): Boolean = isDouble(key) || isInt(key) || isLong(key)

class MkWarpsPlugin : JavaPlugin() {

    val warps = ArrayList<PlayerWarp>()

    override fun onEnable() {
        saveDefaultConfig()
        warps.clear()
        warps.addAll(loadWarpsFromConfig(config))

        server.pluginManager.registerEvents(MenuListener(), this)

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            registerCommands(event.registrar())
        }

        server.scheduler.runTaskTimer(this, Runnable(::saveWarps), 6000L, 6000L)
    }

    override fun onDisable() {
        saveWarps()
    }

    fun saveWarps() {
        saveWarpsToConfig(config, warps)
        saveConfig()
    }

    fun warpPlayer(player: Player, warp: PlayerWarp) {
        if (warp.location.toBukkitLocation() == null) {
            player.sendMessage(mm("<red>Świat tego warpa nie jest załadowany!</red>"))
            return
        }

        player.sendMessage(mm("<yellow>Rozpoczynam teleportację (poczekaj 5 sekund bez poruszania się)</yellow>"))
        val start = player.location.clone()

        server.scheduler.runTaskLater(
            this,
            Runnable {
                if (!player.isOnline) return@Runnable
                val current = player.location
                val moved = current.world != start.world ||
                    current.x != start.x ||
                    current.y != start.y ||
                    current.z != start.z
                if (moved) {
                    player.sendMessage(mm("<red>Poruszyłeś(aś) się</red>"))
                    return@Runnable
                }

                val destination = warp.location.toBukkitLocation()
                if (destination == null) {
                    player.sendMessage(mm("<red>Świat tego warpa nie jest załadowany!</red>"))
                    return@Runnable
                }

                player.teleportAsync(destination).thenAccept { success ->
                    if (!success) return@thenAccept
                    val notify = Runnable {
                        if (player.isOnline) {
                            player.sendMessage(mm("<yellow>Przeteleportowano</yellow>"))
                        }
                    }
                    if (Bukkit.isPrimaryThread()) {
                        notify.run()
                    } else {
                        server.scheduler.runTask(this, notify)
                    }
                }
            },
            100L,
        )
    }

    private fun registerCommands(registrar: Commands) {
        registrar.register(
            Commands.literal("pwarp")
                .executes { ctx ->
                    val player = ctx.source.sender as? Player
                    if (player == null) {
                        ctx.source.sender.sendMessage(mm("<red>Komendy może użyć tylko gracz!</red>"))
                    } else {
                        WarpGui(this, player).open()
                    }
                    Command.SINGLE_SUCCESS
                }
                .then(
                    Commands.literal("help")
                        .requires { it.sender.hasPermission("mkwarps.help") }
                        .executes(::handleHelp),
                )
                .build(),
            "Otwórz menu warpów graczy",
            emptyList(),
        )

        registrar.register(
            Commands.literal("wtp")
                .executes { ctx ->
                    val sender = ctx.source.sender
                    if (sender !is Player) {
                        sender.sendMessage(mm("<red>Komendy może użyć tylko gracz!</red>"))
                    } else {
                        sender.sendMessage(mm("<gray>Poprawne użycie: <white>/wtp \\<nazwa_warpa></white></gray>"))
                    }
                    Command.SINGLE_SUCCESS
                }
                .then(
                    Commands.argument("warp", StringArgumentType.greedyString())
                        .suggests(::suggestWarps)
                        .executes(::handleWtp),
                )
                .build(),
            "Wtp to komenda ułatwiająca teleportacje do warpów graczy.",
            listOf("przenies", "ptp", "tl"),
        )

        registrar.register(
            Commands.literal("mkwarps")
                .requires { it.sender.hasPermission("mkwarps.help") }
                .executes(::handleHelp)
                .then(Commands.literal("help").executes(::handleHelp))
                .build(),
            "Wyświetl pomoc pluginu MkWarps",
            listOf("pwarphelp"),
        )
    }

    private fun handleHelp(context: CommandContext<CommandSourceStack>): Int {
        val sender = context.source.sender
        val lines = buildHelpLines(pluginMeta.version, sender.hasPermission("mkwarps.admin"))
        lines.forEach(sender::sendMessage)
        return Command.SINGLE_SUCCESS
    }

    private fun suggestWarps(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        val remaining = builder.remainingLowerCase
        for (warp in warps) {
            val plain = warp.plainName
            if (plain.lowercase().startsWith(remaining)) {
                builder.suggest(plain)
            }
        }
        return builder.buildFuture()
    }

    private fun handleWtp(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.sender as? Player
        if (player == null) {
            context.source.sender.sendMessage(mm("<red>Komendy może użyć tylko gracz!</red>"))
            return Command.SINGLE_SUCCESS
        }
        val query = StringArgumentType.getString(context, "warp")
        val found = findWarpByName(warps, query)
        if (found == null) {
            player.sendMessage(mm("<red>Nie znaleziono takiego warpa!</red>"))
            return Command.SINGLE_SUCCESS
        }
        warpPlayer(player, found)
        return Command.SINGLE_SUCCESS
    }
}

internal fun buildHelpLines(version: String, isAdmin: Boolean): List<Component> = buildList {
    add(
        MINI_MESSAGE.deserialize(
            "<aqua>Warpy</aqua> <dark_gray>|</dark_gray> <gradient:#38bdf8:#34d399>MkWarps</gradient> <dark_gray>v<version></dark_gray>",
            Placeholder.unparsed("version", version),
        ),
    )
    add(mm("<dark_gray><strikethrough>                                                </strikethrough></dark_gray>"))
    add(
        mm(
            " <hover:show_text:'<gray>Kliknij, aby otworzyć menu warpów</gray><newline><dark_gray>LPM — teleport · PPM — edycja</dark_gray>'><click:run_command:'/pwarp'><aqua>/pwarp</aqua></click></hover> <dark_gray>–</dark_gray> <gray>otwórz menu warpów graczy</gray>",
        ),
    )
    add(
        mm(
            " <hover:show_text:'<gray>Kliknij, aby wpisać komendę</gray><newline><dark_gray>Aliasy: /przenies, /ptp, /tl · 5 s bez ruchu</dark_gray>'><click:suggest_command:'/wtp '><aqua>/wtp <white>\\<nazwa></white></aqua></click></hover> <dark_gray>–</dark_gray> <gray>teleportuj się do warpa</gray>",
        ),
    )
    add(
        mm(
            " <hover:show_text:'<white>Nowy warp:</white><newline><gray>Koszt: 2 bloki szmaragdu (zwrot przy usunięciu)</gray><newline><gray>Nazwa: 3–16 znaków · Opis: 3–40 znaków</gray><newline><dark_gray>Obsługuje kody kolorów &</dark_gray>'><green>Tworzenie warpa</green></hover> <dark_gray>–</dark_gray> <gray>w <white>/pwarp</white> (2 bloki szmaragdu)</gray>",
        ),
    )
    if (isAdmin) {
        add(
            mm(
                " <hover:show_text:'<gray>Kliknij PPM na dowolny warp w /pwarp</gray><newline><dark_gray>Wymaga uprawnienia mkwarps.admin</dark_gray>'><gold>🔒</gold> <aqua>Tryb admina</aqua></hover> <dark_gray>–</dark_gray> <gray>edycja i usuwanie cudzych warpów</gray>",
            ),
        )
    }
}
