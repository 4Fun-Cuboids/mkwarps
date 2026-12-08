package com.mkwarps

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
) : PluginMenu(plugin, player, 6, Component.text("Warpy graczy")) {

    private var onlyOwn = initialState.onlyOwn
    private var searchTerm = initialState.searchTerm
    private var page = initialState.page
    private var totalPages = 1
    private var displayedWarps: List<PlayerWarp> = emptyList()

    private fun currentState() = WarpListState(onlyOwn, searchTerm, page)

    override fun redraw() {
        inventory.clear()

        val ownerFilter = if (onlyOwn) player.uniqueId else null
        val paged = filterAndPage(plugin.warps, ownerFilter, searchTerm, page, WARP_SLOTS.size)
        page = paged.page
        totalPages = paged.totalPages
        displayedWarps = paged.items

        for ((index, warp) in displayedWarps.withIndex()) {
            inventory.setItem(WARP_SLOTS[index], buildWarpItem(warp))
        }

        inventory.setItem(
            SLOT_FILTER,
            menuItem(
                if (onlyOwn) Material.STRING else Material.COBWEB,
                Component.text(if (onlyOwn) "Pokazuję tylko twoje warpy" else "Pokazuję wszystkie warpy"),
                listOf(Component.text("Kliknij LPM by zmienić")),
            ),
        )
        inventory.setItem(
            SLOT_ADD,
            menuItem(
                Material.GREEN_WOOL,
                Component.text("Dodaj nowy warp"),
                listOf(Component.text("Kliknij LPM by użyć")),
            ),
        )
        inventory.setItem(
            SLOT_PREV,
            menuItem(
                Material.ARROW,
                Component.text("Przewiń w lewo"),
                listOf(mm(if (page == 0) "<red>Pierwsza strona</red>" else "Kliknij by przewinąć")),
            ),
        )
        inventory.setItem(
            SLOT_PAGE_INFO,
            menuItem(
                Material.PAPER,
                Component.text("Aktualna strona"),
                listOf(Component.text("Numer ${page + 1}")),
            ),
        )
        inventory.setItem(
            SLOT_NEXT,
            menuItem(
                Material.ARROW,
                Component.text("Przewiń w prawo"),
                listOf(mm(if (page + 1 < totalPages) "Kliknij by przewinąć" else "<red>Ostatnia strona</red>")),
            ),
        )
        inventory.setItem(
            SLOT_SEARCH,
            menuItem(
                Material.NAME_TAG,
                Component.text("Wyszukaj"),
                listOf(
                    Component.text("LPM by wyszukać"),
                    Component.text("PPM by zresetować"),
                    Component.text("Obecne hasło: ${searchTerm ?: "brak"}"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_CLOSE,
            menuItem(
                Material.BARRIER,
                Component.text("Wyjdź"),
                listOf(Component.text("Kliknij by opuścić menu")),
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
            SLOT_ADD -> if (click.isLeftClick) createWarp()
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
            player.sendMessage(mm("<red>Ten warp został już usunięty</red>"))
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

    private fun createWarp() {
        val cost = ItemStack.of(Material.EMERALD_BLOCK)
        if (!player.inventory.containsAtLeast(cost, 2)) {
            player.sendMessage(Component.text("Do założenia warpa potrzeba 2 bloków emeraldów"))
            return
        }
        player.inventory.removeItem(ItemStack.of(Material.EMERALD_BLOCK, 2))

        val newWarp = PlayerWarp(
            id = UUID.randomUUID(),
            name = nextDefaultWarpName(player.name, plugin.warps),
            description = "Zmień opis w menu edycji!",
            symbol = sanitizeSymbol(player.inventory.itemInMainHand.type),
            location = WarpLocation.from(player.location),
            ownerId = player.uniqueId,
        )
        plugin.warps.add(newWarp)
        redraw()
        player.sendMessage(mm("<green>Utworzono nowy warp, kliknij na niego prawym by edytować.</green>"))
    }

    private fun openSearchDialog() {
        val savedState = currentState()
        openTextDialog(
            plugin = plugin,
            player = player,
            title = Component.text("Wyszukaj warp"),
            label = Component.text("Podaj hasło wyszukiwania:"),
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

    private fun buildWarpItem(warp: PlayerWarp): ItemStack {
        val lore = ArrayList<Component>(4)
        lore.add(parseLegacy(warp.description))
        if (warp.ownerId == player.uniqueId) {
            lore.add(mm("<gray>Twój warp</gray>"))
            lore.add(mm("<dark_gray>LPM by przeteleportować</dark_gray>"))
            lore.add(mm("<dark_gray>PPM by edytować</dark_gray>"))
        } else {
            val ownerName = Bukkit.getOfflinePlayer(warp.ownerId).name ?: "?"
            lore.add(Component.text("Gracza $ownerName", NamedTextColor.GRAY))
            lore.add(mm("<dark_gray>LPM by przeteleportować</dark_gray>"))
            if (player.hasPermission("mkwarps.admin")) {
                lore.add(mm("<dark_gray>PPM by edytować (jako admin)</dark_gray>"))
            }
        }
        return menuItem(sanitizeSymbol(warp.symbol), parseLegacy(warp.name), lore)
    }

    private companion object {
        val WARP_SLOTS = listOf(10..16, 19..25, 28..34).flatten()
        const val SLOT_FILTER = 46
        const val SLOT_ADD = 47
        const val SLOT_PREV = 48
        const val SLOT_PAGE_INFO = 49
        const val SLOT_NEXT = 50
        const val SLOT_SEARCH = 51
        const val SLOT_CLOSE = 52
    }
}

class WarpEditGui(
    plugin: MkWarpsPlugin,
    player: Player,
    private val warp: PlayerWarp,
    private val returnState: WarpListState,
) : PluginMenu(plugin, player, 3, Component.text("Edycja warpa")) {

    override fun redraw() {
        inventory.clear()

        inventory.setItem(
            SLOT_NAME,
            menuItem(
                Material.PAPER,
                Component.text("Nazwa twojego warpa"),
                listOf(parseLegacy(warp.name), mm("<white>LPM by edytować</white>")),
            ),
        )
        inventory.setItem(
            SLOT_SYMBOL,
            menuItem(
                sanitizeSymbol(warp.symbol),
                Component.text("Symbol twojego warpa"),
                listOf(
                    Component.text(warp.symbol.name),
                    mm("<white>LPM by edytować</white>"),
                    mm("<white>PPM by ustawić na trzymany przedmiot</white>"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_LOCATION,
            menuItem(
                Material.COMPASS,
                Component.text("Lokalizacja twojego warpa"),
                listOf(mm("<white>LPM by ustawić na obecną</white>")),
            ),
        )
        inventory.setItem(
            SLOT_DESCRIPTION,
            menuItem(
                Material.FEATHER,
                Component.text("Opis twojego warpa"),
                listOf(parseLegacy(warp.description), mm("<white>LPM by edytować</white>")),
            ),
        )
        inventory.setItem(
            SLOT_DELETE,
            menuItem(Material.REDSTONE_BLOCK, Component.text("Usuń warpa")),
        )
        inventory.setItem(
            SLOT_BACK,
            menuItem(
                Material.ARROW,
                Component.text("Powrót do poprzedniego menu"),
                listOf(mm("<white>Kliknij by wrócić do menu głównego</white>")),
            ),
        )
        inventory.setItem(
            SLOT_CLOSE,
            menuItem(
                Material.BARRIER,
                mm("<red>Wyjdź</red>"),
                listOf(mm("<white>Kliknij by opuścić menu</white>")),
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
            SLOT_LOCATION -> if (click.isLeftClick) updateLocation(current)
            SLOT_DELETE -> if (click.isLeftClick) deleteWarp(current)
        }
    }

    private fun requireEditableWarp(): PlayerWarp? {
        val current = plugin.warps.firstOrNull { it.id == warp.id }
        if (current == null) {
            player.sendMessage(mm("<red>Ten warp został już usunięty</red>"))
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
            title = Component.text("Nazwa warpa"),
            label = Component.text("Podaj nową nazwę warpa:"),
            initial = current.name,
            maxLength = 64,
            onSave = { input ->
                val live = requireEditableWarp() ?: return@openTextDialog
                val trimmed = input.trim()
                when (validateWarpName(trimmed, plugin.warps, live.id)) {
                    NameValidation.INVALID_LENGTH -> player.sendMessage(
                        mm("<red>Nazwa ma nieprawidłową długość, dozwolona ma od 3 do 16 znaków</red>"),
                    )
                    NameValidation.DUPLICATE -> player.sendMessage(
                        mm("<red>Istnieje już warp o tej nazwie</red>"),
                    )
                    NameValidation.VALID -> {
                        live.name = trimmed
                        player.sendMessage(mm("<green>Ustawiono nową nazwę warpa</green>"))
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
            title = Component.text("Opis warpa"),
            label = Component.text("Podaj nowy opis warpa:"),
            initial = current.description,
            maxLength = 128,
            onSave = { input ->
                val live = requireEditableWarp() ?: return@openTextDialog
                val trimmed = input.trim()
                if (!validateWarpDescription(trimmed)) {
                    player.sendMessage(mm("<red>Opis ma nieprawidłową długość, dozwolona ma od 3 do 40 znaków</red>"))
                } else {
                    live.description = trimmed
                    player.sendMessage(mm("<green>Ustawiono nowy opis warpa!</green>"))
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
            title = Component.text("Symbol warpa"),
            label = Component.text("Podaj symbol warpa:"),
            initial = current.symbol.name,
            maxLength = 64,
            onSave = { input ->
                val live = requireEditableWarp() ?: return@openTextDialog
                val parsed = parseSymbol(input)
                if (parsed == null) {
                    player.sendMessage(Component.text("Nie znaleziono symbolu o nazwie ${input.trim()}", NamedTextColor.RED))
                } else {
                    live.symbol = parsed
                    player.sendMessage(mm("<green>Ustawiono nowy symbol warpa</green>"))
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
        redraw()
        player.sendMessage(mm("<green>Ustawiono nowy symbol warpa</green>"))
    }

    private fun updateLocation(current: PlayerWarp) {
        current.location = WarpLocation.from(player.location)
        player.sendMessage(mm("<green>Ustawiono nową lokalizację warpa</green>"))
    }

    private fun deleteWarp(current: PlayerWarp) {
        if (!plugin.warps.remove(current)) {
            player.sendMessage(mm("<red>Ten warp został już usunięty</red>"))
            openListNextTick()
            return
        }
        if (current.ownerId == player.uniqueId) {
            val refund = ItemStack.of(Material.EMERALD_BLOCK, 2)
            player.inventory.addItem(refund).values.forEach { overflow ->
                player.world.dropItemNaturally(player.location, overflow)
            }
        }
        player.sendMessage(mm("<green>Usunięto warpa</green>"))
        openListNextTick()
    }

    private fun openListNextTick() {
        plugin.server.scheduler.runTask(plugin, Runnable {
            if (player.isOnline) WarpGui(plugin, player, returnState).open()
        })
    }

    private companion object {
        const val SLOT_NAME = 9
        const val SLOT_SYMBOL = 11
        const val SLOT_LOCATION = 13
        const val SLOT_DESCRIPTION = 15
        const val SLOT_DELETE = 17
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
    val saveButton = ActionButton.builder(mm("<green>Zapisz</green>"))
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
    val cancelButton = ActionButton.builder(mm("<red>Anuluj</red>"))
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

private fun menuItem(material: Material, name: Component, lore: List<Component> = emptyList()): ItemStack {
    val item = ItemStack.of(material)
    val meta = item.itemMeta
    meta.displayName(name.nonItalic())
    if (lore.isNotEmpty()) {
        meta.lore(lore.map { it.nonItalic() })
    }
    item.itemMeta = meta
    return item
}

private fun Component.nonItalic(): Component = decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
