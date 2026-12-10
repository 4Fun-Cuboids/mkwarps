package com.mkwarps

import com.mojang.brigadier.Command
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import io.papermc.paper.command.brigadier.argument.ArgumentTypes
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.command.CommandSender
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.math.cos
import kotlin.math.sin

private val MINI_MESSAGE: MiniMessage = MiniMessage.miniMessage()
private val LEGACY_AMPERSAND: LegacyComponentSerializer =
    LegacyComponentSerializer.builder().character('&').hexColors().build()
private val PLAIN_SERIALIZER: PlainTextComponentSerializer = PlainTextComponentSerializer.plainText()

internal val DEFAULT_SYMBOL_CHECK: (Material) -> Boolean = { it.isItem && !it.isAir }
internal const val DEFAULT_NAME_MIN_LENGTH = 3
internal const val DEFAULT_NAME_MAX_LENGTH = 32
internal val DEFAULT_NAME_LENGTH = DEFAULT_NAME_MIN_LENGTH..DEFAULT_NAME_MAX_LENGTH
private const val MAX_CONFIGURED_NAME_LENGTH = 1024

data class WarpBlockPos(
    val worldName: String,
    val x: Int,
    val y: Int,
    val z: Int,
) {
    companion object {
        fun from(block: Block): WarpBlockPos = WarpBlockPos(block.world.name, block.x, block.y, block.z)
    }
}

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
    val blockPos: WarpBlockPos? = null,
    var symbolItem: ItemStack? = null,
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

internal fun renderTemplate(
    template: String,
    prefix: String = "",
    vararg placeholders: Pair<String, String>,
): Component {
    val resolvers = TagResolver.builder().resolver(Placeholder.parsed("prefix", prefix))
    for ((name, value) in placeholders) {
        resolvers.resolver(Placeholder.unparsed(name, value))
    }
    return MINI_MESSAGE.deserialize(template, resolvers.build())
}

internal fun sanitizeSymbol(
    material: Material?,
    isValidItem: (Material) -> Boolean = DEFAULT_SYMBOL_CHECK,
): Material = if (material != null && isValidItem(material)) material else Material.COMPASS

internal fun encodeItemStack(item: ItemStack): String =
    Base64.getEncoder().encodeToString(item.serializeAsBytes())

internal fun decodeItemStack(encoded: String): ItemStack? = try {
    val item = ItemStack.deserializeBytes(Base64.getDecoder().decode(encoded))
    if (item.isEmpty) null else item.asOne()
} catch (_: IllegalArgumentException) {
    null
}

internal fun loadNameLengthRange(config: ConfigurationSection): IntRange {
    val rawMin = ((config.get("name-length.min") as? Number)?.toInt() ?: DEFAULT_NAME_MIN_LENGTH)
        .coerceIn(1, MAX_CONFIGURED_NAME_LENGTH)
    val rawMax = ((config.get("name-length.max") as? Number)?.toInt() ?: DEFAULT_NAME_MAX_LENGTH)
        .coerceIn(1, MAX_CONFIGURED_NAME_LENGTH)
    return if (rawMin <= rawMax) rawMin..rawMax else rawMax..rawMin
}

internal fun validateWarpName(
    raw: String,
    existing: Collection<PlayerWarp>,
    excludeId: UUID? = null,
    lengthRange: IntRange = DEFAULT_NAME_LENGTH,
): NameValidation {
    val plain = stripColorCodes(raw.trim()).trim()
    if (plain.length !in lengthRange) return NameValidation.INVALID_LENGTH

    val duplicate = existing.any { other ->
        other.id != excludeId && other.plainName.trim().equals(plain, ignoreCase = true)
    }
    return if (duplicate) NameValidation.DUPLICATE else NameValidation.VALID
}

internal fun validateWarpDescription(raw: String): Boolean =
    stripColorCodes(raw.trim()).trim().length in 3..40

