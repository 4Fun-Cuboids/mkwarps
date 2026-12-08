package com.mkwarps

import io.papermc.paper.event.server.ServerResourcesReloadedEvent
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.block.BlockPistonExtendEvent
import org.bukkit.event.block.BlockPistonRetractEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerToggleSneakEvent
import org.bukkit.event.server.ServerLoadEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.ShapedRecipe
import org.bukkit.persistence.PersistentDataType
import java.util.UUID
import kotlin.math.floor

internal fun standingBlockPos(worldName: String, x: Double, y: Double, z: Double): WarpBlockPos? {
    val blockY = floor(y - 0.13).toInt()
    val aboveTop = y - (blockY + 1.0)
    if (aboveTop < -0.01 || aboveTop > 0.13) return null
    return WarpBlockPos(worldName, floor(x).toInt(), blockY, floor(z).toInt())
}

/**
 * Craftable warp block ("Zakrzywiacz czasoprzestrzeni") whose placement creates a warp
 * and whose right-click opens its edit menu.
 */
class WarpBlock(private val plugin: MkWarpsPlugin) : Listener {

    private val itemKey = NamespacedKey(plugin, "warp_block")
    private val recipeKeys = listOf(
        NamespacedKey(plugin, "warp_block"),
        NamespacedKey(plugin, "warp_block_alt"),
    )

    fun register() {
        registerRecipes()
        plugin.server.pluginManager.registerEvents(this, plugin)
        discoverForOnlinePlayers()
    }

    fun registerRecipes() {
        val result = createWarpBlockItem()
        val patterns = listOf(
            arrayOf("BPB", "EPE", "BPB"),
            arrayOf("BEB", "PPP", "BEB"),
        )

        for ((key, pattern) in recipeKeys.zip(patterns)) {
            plugin.server.removeRecipe(key)
            val recipe = ShapedRecipe(key, result).apply {
                shape(*pattern)
                setIngredient('B', Material.BLAZE_POWDER)
                setIngredient('P', Material.ENDER_PEARL)
                setIngredient('E', Material.EMERALD_BLOCK)
                group = "mkwarps_warp_block"
            }
            plugin.server.addRecipe(recipe)
        }
    }

    private fun discoverForOnlinePlayers() {
        for (player in plugin.server.onlinePlayers) {
            player.discoverRecipes(recipeKeys)
        }
    }

