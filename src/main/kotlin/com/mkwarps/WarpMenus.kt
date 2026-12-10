package com.mkwarps

import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.TooltipDisplay
import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import java.util.UUID
import kotlin.math.floor

private val HIDDEN_ICON_TOOLTIPS: TooltipDisplay by lazy {
    TooltipDisplay.tooltipDisplay()
        .addHiddenComponents(
            DataComponentTypes.ATTRIBUTE_MODIFIERS,
            DataComponentTypes.POTION_CONTENTS,
            DataComponentTypes.ENCHANTMENTS,
            DataComponentTypes.STORED_ENCHANTMENTS,
            DataComponentTypes.TRIM,
            DataComponentTypes.DYED_COLOR,
            DataComponentTypes.JUKEBOX_PLAYABLE,
            DataComponentTypes.BANNER_PATTERNS,
        )
        .build()
}

private val HIDE_ALL_TOOLTIP: TooltipDisplay by lazy {
    TooltipDisplay.tooltipDisplay().hideTooltip(true).build()
}

abstract class PluginMenu(
    protected val plugin: MkWarpsPlugin,
    val player: Player,
    rows: Int,
    title: Component,
) : InventoryHolder {
    private val inv: Inventory = plugin.server.createInventory(this, rows * 9, title)

    open val allowBottomInventory: Boolean = false

    override fun getInventory(): Inventory = inv

    fun open() {
        redraw()
        player.openInventory(inv)
    }

    abstract fun redraw()

    open fun handleSlotClick(event: InventoryClickEvent) {
        handleClick(event.rawSlot, event.click)
    }

    open fun handleBottomShiftClick(event: InventoryClickEvent) {}

    abstract fun handleClick(slot: Int, click: ClickType)
}

class MenuListener : Listener {

    @EventHandler
    fun onInventoryClick(event: InventoryClickEvent) {
        val menu = event.inventory.holder as? PluginMenu ?: return
        val clicked = event.clickedInventory
        when {
            clicked === event.inventory -> {
                event.isCancelled = true
                menu.handleSlotClick(event)
            }
            clicked === event.view.bottomInventory -> {
                if (!menu.allowBottomInventory || event.click == ClickType.DOUBLE_CLICK) {
                    event.isCancelled = true
                    return
                }
                if (event.isShiftClick) {
                    event.isCancelled = true
                    menu.handleBottomShiftClick(event)
                }
            }
            else -> if (!menu.allowBottomInventory) {
                event.isCancelled = true
            }
        }
    }

    @EventHandler
    fun onInventoryDrag(event: InventoryDragEvent) {
        val menu = event.inventory.holder as? PluginMenu ?: return
        val topSize = event.view.topInventory.size
        if (!menu.allowBottomInventory || event.rawSlots.any { it < topSize }) {
            event.isCancelled = true
        }
    }
}

data class WarpListState(
    val onlyOwn: Boolean = false,
    val searchTerm: String? = null,
    val page: Int = 0,
)