internal fun nextDefaultWarpName(
    ownerName: String,
    existing: Collection<PlayerWarp>,
    baseTemplate: String = "Warp gracza <player>",
    numberedTemplate: String = "Warp gracza <player> <number>",
): String {
    val taken = existing.mapTo(HashSet(existing.size)) { it.plainName.trim().lowercase(Locale.ROOT) }
    val base = baseTemplate.replace("<player>", ownerName).trim()
    if (base.lowercase(Locale.ROOT) !in taken) return base

    var index = 2
    while (true) {
        val candidate = numberedTemplate
            .replace("<player>", ownerName)
            .replace("<number>", index.toString())
            .trim()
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
    decodeItem: (String) -> ItemStack? = ::decodeItemStack,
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

        val symbolItem = entry.getString("symbol-item")?.let(decodeItem)
        val symbol = symbolItem?.type
            ?: sanitizeSymbol(entry.getString("symbol")?.let(Material::matchMaterial), isValidItem)
        val warpLoc = WarpLocation(
            worldName = world,
            x = loc.getDouble("x"),
            y = loc.getDouble("y"),
            z = loc.getDouble("z"),
            yaw = loc.getDouble("yaw", 0.0).toFloat(),
            pitch = loc.getDouble("pitch", 0.0).toFloat(),
        )
        val blockPos = entry.getConfigurationSection("block")?.let { blockSec ->
            val blockWorld = blockSec.getString("world")?.takeIf { it.isNotBlank() } ?: return@let null
            if (!blockSec.isInt("x") || !blockSec.isInt("y") || !blockSec.isInt("z")) return@let null
            WarpBlockPos(blockWorld, blockSec.getInt("x"), blockSec.getInt("y"), blockSec.getInt("z"))
        }
        loaded.add(PlayerWarp(id, name, description, symbol, warpLoc, ownerId, blockPos, symbolItem))
    }
    return loaded
}

internal fun saveWarpsToConfig(
    config: ConfigurationSection,
    warps: List<PlayerWarp>,
    encodeItem: (ItemStack) -> String = ::encodeItemStack,
) {
    config.set("warps", null)
    val root = config.createSection("warps")
    for (warp in warps) {
        val section = root.createSection(warp.id.toString())
        section.set("name", warp.name)
        section.set("description", warp.description)
        section.set("symbol", (warp.symbolItem?.type ?: warp.symbol).name)
        warp.symbolItem?.let { item ->
            section.set("symbol-item", encodeItem(item))
        }
        section.set("owner", warp.ownerId.toString())

        val loc = section.createSection("location")
        loc.set("world", warp.location.worldName)
        loc.set("x", warp.location.x)
        loc.set("y", warp.location.y)
        loc.set("z", warp.location.z)
        loc.set("yaw", warp.location.yaw.toDouble())
        loc.set("pitch", warp.location.pitch.toDouble())

        warp.blockPos?.let { pos ->
            val blockSec = section.createSection("block")
            blockSec.set("world", pos.worldName)
            blockSec.set("x", pos.x)
            blockSec.set("y", pos.y)
            blockSec.set("z", pos.z)
        }
    }
}

internal fun buildHelpLines(
    messages: ConfigurationSection,
    version: String,
    isAdmin: Boolean,
): List<Component> = buildList {
    val prefix = messages.getString("prefix") ?: ""
    add(renderTemplate(messages.getString("help-header") ?: "help-header", prefix, "version" to version))
    val divider = messages.getString("help-divider")
    if (!divider.isNullOrEmpty()) {
        add(renderTemplate(divider, prefix))
    }
    add(renderTemplate(messages.getString("help-pwarp") ?: "help-pwarp", prefix))
    add(renderTemplate(messages.getString("help-craft-tip") ?: "help-craft-tip", prefix))
    if (isAdmin) {
        add(renderTemplate(messages.getString("help-list") ?: "help-list", prefix))
        add(renderTemplate(messages.getString("help-give") ?: "help-give", prefix))
        add(renderTemplate(messages.getString("help-admin") ?: "help-admin", prefix))
    }
}

internal fun beamTransform(width: Float, height: Float): Transformation = Transformation(
    Vector3f(-width / 2f, 0f, -width / 2f),
    Quaternionf(),
    Vector3f(width, height, width),
    Quaternionf(),
)

private fun parseUuid(raw: String): UUID? = try {
    UUID.fromString(raw)
} catch (_: IllegalArgumentException) {
    null
}

private fun ConfigurationSection.isNumeric(key: String): Boolean = isDouble(key) || isInt(key) || isLong(key)

class MkWarpsPlugin : JavaPlugin() {

    val warps = ArrayList<PlayerWarp>()
    private val warpsByBlock = HashMap<WarpBlockPos, PlayerWarp>()
    private val activeBeams = HashSet<BlockDisplay>()
    private lateinit var messages: YamlConfiguration