    fun createWarpBlockItem(): ItemStack {
        val item = ItemStack.of(BLOCK_MATERIAL)
        val meta = item.itemMeta
        meta.displayName(
            plugin.renderMessage("warp-block-name").decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE),
        )
        meta.lore(
            listOf(
                plugin.renderMessage("warp-block-lore").decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE),
                plugin.renderMessage("warp-block-lore-hint").decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE),
            ),
        )
        meta.setEnchantmentGlintOverride(true)
        meta.persistentDataContainer.set(itemKey, PersistentDataType.BYTE, 1)
        item.itemMeta = meta
        return item
    }

    private fun isWarpBlockItem(item: ItemStack?): Boolean =
        item != null && item.type == BLOCK_MATERIAL && item.hasItemMeta() &&
            item.itemMeta.persistentDataContainer.has(itemKey, PersistentDataType.BYTE)

    @EventHandler
    fun onPlayerJoin(event: PlayerJoinEvent) {
        event.player.discoverRecipes(recipeKeys)
    }

    @EventHandler
    fun onServerLoad(event: ServerLoadEvent) {
        if (recipeKeys.any { !plugin.server.hasRecipe(it) }) {
            registerRecipes()
            discoverForOnlinePlayers()
        }
    }

    @EventHandler
    fun onResourcesReloaded(event: ServerResourcesReloadedEvent) {
        registerRecipes()
        discoverForOnlinePlayers()
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onBlockPlace(event: BlockPlaceEvent) {
        val block = event.blockPlaced
        if (!isWarpBlockItem(event.itemInHand)) {
            plugin.findWarpAt(block)?.let { plugin.removeWarp(it) }
            return
        }

        val player = event.player
        val name = nextDefaultWarpName(
            player.name,
            plugin.warps,
            plugin.rawMessage("default-warp-name"),
            plugin.rawMessage("default-warp-name-numbered"),
        )
        val warp = PlayerWarp(
            id = UUID.randomUUID(),
            name = name,
            description = plugin.rawMessage("default-warp-description"),
            symbol = BLOCK_MATERIAL,
            location = WarpLocation(
                worldName = block.world.name,
                x = block.x + 0.5,
                y = block.y + 1.0,
                z = block.z + 0.5,
                yaw = player.location.yaw,
                pitch = 0f,
            ),
            ownerId = player.uniqueId,
            blockPos = WarpBlockPos.from(block),
        )
        plugin.addWarp(warp)
        plugin.saveWarps()

        block.world.spawnParticle(
            Particle.REVERSE_PORTAL,
            block.location.add(0.5, 1.15, 0.5),
            18,
            0.25,
            0.15,
            0.25,
            0.03,
        )
        plugin.sendMessage(player, "warp-created", "warp" to warp.plainName)
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val block = event.clickedBlock ?: return
        if (block.type != BLOCK_MATERIAL) return
        val warp = plugin.findWarpAt(block) ?: return

        event.isCancelled = true
        if (event.hand != EquipmentSlot.HAND) return

        val player = event.player
        if (warp.ownerId == player.uniqueId || player.hasPermission("mkwarps.admin")) {
            WarpEditGui(plugin, player, warp, returnState = null).open()
        } else {
            val ownerName = Bukkit.getOfflinePlayer(warp.ownerId).name ?: "?"
            plugin.sendMessage(player, "warp-block-info", "warp" to warp.plainName, "owner" to ownerName)
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlayerToggleSneak(event: PlayerToggleSneakEvent) {
        if (!event.isSneaking) return
        val player = event.player
        if (player.isFlying || player.isGliding || player.isInsideVehicle) return
        if (player.openInventory.type !in IDLE_INVENTORY_TYPES) return

        val loc = player.location
        val world = loc.world ?: return
        val pos = standingBlockPos(world.name, loc.x, loc.y, loc.z) ?: return
        if (plugin.findWarpAt(pos) == null) return
        if (world.getBlockAt(pos.x, pos.y, pos.z).type != BLOCK_MATERIAL) return

        WarpGui(plugin, player).open()
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onBlockBreak(event: BlockBreakEvent) {
        val block = event.block
        if (block.type != BLOCK_MATERIAL) return
        val warp = plugin.findWarpAt(block) ?: return

        val player = event.player
        if (warp.ownerId != player.uniqueId && !player.hasPermission("mkwarps.admin")) {
            event.isCancelled = true
            plugin.sendMessage(player, "warp-break-not-owner")
            return
        }

        plugin.closeEditorsFor(warp.id)
        val storedSymbol = warp.symbolItem
        warp.symbolItem = null

        plugin.removeWarp(warp)
        plugin.saveWarps()
        event.isDropItems = false
        storedSymbol?.let { block.world.dropItemNaturally(block.location.toCenterLocation(), it) }
        if (player.gameMode != GameMode.CREATIVE) {
            block.world.dropItemNaturally(block.location.toCenterLocation(), createWarpBlockItem())
        }
        plugin.sendMessage(player, "warp-deleted", "warp" to warp.plainName)
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onBlockExplode(event: BlockExplodeEvent) {
        event.blockList().removeIf { plugin.findWarpAt(it) != null }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onEntityExplode(event: EntityExplodeEvent) {
        event.blockList().removeIf { plugin.findWarpAt(it) != null }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onPistonExtend(event: BlockPistonExtendEvent) {
        if (event.blocks.any { plugin.findWarpAt(it) != null }) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onPistonRetract(event: BlockPistonRetractEvent) {
        if (event.blocks.any { plugin.findWarpAt(it) != null }) {
            event.isCancelled = true
        }
    }

    companion object {
        val BLOCK_MATERIAL = Material.LODESTONE
        private val IDLE_INVENTORY_TYPES = setOf(InventoryType.CRAFTING, InventoryType.CREATIVE)
    }
}
