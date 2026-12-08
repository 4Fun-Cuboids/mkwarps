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

    override fun getInventory(): Inventory = inv

    fun open() {
        redraw()
        player.openInventory(inv)
    }

    abstract fun redraw()

    abstract fun handleClick(slot: Int, click: ClickType)
}

class MenuListener : Listener {

    @EventHandler
    fun onInventoryClick(event: InventoryClickEvent) {
        val menu = event.inventory.holder as? PluginMenu ?: return
        event.isCancelled = true
        if (event.clickedInventory === event.inventory) {
            menu.handleClick(event.rawSlot, event.click)
        }
    }

    @EventHandler
    fun onInventoryDrag(event: InventoryDragEvent) {
        if (event.inventory.holder is PluginMenu) {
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
            maxLength = 32,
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
        return menuItem(sanitizeSymbol(warp.symbol), parseLegacy(warp.name), lore)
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
    private val returnState: WarpListState,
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
            menuItem(
                Material.ARROW,
                plugin.renderMessage("gui-back-name"),
                listOf(plugin.renderMessage("gui-back-lore")),
            ),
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
            SLOT_BACK -> if (click.isLeftClick) {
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
) : PluginMenu(plugin, player, 3, plugin.renderMessage("gui-edit-title")) {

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

        val locLine = locationComponent(warp.location)
        inventory.setItem(
            SLOT_PREVIEW,
            menuItem(
                sanitizeSymbol(warp.symbol),
                parseLegacy(warp.name),
                listOf(
                    parseLegacy(warp.description).colorIfAbsent(NamedTextColor.GRAY),
                    Component.empty(),
                    locLine,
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
        inventory.setItem(
            SLOT_SYMBOL,
            menuItem(
                sanitizeSymbol(warp.symbol),
                plugin.renderMessage("gui-edit-symbol-title"),
                listOf(
                    Component.text(warp.symbol.name, NamedTextColor.GRAY),
                    Component.empty(),
                    plugin.renderMessage("gui-edit-symbol-lpm"),
                    plugin.renderMessage("gui-edit-symbol-ppm"),
                ),
            ),
        )
        val deleteLore = buildList {
            if (warp.ownerId == player.uniqueId) {
                add(plugin.renderMessage("gui-edit-delete-refund"))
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
            menuItem(
                Material.ARROW,
                plugin.renderMessage("gui-back-name"),
                listOf(plugin.renderMessage("gui-back-lore")),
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
            SLOT_BACK -> if (click.isLeftClick) {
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
            SLOT_SYMBOL -> when {
                click.isLeftClick -> openSymbolDialog(current)
                click.isRightClick -> setSymbolFromHand(current)
            }
            SLOT_DELETE -> if (click.isLeftClick) deleteWarp(current)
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
            maxLength = 64,
            onSave = { input ->
                val live = requireEditableWarp() ?: return@openTextDialog
                val trimmed = input.trim()
                when (validateWarpName(trimmed, plugin.warps, live.id)) {
                    NameValidation.INVALID_LENGTH -> plugin.sendMessage(player, "warp-name-length")
                    NameValidation.DUPLICATE -> plugin.sendMessage(player, "warp-name-taken")
                    NameValidation.VALID -> {
                        live.name = trimmed
                        plugin.saveWarps()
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
                    plugin.sendMessage(player, "warp-description-updated")
                }
                WarpEditGui(plugin, player, live, returnState).open()
            },
            onCancel = {
                WarpEditGui(plugin, player, current, returnState).open()
            },
        )
    }

    private fun openSymbolDialog(current: PlayerWarp) {
        openTextDialog(
            plugin = plugin,
            player = player,
            title = plugin.renderMessage("dialog-symbol-title"),
            label = plugin.renderMessage("dialog-symbol-label"),
            initial = current.symbol.name,
            maxLength = 64,
            onSave = { input ->
                val live = requireEditableWarp() ?: return@openTextDialog
                val parsed = parseSymbol(input)
                if (parsed == null) {
                    plugin.sendMessage(player, "warp-symbol-invalid", "input" to input.trim())
                } else {
                    live.symbol = parsed
                    plugin.saveWarps()
                    plugin.sendMessage(player, "warp-symbol-updated", "symbol" to parsed.name)
                }
                WarpEditGui(plugin, player, live, returnState).open()
            },
            onCancel = {
                WarpEditGui(plugin, player, current, returnState).open()
            },
        )
    }

    private fun setSymbolFromHand(current: PlayerWarp) {
        val hand = player.inventory.itemInMainHand.type
        if (!DEFAULT_SYMBOL_CHECK(hand)) return
        current.symbol = hand
        plugin.saveWarps()
        redraw()
        plugin.sendMessage(player, "warp-symbol-updated", "symbol" to hand.name)
    }

    private fun deleteWarp(current: PlayerWarp) {
        if (!plugin.removeWarp(current)) {
            plugin.sendMessage(player, "warp-deleted-elsewhere")
            openListNextTick()
            return
        }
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

        if (current.ownerId == player.uniqueId) {
            val refund = plugin.warpBlock.createWarpBlockItem()
            player.inventory.addItem(refund).values.forEach { overflow ->
                player.world.dropItemNaturally(player.location, overflow)
            }
        }
        plugin.sendMessage(player, "warp-deleted", "warp" to current.plainName)
        openListNextTick()
    }

    private fun openListNextTick() {
        plugin.server.scheduler.runTask(plugin, Runnable {
            if (player.isOnline) WarpGui(plugin, player, returnState ?: WarpListState()).open()
        })
    }

    private companion object {
        val BORDER_SLOTS = listOf(0..3, 5..8, listOf(9, 11, 13, 15, 17)).flatten()
        val FOOTER_SLOTS = listOf(18, 20, 21, 22, 23, 24, 26)
        const val SLOT_PREVIEW = 4
        const val SLOT_NAME = 10
        const val SLOT_DESCRIPTION = 12
        const val SLOT_SYMBOL = 14
        const val SLOT_DELETE = 16
        const val SLOT_BACK = 19
        const val SLOT_CLOSE = 25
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

private fun menuItem(
    material: Material,
    name: Component,
    lore: List<Component> = emptyList(),
    glint: Boolean = false,
): ItemStack {
    val item = ItemStack.of(material)
    val meta = item.itemMeta
    meta.displayName(name.nonItalic().colorIfAbsent(NamedTextColor.WHITE))
    if (lore.isNotEmpty()) {
        meta.lore(lore.map { it.nonItalic().colorIfAbsent(NamedTextColor.GRAY) })
    }
    item.itemMeta = meta
    item.setData(DataComponentTypes.TOOLTIP_DISPLAY, HIDDEN_ICON_TOOLTIPS)
    if (glint) {
        item.setData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true)
    }
    return item
}

private fun Component.nonItalic(): Component = decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