class WarpGui(
    plugin: MkWarpsPlugin,
    player: Player,
    initialState: WarpListState = WarpListState(),
) : PluginMenu(plugin, player, 6, plugin.renderMessage("gui-title")) {

    private var onlyOwn = initialState.onlyOwn
    private var searchTerm = initialState.searchTerm
    private var page = initialState.page
    private var totalPages = 1
    private var displayedWarps: List<PlayerWarp> = emptyList()

    private fun currentState() = WarpListState(onlyOwn, searchTerm, page)

    override fun redraw() {
        inventory.clear()

        val borderPane = fillerItem(Material.GRAY_STAINED_GLASS_PANE)
        for (slot in BORDER_SLOTS) {
            inventory.setItem(slot, borderPane)
        }
        val dividerPane = fillerItem(Material.BLACK_STAINED_GLASS_PANE)
        for (slot in DIVIDER_SLOTS) {
            inventory.setItem(slot, dividerPane)
        }

        val ownerFilter = if (onlyOwn) player.uniqueId else null
        val paged = filterAndPage(plugin.warps, ownerFilter, searchTerm, page, WARP_SLOTS.size)
        page = paged.page
        totalPages = paged.totalPages
        displayedWarps = paged.items

        if (displayedWarps.isEmpty()) {
            inventory.setItem(SLOT_EMPTY, buildEmptyItem())
        } else {
            for ((index, warp) in displayedWarps.withIndex()) {
                inventory.setItem(WARP_SLOTS[index], buildWarpItem(warp))
            }
        }

        inventory.setItem(
            SLOT_FILTER,
            menuItem(
                Material.HOPPER,
                plugin.renderMessage(if (onlyOwn) "gui-filter-own" else "gui-filter-all"),
                listOf(Component.empty(), plugin.renderMessage("gui-filter-lore")),
                glint = onlyOwn,
            ),
        )
        inventory.setItem(
            SLOT_RECIPE,
            menuItem(
                Material.CRAFTING_TABLE,
                plugin.renderMessage("gui-recipe-btn-name"),
                listOf(
                    plugin.renderMessage("gui-recipe-btn-lore"),
                    Component.empty(),
                    plugin.renderMessage("gui-recipe-btn-hint"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_PREV,
            menuItem(
                Material.ARROW,
                plugin.renderMessage(if (page > 0) "gui-prev-name" else "gui-prev-disabled"),
                listOf(
                    if (page > 0) {
                        plugin.renderMessage("gui-prev-lore", "page" to page.toString(), "total" to totalPages.toString())
                    } else {
                        plugin.renderMessage("gui-prev-first")
                    },
                ),
            ),
        )
        inventory.setItem(
            SLOT_PAGE_INFO,
            menuItem(
                Material.BOOK,
                plugin.renderMessage("gui-page-name", "page" to (page + 1).toString(), "total" to totalPages.toString()),
                listOf(plugin.renderMessage("gui-page-count", "count" to paged.totalMatches.toString())),
            ),
        )
        inventory.setItem(
            SLOT_NEXT,
            menuItem(
                Material.ARROW,
                plugin.renderMessage(if (page + 1 < totalPages) "gui-next-name" else "gui-next-disabled"),
                listOf(
                    if (page + 1 < totalPages) {
                        plugin.renderMessage("gui-next-lore", "page" to (page + 2).toString(), "total" to totalPages.toString())
                    } else {
                        plugin.renderMessage("gui-next-last")
                    },
                ),
            ),
        )
        val termDisplay = searchTerm ?: plugin.rawMessage("gui-search-none")
        inventory.setItem(
            SLOT_SEARCH,
            menuItem(
                Material.SPYGLASS,
                plugin.renderMessage("gui-search-name"),
                listOf(
                    plugin.renderMessage("gui-search-label", "term" to termDisplay),
                    Component.empty(),
                    plugin.renderMessage("gui-search-lpm"),
                    plugin.renderMessage("gui-search-ppm"),
                ),
                glint = searchTerm != null,
            ),
        )
        inventory.setItem(
            SLOT_CLOSE,
            menuItem(
                Material.BARRIER,
                plugin.renderMessage("gui-close-name"),
                listOf(plugin.renderMessage("gui-close-lore")),
            ),
        )
    }

    override fun handleClick(slot: Int, click: ClickType) {
        val warpIndex = WARP_SLOTS.indexOf(slot)
        if (warpIndex >= 0) {
            val warp = displayedWarps.getOrNull(warpIndex) ?: return
            handleWarpClick(warp, click)
            return
        }

        when (slot) {
            SLOT_FILTER -> if (click.isLeftClick) {
                onlyOwn = !onlyOwn
                page = 0
                redraw()
            }
            SLOT_RECIPE -> if (click.isLeftClick) {
                val state = currentState()
                plugin.server.scheduler.runTask(plugin, Runnable {
                    if (player.isOnline) WarpRecipeGui(plugin, player, state).open()
                })
            }
            SLOT_PREV -> if (click.isLeftClick && page > 0) {
                page--
                redraw()
            }
            SLOT_NEXT -> if (click.isLeftClick && page + 1 < totalPages) {
                page++
                redraw()
            }
            SLOT_SEARCH -> when {
                click.isLeftClick -> openSearchDialog()
                click.isRightClick -> {
                    searchTerm = null
                    page = 0
                    redraw()
                }
            }
            SLOT_CLOSE -> if (click.isLeftClick) player.closeInventory()
        }
    }

    private fun handleWarpClick(warp: PlayerWarp, click: ClickType) {
        if (plugin.warps.none { it.id == warp.id }) {
            plugin.sendMessage(player, "warp-deleted-elsewhere")
            redraw()
            return
        }

        if (click.isRightClick && (warp.ownerId == player.uniqueId || player.hasPermission("mkwarps.admin"))) {
            val state = currentState()
            plugin.server.scheduler.runTask(plugin, Runnable {
                if (player.isOnline) WarpEditGui(plugin, player, warp, state).open()
            })
            return
        }

        if (click.isLeftClick) {
            player.closeInventory()
            plugin.warpPlayer(player, warp)
        }
    }

    private fun openSearchDialog() {
        val savedState = currentState()
        openTextDialog(
            plugin = plugin,
            player = player,
            title = plugin.renderMessage("dialog-search-title"),
            label = plugin.renderMessage("dialog-search-label"),
            initial = searchTerm ?: "",
            maxLength = maxOf(plugin.nameLength.last, searchTerm?.length ?: 0, 32),
            onSave = { input ->
                val trimmed = input.trim().takeIf { it.isNotEmpty() }
                WarpGui(plugin, player, savedState.copy(searchTerm = trimmed, page = 0)).open()
            },
            onCancel = {
                WarpGui(plugin, player, savedState).open()
            },
        )
    }

    private fun buildEmptyItem(): ItemStack = when {
        searchTerm != null -> menuItem(
            Material.SPYGLASS,
            plugin.renderMessage("gui-empty-search-title"),
            listOf(
                plugin.renderMessage("gui-empty-search-lore", "term" to searchTerm!!),
                plugin.renderMessage("gui-empty-search-hint"),
            ),
        )
        onlyOwn -> menuItem(
            Material.COMPASS,
            plugin.renderMessage("gui-empty-own-title"),
            listOf(plugin.renderMessage("gui-empty-hint")),
        )
        else -> menuItem(
            Material.COMPASS,
            plugin.renderMessage("gui-empty-all-title"),
            listOf(plugin.renderMessage("gui-empty-hint")),
        )
    }

    private fun buildWarpItem(warp: PlayerWarp): ItemStack {
        val lore = ArrayList<Component>(5)
        lore.add(parseLegacy(warp.description).colorIfAbsent(NamedTextColor.GRAY))
        lore.add(Component.empty())
        if (warp.ownerId == player.uniqueId) {
            lore.add(plugin.renderMessage("gui-owner-self"))
            lore.add(plugin.renderMessage("gui-click-tp"))
            lore.add(plugin.renderMessage("gui-click-edit"))
        } else {
            val ownerName = Bukkit.getOfflinePlayer(warp.ownerId).name ?: "?"
            lore.add(plugin.renderMessage("gui-owner-other", "owner" to ownerName))
            lore.add(plugin.renderMessage("gui-click-tp"))
            if (player.hasPermission("mkwarps.admin")) {
                lore.add(plugin.renderMessage("gui-click-edit-admin"))
            }
        }
        return warpIconItem(warp, parseLegacy(warp.name), lore)
    }

    private companion object {
        val BORDER_SLOTS = listOf(0..8, listOf(9, 17, 18, 26, 27, 35, 45, 53)).flatten()
        val DIVIDER_SLOTS = (36..44).toList()
        val WARP_SLOTS = listOf(10..16, 19..25, 28..34).flatten()
        const val SLOT_EMPTY = 22
        const val SLOT_FILTER = 46
        const val SLOT_RECIPE = 47
        const val SLOT_PREV = 48
        const val SLOT_PAGE_INFO = 49
        const val SLOT_NEXT = 50
        const val SLOT_SEARCH = 51
        const val SLOT_CLOSE = 52
    }
}

class WarpRecipeGui(
    plugin: MkWarpsPlugin,
    player: Player,
    private val returnState: WarpListState?,
) : PluginMenu(plugin, player, 6, plugin.renderMessage("gui-recipe-title")) {

    override fun redraw() {
        inventory.clear()

        val borderPane = fillerItem(Material.GRAY_STAINED_GLASS_PANE)
        for (slot in 0..44) {
            inventory.setItem(slot, borderPane)
        }
        val footerPane = fillerItem(Material.BLACK_STAINED_GLASS_PANE)
        for (slot in FOOTER_SLOTS) {
            inventory.setItem(slot, footerPane)
        }

        val grid = listOf(
            10 to Material.BLAZE_POWDER,
            11 to Material.ENDER_PEARL,
            12 to Material.BLAZE_POWDER,
            19 to Material.EMERALD_BLOCK,
            20 to Material.ENDER_PEARL,
            21 to Material.EMERALD_BLOCK,
            28 to Material.BLAZE_POWDER,
            29 to Material.ENDER_PEARL,
            30 to Material.BLAZE_POWDER,
        )
        for ((slot, material) in grid) {
            inventory.setItem(slot, ItemStack.of(material))
        }

        inventory.setItem(
            SLOT_TABLE,
            menuItem(
                Material.CRAFTING_TABLE,
                plugin.renderMessage("gui-recipe-table-name"),
                listOf(plugin.renderMessage("gui-recipe-table-lore")),
            ),
        )
        inventory.setItem(SLOT_RESULT, plugin.warpBlock.createWarpBlockItem())

        inventory.setItem(
            SLOT_BACK,
            if (returnState == null) {
                footerPane
            } else {
                menuItem(
                    Material.ARROW,
                    plugin.renderMessage("gui-back-name"),
                    listOf(plugin.renderMessage("gui-back-lore")),
                )
            },
        )
        inventory.setItem(
            SLOT_TIP,
            menuItem(
                Material.BOOK,
                plugin.renderMessage("gui-recipe-tip-name"),
                listOf(
                    plugin.renderMessage("gui-recipe-tip-1"),
                    plugin.renderMessage("gui-recipe-tip-2"),
                    plugin.renderMessage("gui-recipe-tip-3"),
                    plugin.renderMessage("gui-recipe-tip-4"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_CLOSE,
            menuItem(
                Material.BARRIER,
                plugin.renderMessage("gui-close-name"),
                listOf(plugin.renderMessage("gui-close-lore")),
            ),
        )
    }

    override fun handleClick(slot: Int, click: ClickType) {
        when (slot) {
            SLOT_BACK -> if (click.isLeftClick && returnState != null) {
                plugin.server.scheduler.runTask(plugin, Runnable {
                    if (player.isOnline) WarpGui(plugin, player, returnState).open()
                })
            }
            SLOT_CLOSE -> if (click.isLeftClick) player.closeInventory()
        }
    }

    private companion object {
        val FOOTER_SLOTS = listOf(45, 47, 48, 50, 51, 53)
        const val SLOT_TABLE = 23
        const val SLOT_RESULT = 25
        const val SLOT_BACK = 46
        const val SLOT_TIP = 49
        const val SLOT_CLOSE = 52
    }
}

class WarpEditGui(
    plugin: MkWarpsPlugin,
    player: Player,
    private val warp: PlayerWarp,
    private val returnState: WarpListState?,
) : PluginMenu(plugin, player, 4, plugin.renderMessage("gui-edit-title")) {

    val warpId: UUID
        get() = warp.id

    override val allowBottomInventory: Boolean = true

    override fun redraw() {
        inventory.clear()

        val borderPane = fillerItem(Material.GRAY_STAINED_GLASS_PANE)
        for (slot in BORDER_SLOTS) {
            inventory.setItem(slot, borderPane)
        }
        val footerPane = fillerItem(Material.BLACK_STAINED_GLASS_PANE)
        for (slot in FOOTER_SLOTS) {
            inventory.setItem(slot, footerPane)
        }

        inventory.setItem(
            SLOT_PREVIEW,
            warpIconItem(
                warp,
                parseLegacy(warp.name),
                listOf(
                    parseLegacy(warp.description).colorIfAbsent(NamedTextColor.GRAY),
                    Component.empty(),
                    locationComponent(warp.location),
                ),
            ),
        )
        inventory.setItem(
            SLOT_SYMBOL_LABEL,
            menuItem(
                Material.ITEM_FRAME,
                plugin.renderMessage("gui-edit-symbol-title"),
                listOf(
                    plugin.renderMessage("gui-edit-symbol-lore"),
                    plugin.renderMessage("gui-edit-symbol-take"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_NAME,
            menuItem(
                Material.NAME_TAG,
                plugin.renderMessage("gui-edit-name-title"),
                listOf(
                    parseLegacy(warp.name),
                    Component.empty(),
                    plugin.renderMessage("gui-edit-name-hint"),
                ),
            ),
        )
        inventory.setItem(SLOT_SYMBOL, warp.symbolItem?.clone())
        inventory.setItem(
            SLOT_DESCRIPTION,
            menuItem(
                Material.WRITABLE_BOOK,
                plugin.renderMessage("gui-edit-desc-title"),
                listOf(
                    parseLegacy(warp.description),
                    Component.empty(),
                    plugin.renderMessage("gui-edit-desc-hint"),
                ),
            ),
        )
        val deleteLore = buildList {
            if (warp.ownerId == player.uniqueId) {
                add(plugin.renderMessage("gui-edit-delete-refund"))
            }
            if (warp.symbolItem != null) {
                add(plugin.renderMessage("gui-edit-delete-refund-symbol"))
            }
            add(Component.empty())
            add(plugin.renderMessage("gui-edit-delete-hint"))
        }
        inventory.setItem(
            SLOT_DELETE,
            menuItem(Material.REDSTONE_BLOCK, plugin.renderMessage("gui-edit-delete-title"), deleteLore),
        )
        inventory.setItem(
            SLOT_BACK,
            if (returnState == null) {
                footerPane
            } else {
                menuItem(
                    Material.ARROW,
                    plugin.renderMessage("gui-back-name"),
                    listOf(plugin.renderMessage("gui-back-lore")),
                )
            },
        )
        inventory.setItem(
            SLOT_CLOSE,
            menuItem(
                Material.BARRIER,
                plugin.renderMessage("gui-close-name"),
                listOf(plugin.renderMessage("gui-close-lore")),
            ),
        )
    }

    override fun handleSlotClick(event: InventoryClickEvent) {
        if (event.rawSlot == SLOT_SYMBOL) {
            handleSymbolSlotClick(event)
            return
        }
        handleClick(event.rawSlot, event.click)
    }

    override fun handleBottomShiftClick(event: InventoryClickEvent) {
        val live = requireEditableWarp() ?: return
        if (live.symbolItem != null) return
        val clicked = event.currentItem ?: return
        if (clicked.isEmpty) return

        live.symbolItem = clicked.asOne()
        live.symbol = live.symbolItem!!.type
        if (clicked.amount <= 1) {
            event.currentItem = null
        } else {
            clicked.amount -= 1
        }
        plugin.saveWarps()
        plugin.refreshEditorsFor(live.id)
    }

    override fun handleClick(slot: Int, click: ClickType) {
        when (slot) {
            SLOT_BACK -> if (click.isLeftClick && returnState != null) {
                openListNextTick()
                return
            }
            SLOT_CLOSE -> if (click.isLeftClick) {
                player.closeInventory()
                return
            }
        }

        val current = requireEditableWarp() ?: return
        when (slot) {
            SLOT_NAME -> if (click.isLeftClick) openNameDialog(current)
            SLOT_DESCRIPTION -> if (click.isLeftClick) openDescriptionDialog(current)
            SLOT_DELETE -> if (click.isLeftClick) deleteWarp(current)
        }
    }

    private fun handleSymbolSlotClick(event: InventoryClickEvent) {
        val live = requireEditableWarp() ?: return
        val stored = live.symbolItem
        var mutated = false

        when (event.click) {
            ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT -> {
                if (stored != null && player.inventory.addItem(stored.clone()).isEmpty()) {
                    live.symbolItem = null
                    live.symbol = WarpBlock.BLOCK_MATERIAL
                    mutated = true
                }
            }
            ClickType.LEFT, ClickType.RIGHT -> {
                val cursor = event.view.cursor
                if (stored == null && !cursor.isEmpty) {
                    live.symbolItem = cursor.asOne()
                    live.symbol = live.symbolItem!!.type
                    if (cursor.amount <= 1) {
                        event.view.setCursor(ItemStack.empty())
                    } else {
                        cursor.amount -= 1
                        event.view.setCursor(cursor)
                    }
                    mutated = true
                } else if (stored != null && cursor.isEmpty) {
                    event.view.setCursor(stored.clone())
                    live.symbolItem = null
                    live.symbol = WarpBlock.BLOCK_MATERIAL
                    mutated = true
                } else if (stored != null && !cursor.isEmpty) {
                    if (cursor.amount == 1) {
                        event.view.setCursor(stored.clone())
                        live.symbolItem = cursor.asOne()
                        live.symbol = live.symbolItem!!.type
                        mutated = true
                    } else if (cursor.isSimilar(stored) && cursor.amount < cursor.maxStackSize) {
                        cursor.amount += 1
                        event.view.setCursor(cursor)
                        live.symbolItem = null
                        live.symbol = WarpBlock.BLOCK_MATERIAL
                        mutated = true
                    }
                }
            }
            ClickType.NUMBER_KEY -> {
                val hotbarSlot = event.hotbarButton
                if (hotbarSlot !in 0..8) return
                val hotbarItem = player.inventory.getItem(hotbarSlot)
                if (stored == null && hotbarItem != null && !hotbarItem.isEmpty) {
                    live.symbolItem = hotbarItem.asOne()
                    live.symbol = live.symbolItem!!.type
                    if (hotbarItem.amount <= 1) {
                        player.inventory.setItem(hotbarSlot, null)
                    } else {
                        hotbarItem.amount -= 1
                    }
                    mutated = true
                } else if (stored != null && (hotbarItem == null || hotbarItem.isEmpty)) {
                    player.inventory.setItem(hotbarSlot, stored.clone())
                    live.symbolItem = null
                    live.symbol = WarpBlock.BLOCK_MATERIAL
                    mutated = true
                } else if (stored != null && hotbarItem != null && !hotbarItem.isEmpty && hotbarItem.amount == 1) {
                    player.inventory.setItem(hotbarSlot, stored.clone())
                    live.symbolItem = hotbarItem.asOne()
                    live.symbol = live.symbolItem!!.type
                    mutated = true
                }
            }
            else -> return
        }

        if (mutated) {
            plugin.saveWarps()
            plugin.refreshEditorsFor(live.id)
        }
    }

    private fun requireEditableWarp(): PlayerWarp? {
        val current = plugin.warps.firstOrNull { it.id == warp.id }
        if (current == null) {
            plugin.sendMessage(player, "warp-deleted-elsewhere")
            openListNextTick()
            return null
        }
        if (current.ownerId != player.uniqueId && !player.hasPermission("mkwarps.admin")) {
            player.closeInventory()
            return null
        }
        return current
    }

    private fun openNameDialog(current: PlayerWarp) {
        openTextDialog(
            plugin = plugin,
            player = player,
            title = plugin.renderMessage("dialog-name-title"),
            label = plugin.renderMessage("dialog-name-label"),
            initial = current.name,
            maxLength = maxOf(plugin.nameLength.last * 3, current.name.length, 96),
            onSave = { input ->
                val live = requireEditableWarp() ?: return@openTextDialog
                val trimmed = input.trim()
                when (validateWarpName(trimmed, plugin.warps, live.id, plugin.nameLength)) {
                    NameValidation.INVALID_LENGTH -> plugin.sendMessage(
                        player,
                        "warp-name-length",
                        "min" to plugin.nameLength.first.toString(),
                        "max" to plugin.nameLength.last.toString(),
                    )
                    NameValidation.DUPLICATE -> plugin.sendMessage(player, "warp-name-taken")
                    NameValidation.VALID -> {
                        live.name = trimmed
                        plugin.saveWarps()
                        plugin.refreshEditorsFor(live.id)
                        plugin.sendMessage(player, "warp-name-updated", "warp" to live.plainName)
                    }
                }
                WarpEditGui(plugin, player, live, returnState).open()
            },
            onCancel = {
                WarpEditGui(plugin, player, current, returnState).open()
            },
        )
    }

    private fun openDescriptionDialog(current: PlayerWarp) {
        openTextDialog(
            plugin = plugin,
            player = player,
            title = plugin.renderMessage("dialog-desc-title"),
            label = plugin.renderMessage("dialog-desc-label"),
            initial = current.description,
            maxLength = 128,
            onSave = { input ->
                val live = requireEditableWarp() ?: return@openTextDialog
                val trimmed = input.trim()
                if (!validateWarpDescription(trimmed)) {
                    plugin.sendMessage(player, "warp-description-length")
                } else {
                    live.description = trimmed
                    plugin.saveWarps()
                    plugin.refreshEditorsFor(live.id)
                    plugin.sendMessage(player, "warp-description-updated")
                }
                WarpEditGui(plugin, player, live, returnState).open()
            },
            onCancel = {
                WarpEditGui(plugin, player, current, returnState).open()
            },
        )
    }

    private fun deleteWarp(current: PlayerWarp) {
        if (!plugin.removeWarp(current)) {
            plugin.sendMessage(player, "warp-deleted-elsewhere")
            openListNextTick()
            return
        }
        plugin.closeEditorsFor(current.id, except = player.uniqueId)
        val storedSymbol = current.symbolItem
        current.symbolItem = null
        plugin.saveWarps()

        current.blockPos?.let { pos ->
            plugin.server.getWorld(pos.worldName)?.let { world ->
                world.getChunkAtAsync(pos.x shr 4, pos.z shr 4, false).thenAccept { chunk ->
                    if (chunk == null) return@thenAccept
                    val clearBlock = Runnable {
                        val b = world.getBlockAt(pos.x, pos.y, pos.z)
                        if (b.type == WarpBlock.BLOCK_MATERIAL) {
                            b.type = Material.AIR
                        }
                    }
                    if (Bukkit.isPrimaryThread()) {
                        clearBlock.run()
                    } else {
                        plugin.server.scheduler.runTask(plugin, clearBlock)
                    }
                }
            }
        }

        storedSymbol?.let { giveOrDrop(it) }
        if (current.ownerId == player.uniqueId) {
            giveOrDrop(plugin.warpBlock.createWarpBlockItem())
        }
        plugin.sendMessage(player, "warp-deleted", "warp" to current.plainName)
        openListNextTick()
    }

    private fun giveOrDrop(item: ItemStack) {
        player.inventory.addItem(item).values.forEach { overflow ->
            player.world.dropItemNaturally(player.location, overflow)
        }
    }

    /** Returns to the list it came from; an editor opened from the block itself just closes. */
    private fun openListNextTick() {
        plugin.server.scheduler.runTask(plugin, Runnable {
            if (!player.isOnline) return@Runnable
            if (returnState != null) WarpGui(plugin, player, returnState).open() else player.closeInventory()
        })
    }

    private companion object {
        val BORDER_SLOTS = listOf(0..3, 5..12, 14..19, listOf(21, 23, 25, 26)).flatten()
        val FOOTER_SLOTS = listOf(27, 29, 30, 32, 33, 35)
        const val SLOT_PREVIEW = 4
        const val SLOT_SYMBOL_LABEL = 13
        const val SLOT_NAME = 20
        const val SLOT_SYMBOL = 22
        const val SLOT_DESCRIPTION = 24
        const val SLOT_BACK = 28
        const val SLOT_DELETE = 31
        const val SLOT_CLOSE = 34
    }
}

private fun openTextDialog(
    plugin: MkWarpsPlugin,
    player: Player,
    title: Component,
    label: Component,
    initial: String,
    maxLength: Int,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val oneShot = ClickCallback.Options.builder().uses(1).build()
    val saveButton = ActionButton.builder(plugin.renderMessage("dialog-save"))
        .width(120)
        .action(
            DialogAction.customClick(
                { response, _ ->
                    val value = response.getText("value") ?: ""
                    plugin.server.scheduler.runTask(plugin, Runnable {
                        if (player.isOnline) onSave(value)
                    })
                },
                oneShot,
            ),
        )
        .build()
    val cancelButton = ActionButton.builder(plugin.renderMessage("dialog-cancel"))
        .width(120)
        .action(
            DialogAction.customClick(
                { _, _ ->
                    plugin.server.scheduler.runTask(plugin, Runnable {
                        if (player.isOnline) onCancel()
                    })
                },
                oneShot,
            ),
        )
        .build()

    val dialog = Dialog.create { factory ->
        factory.empty()
            .base(
                DialogBase.builder(title)
                    .canCloseWithEscape(true)
                    .pause(false)
                    .afterAction(DialogBase.DialogAfterAction.CLOSE)
                    .inputs(
                        listOf(
                            DialogInput.text("value", label)
                                .initial(initial)
                                .maxLength(maxLength)
                                .width(300)
                                .build(),
                        ),
                    )
                    .build(),
            )
            .type(DialogType.confirmation(saveButton, cancelButton))
    }

    player.closeInventory()
    plugin.server.scheduler.runTask(plugin, Runnable {
        if (player.isOnline) player.showDialog(dialog)
    })
}

private fun locationComponent(loc: WarpLocation): Component = Component.text(
    "${loc.worldName} (${floor(loc.x).toInt()}, ${floor(loc.y).toInt()}, ${floor(loc.z).toInt()})",
    NamedTextColor.GRAY,
)

private fun fillerItem(material: Material): ItemStack =
    ItemStack.of(material).apply { setData(DataComponentTypes.TOOLTIP_DISPLAY, HIDE_ALL_TOOLTIP) }

private fun warpIconItem(warp: PlayerWarp, name: Component, lore: List<Component> = emptyList()): ItemStack {
    val item = warp.symbolItem?.asOne() ?: ItemStack.of(sanitizeSymbol(warp.symbol))
    return styleMenuItem(item, name, lore)
}

private fun menuItem(
    material: Material,
    name: Component,
    lore: List<Component> = emptyList(),
    glint: Boolean = false,
): ItemStack {
    val item = styleMenuItem(ItemStack.of(material), name, lore)
    if (glint) {
        item.setData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true)
    }
    return item
}

private fun styleMenuItem(item: ItemStack, name: Component, lore: List<Component>): ItemStack {
    val meta = item.itemMeta
    meta.displayName(name.nonItalic().colorIfAbsent(NamedTextColor.WHITE))
    if (lore.isNotEmpty()) {
        meta.lore(lore.map { it.nonItalic().colorIfAbsent(NamedTextColor.GRAY) })
    }
    item.itemMeta = meta
    item.setData(DataComponentTypes.TOOLTIP_DISPLAY, HIDDEN_ICON_TOOLTIPS)
    return item
}

private fun Component.nonItalic(): Component = decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