    lateinit var warpBlock: WarpBlock
        private set

    var nameLength: IntRange = DEFAULT_NAME_LENGTH
        private set

    override fun onEnable() {
        saveDefaultConfig()
        val missingNameLength = !config.isSet("name-length.min") || !config.isSet("name-length.max")
        config.options().copyDefaults(true)
        if (missingNameLength) {
            saveConfig()
        }
        nameLength = loadNameLengthRange(config)
        loadMessages()

        warps.clear()
        warpsByBlock.clear()
        loadWarpsFromConfig(config).forEach(::addWarp)

        server.pluginManager.registerEvents(MenuListener(), this)
        warpBlock = WarpBlock(this).apply { register() }

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            registerCommands(event.registrar())
        }

        server.scheduler.runTaskTimer(this, Runnable(::saveWarps), 6000L, 6000L)
    }

    override fun onDisable() {
        activeBeams.forEach { if (it.isValid) it.remove() }
        activeBeams.clear()
        saveWarps()
    }

    private fun loadMessages() {
        val file = File(dataFolder, "messages.yml")
        if (!file.exists()) {
            saveResource("messages.yml", false)
        }

        messages = YamlConfiguration.loadConfiguration(file)
        try {
            getResource("messages.yml")?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).use { reader ->
                    messages.setDefaults(YamlConfiguration.loadConfiguration(reader))
                }
            }
        } catch (e: IOException) {
            logger.warning("Nie udało się wczytać domyślnego messages.yml: ${e.message}")
        }
    }

    fun rawMessage(key: String): String = messages.getString(key) ?: key

    fun renderMessage(key: String, vararg placeholders: Pair<String, String>): Component {
        val template = messages.getString(key) ?: key
        val prefix = messages.getString("prefix") ?: ""
        return renderTemplate(template, prefix, *placeholders)
    }

    fun sendMessage(sender: CommandSender, key: String, vararg placeholders: Pair<String, String>) {
        sender.sendMessage(renderMessage(key, *placeholders))
    }

    fun addWarp(warp: PlayerWarp) {
        warps.add(warp)
        warp.blockPos?.let { warpsByBlock[it] = warp }
    }

    fun removeWarp(warp: PlayerWarp): Boolean {
        val removed = warps.remove(warp)
        if (removed) {
            warp.blockPos?.let { pos ->
                if (warpsByBlock[pos] === warp) warpsByBlock.remove(pos)
            }
        }
        return removed
    }

    fun findWarpAt(pos: WarpBlockPos): PlayerWarp? = warpsByBlock[pos]

    fun findWarpAt(block: Block): PlayerWarp? = findWarpAt(WarpBlockPos.from(block))

    fun warpUnder(player: Player): PlayerWarp? {
        val loc = player.location
        val pos = standingBlockPos(loc.world.name, loc.x, loc.y, loc.z) ?: return null
        val warp = findWarpAt(pos) ?: return null
        return if (loc.world.getBlockAt(pos.x, pos.y, pos.z).type == WarpBlock.BLOCK_MATERIAL) warp else null
    }

    fun refreshEditorsFor(warpId: UUID) {
        for (online in server.onlinePlayers) {
            val editor = online.openInventory.topInventory.holder as? WarpEditGui ?: continue
            if (editor.warpId == warpId) editor.redraw()
        }
    }

    fun closeEditorsFor(warpId: UUID, except: UUID? = null) {
        for (online in server.onlinePlayers) {
            if (online.uniqueId == except) continue
            val editor = online.openInventory.topInventory.holder as? WarpEditGui ?: continue
            if (editor.warpId == warpId) online.closeInventory()
        }
    }

    fun saveWarps() {
        saveWarpsToConfig(config, warps)
        saveConfig()
    }

    /** Players warp only from a warp block (the 5 s stand-still check keeps it that way); admins from anywhere. */
    fun warpPlayer(player: Player, warp: PlayerWarp) {
        if (!player.hasPermission("mkwarps.admin") && warpUnder(player) == null) {
            sendMessage(player, "teleport-not-on-block")
            return
        }
        if (warp.location.toBukkitLocation() == null) {
            sendMessage(player, "world-not-loaded")
            return
        }

        sendMessage(player, "teleport-start")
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
                    sendMessage(player, "teleport-cancelled")
                    return@Runnable
                }

                val destination = warp.location.toBukkitLocation()
                if (destination == null) {
                    sendMessage(player, "world-not-loaded")
                    return@Runnable
                }

                player.teleportAsync(destination).thenAccept { success ->
                    if (!success) return@thenAccept
                    val arrive = Runnable {
                        if (!player.isOnline) return@Runnable
                        sendMessage(player, "teleport-done")
                        spawnArrivalParticles(destination)
                        spawnBeaconBeam(destination, warp.blockPos)
                    }
                    if (Bukkit.isPrimaryThread()) {
                        arrive.run()
                    } else {
                        server.scheduler.runTask(this, arrive)
                    }
                }
            },
            100L,
        )
    }

    private fun spawnArrivalParticles(destination: Location) {
        val world = destination.world ?: return
        world.spawnParticle(Particle.PORTAL, destination.clone().add(0.0, 0.9, 0.0), 35, 0.35, 0.55, 0.35, 0.15)
        world.spawnParticle(Particle.REVERSE_PORTAL, destination.clone().add(0.0, 0.6, 0.0), 20, 0.25, 0.35, 0.25, 0.05)

        val ringPoints = 12
        val radius = 0.75
        val ringY = destination.y + 0.15
        for (i in 0 until ringPoints) {
            val angle = (2.0 * Math.PI * i) / ringPoints
            val px = destination.x + cos(angle) * radius
            val pz = destination.z + sin(angle) * radius
            world.spawnParticle(Particle.END_ROD, px, ringY, pz, 1, 0.0, 0.02, 0.0, 0.0)
        }
    }

    private fun spawnBeaconBeam(destination: Location, blockPos: WarpBlockPos?) {
        val world = destination.world ?: return
        val baseLoc = if (blockPos != null && blockPos.worldName == world.name) {
            Location(world, blockPos.x + 0.5, blockPos.y + 0.98, blockPos.z + 0.5, 0f, 0f)
        } else {
            Location(world, destination.x, destination.y, destination.z, 0f, 0f)
        }

        val layers = listOf(
            Material.WHITE_STAINED_GLASS to 0.20f,
            Material.LIGHT_BLUE_STAINED_GLASS to 0.38f,
        )
        val spawned = layers.map { (material, width) ->
            world.spawn(baseLoc, BlockDisplay::class.java) { display ->
                display.block = material.createBlockData()
                display.isPersistent = false
                display.brightness = Display.Brightness(15, 15)
                display.viewRange = 2.5f
                display.shadowRadius = 0f
                display.transformation = beamTransform(width, 0.1f)
            }.also { activeBeams.add(it) }
        }

        server.scheduler.runTaskLater(
            this,
            Runnable {
                spawned.zip(layers).forEach { (display, spec) ->
                    if (!display.isValid) return@forEach
                    display.interpolationDelay = 0
                    display.interpolationDuration = 6
                    display.transformation = beamTransform(spec.second, 64f)
                }
            },
            1L,
        )
        server.scheduler.runTaskLater(
            this,
            Runnable {
                spawned.forEach { display ->
                    if (!display.isValid) return@forEach
                    display.interpolationDelay = 0
                    display.interpolationDuration = 12
                    display.transformation = beamTransform(0.01f, 64f)
                }
            },
            40L,
        )
        server.scheduler.runTaskLater(
            this,
            Runnable {
                spawned.forEach { display ->
                    if (display.isValid) display.remove()
                    activeBeams.remove(display)
                }
            },
            53L,
        )
    }

    private fun registerCommands(registrar: Commands) {
        registrar.register(
            Commands.literal("pwarp")
                .executes { ctx ->
                    val player = ctx.source.sender as? Player
                    if (player == null) {
                        sendMessage(ctx.source.sender, "only-players")
                    } else {
                        WarpRecipeGui(this, player, returnState = null).open()
                    }
                    Command.SINGLE_SUCCESS
                }
                .then(
                    Commands.literal("help")
                        .requires { it.sender.hasPermission("mkwarps.help") }
                        .executes(::handleHelp),
                )
                .build(),
            "Pokaż recepturę bloku warpa",
            emptyList(),
        )

        // Admins warp by name; everyone else is pointed at the warp block, their only way to warp.
        registrar.register(
            Commands.literal("wtp")
                .executes { ctx -> handleWtp(ctx.source.sender, query = null) }
                .then(
                    Commands.argument("warp", StringArgumentType.greedyString())
                        .suggests(::suggestWarps)
                        .executes { ctx -> handleWtp(ctx.source.sender, StringArgumentType.getString(ctx, "warp")) },
                )
                .build(),
            "Teleport do warpa gracza (admin) lub podpowiedź, jak się teleportować",
            listOf("przenies", "ptp", "tl"),
        )

        registrar.register(
            Commands.literal("mkwarps")
                .requires { it.sender.hasPermission("mkwarps.help") || it.sender.hasPermission("mkwarps.admin") }
                .executes(::handleHelp)
                .then(
                    Commands.literal("help")
                        .requires { it.sender.hasPermission("mkwarps.help") }
                        .executes(::handleHelp),
                )
                .then(
                    Commands.literal("list")
                        .requires { it.sender.hasPermission("mkwarps.admin") }
                        .executes { ctx ->
                            val sender = ctx.source.sender
                            if (sender is Player) {
                                WarpGui(this, sender).open()
                            } else {
                                sendMessage(sender, "only-players")
                            }
                            Command.SINGLE_SUCCESS
                        },
                )
                .then(
                    Commands.literal("give")
                        .requires { it.sender.hasPermission("mkwarps.admin") }
                        .executes { ctx ->
                            val sender = ctx.source.sender
                            if (sender is Player) {
                                giveWarpBlock(sender, sender, 1)
                            } else {
                                sendMessage(sender, "only-players")
                            }
                            Command.SINGLE_SUCCESS
                        }
                        .then(
                            Commands.argument("player", ArgumentTypes.player())
                                .executes { ctx ->
                                    val target = ctx.getArgument("player", PlayerSelectorArgumentResolver::class.java)
                                        .resolve(ctx.source).first()
                                    giveWarpBlock(ctx.source.sender, target, 1)
                                    Command.SINGLE_SUCCESS
                                }
                                .then(
                                    Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                                        .executes { ctx ->
                                            val target = ctx.getArgument("player", PlayerSelectorArgumentResolver::class.java)
                                                .resolve(ctx.source).first()
                                            val amount = IntegerArgumentType.getInteger(ctx, "amount")
                                            giveWarpBlock(ctx.source.sender, target, amount)
                                            Command.SINGLE_SUCCESS
                                        },
                                ),
                        ),
                )
                .build(),
            "Wyświetl pomoc pluginu MkWarps",
            listOf("pwarphelp"),
        )
    }

    private fun giveWarpBlock(sender: CommandSender, target: Player, amount: Int) {
        val item = warpBlock.createWarpBlockItem().apply { this.amount = amount }
        target.inventory.addItem(item).values.forEach { overflow ->
            target.world.dropItemNaturally(target.location, overflow)
        }
        sendMessage(target, "warp-block-given", "amount" to amount.toString())
        if (sender != target) {
            sendMessage(sender, "warp-block-given-other", "amount" to amount.toString(), "player" to target.name)
        }
    }

    private fun handleHelp(context: CommandContext<CommandSourceStack>): Int {
        val sender = context.source.sender
        buildHelpLines(messages, pluginMeta.version, sender.hasPermission("mkwarps.admin")).forEach(sender::sendMessage)
        return Command.SINGLE_SUCCESS
    }

    private fun suggestWarps(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        if (!context.source.sender.hasPermission("mkwarps.admin")) return builder.buildFuture()
        val remaining = builder.remainingLowerCase
        for (warp in warps) {
            val plain = warp.plainName
            if (plain.lowercase().startsWith(remaining)) {
                builder.suggest(plain)
            }
        }
        return builder.buildFuture()
    }

    private fun handleWtp(sender: CommandSender, query: String?): Int {
        if (!sender.hasPermission("mkwarps.admin")) {
            sendMessage(sender, "wtp-use-block")
            return Command.SINGLE_SUCCESS
        }
        if (sender !is Player) {
            sendMessage(sender, "only-players")
            return Command.SINGLE_SUCCESS
        }
        if (query == null) {
            sendMessage(sender, "wtp-usage")
            return Command.SINGLE_SUCCESS
        }
        val found = findWarpByName(warps, query)
        if (found == null) {
            sendMessage(sender, "warp-not-found")
            return Command.SINGLE_SUCCESS
        }
        warpPlayer(sender, found)
        return Command.SINGLE_SUCCESS
    }
}
