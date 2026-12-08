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
) : PluginMenu(plugin, player, 6, mm("<dark_aqua>Warpy graczy</dark_aqua>")) {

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
                mm(if (onlyOwn) "<aqua>Filtr: <white>tylko Twoje</white></aqua>" else "<gray>Filtr: <white>wszystkie</white></gray>"),
                listOf(
                    Component.empty(),
                    mm("<dark_gray>▸ <gray>LPM</gray> przełącz filtr</dark_gray>"),
                ),
                glint = onlyOwn,
            ),
        )
        inventory.setItem(
            SLOT_ADD,
            menuItem(
                Material.EMERALD,
                mm("<green>Dodaj nowy warp</green>"),
                listOf(
                    mm("<gray>Koszt: <white>2 bloki szmaragdu</white></gray>"),
                    Component.empty(),
                    mm("<dark_gray>▸ <gray>LPM</gray> utwórz w tym miejscu</dark_gray>"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_PREV,
            menuItem(
                Material.ARROW,
                mm(if (page > 0) "<aqua>← Poprzednia strona</aqua>" else "<dark_gray>← Poprzednia strona</dark_gray>"),
                listOf(
                    mm(
                        if (page > 0) {
                            "<dark_gray>▸ <gray>LPM</gray> strona $page z $totalPages</dark_gray>"
                        } else {
                            "<dark_gray>Pierwsza strona</dark_gray>"
                        },
                    ),
                ),
            ),
        )
        inventory.setItem(
            SLOT_PAGE_INFO,
            menuItem(
                Material.BOOK,
                mm("<aqua>Strona <white>${page + 1}</white><dark_gray>/</dark_gray><white>$totalPages</white></aqua>"),
                listOf(mm("<gray>Warpów: <white>${paged.totalMatches}</white></gray>")),
            ),
        )
        inventory.setItem(
            SLOT_NEXT,
            menuItem(
                Material.ARROW,
                mm(if (page + 1 < totalPages) "<aqua>Następna strona →</aqua>" else "<dark_gray>Następna strona →</dark_gray>"),
                listOf(
                    mm(
                        if (page + 1 < totalPages) {
                            "<dark_gray>▸ <gray>LPM</gray> strona ${page + 2} z $totalPages</dark_gray>"
                        } else {
                            "<dark_gray>Ostatnia strona</dark_gray>"
                        },
                    ),
                ),
            ),
        )
        val termComponent = if (searchTerm != null) {
            Component.text(searchTerm!!, NamedTextColor.WHITE)
        } else {
            Component.text("brak", NamedTextColor.DARK_GRAY)
        }
        inventory.setItem(
            SLOT_SEARCH,
            menuItem(
                Material.SPYGLASS,
                mm("<aqua>Wyszukaj</aqua>"),
                listOf(
                    Component.text("Hasło: ", NamedTextColor.GRAY).append(termComponent),
                    Component.empty(),
                    mm("<dark_gray>▸ <gray>LPM</gray> wpisz hasło</dark_gray>"),
                    mm("<dark_gray>▸ <gray>PPM</gray> wyczyść</dark_gray>"),
                ),
                glint = searchTerm != null,
            ),
        )
        inventory.setItem(
            SLOT_CLOSE,
            menuItem(
                Material.BARRIER,
                mm("<red>Zamknij</red>"),
                listOf(mm("<dark_gray>▸ <gray>LPM</gray> opuść menu</dark_gray>")),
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
            title = mm("<aqua>Wyszukaj warp</aqua>"),
            label = mm("<gray>Podaj hasło wyszukiwania:</gray>"),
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
            mm("<gray>Brak pasujących warpów</gray>"),
            listOf(
                Component.text("Brak wyników dla: \"${searchTerm!!}\"", NamedTextColor.DARK_GRAY),
                mm("<dark_gray>Kliknij PPM na wyszukiwarkę, aby wyczyścić</dark_gray>"),
            ),
        )
        onlyOwn -> menuItem(
            Material.COMPASS,
            mm("<gray>Nie masz jeszcze warpów</gray>"),
            listOf(mm("<dark_gray>Użyj przycisku poniżej, aby utworzyć warp</dark_gray>")),
        )
        else -> menuItem(
            Material.COMPASS,
            mm("<gray>Brak warpów graczy</gray>"),
            listOf(mm("<dark_gray>Użyj przycisku poniżej, aby utworzyć pierwszy warp</dark_gray>")),
        )
    }

    private fun buildWarpItem(warp: PlayerWarp): ItemStack {
        val lore = ArrayList<Component>(5)
        lore.add(parseLegacy(warp.description).colorIfAbsent(NamedTextColor.GRAY))
        lore.add(Component.empty())
        if (warp.ownerId == player.uniqueId) {
            lore.add(mm("<green>Twój warp</green>"))
            lore.add(mm("<dark_gray>▸ <aqua>LPM</aqua> teleportuj</dark_gray>"))
            lore.add(mm("<dark_gray>▸ <gray>PPM</gray> edytuj</dark_gray>"))
        } else {
            val ownerName = Bukkit.getOfflinePlayer(warp.ownerId).name ?: "?"
            lore.add(Component.text("Gracza ", NamedTextColor.GRAY).append(Component.text(ownerName, NamedTextColor.WHITE)))
            lore.add(mm("<dark_gray>▸ <aqua>LPM</aqua> teleportuj</dark_gray>"))
            if (player.hasPermission("mkwarps.admin")) {
                lore.add(mm("<dark_gray>▸ <gold>PPM</gold> edytuj (admin)</dark_gray>"))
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
) : PluginMenu(plugin, player, 3, mm("<dark_aqua>Edycja warpa</dark_aqua>")) {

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
                mm("<aqua>Nazwa warpa</aqua>"),
                listOf(
                    parseLegacy(warp.name),
                    Component.empty(),
                    mm("<dark_gray>▸ <gray>LPM</gray> zmień nazwę</dark_gray>"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_SYMBOL,
            menuItem(
                sanitizeSymbol(warp.symbol),
                mm("<aqua>Symbol warpa</aqua>"),
                listOf(
                    Component.text(warp.symbol.name, NamedTextColor.GRAY),
                    Component.empty(),
                    mm("<dark_gray>▸ <gray>LPM</gray> wpisz materiał</dark_gray>"),
                    mm("<dark_gray>▸ <gray>PPM</gray> użyj przedmiotu w ręce</dark_gray>"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_LOCATION,
            menuItem(
                Material.COMPASS,
                mm("<aqua>Lokalizacja</aqua>"),
                listOf(
                    locLine,
                    Component.empty(),
                    mm("<dark_gray>▸ <gray>LPM</gray> ustaw na obecną pozycję</dark_gray>"),
                ),
            ),
        )
        inventory.setItem(
            SLOT_DESCRIPTION,
            menuItem(
                Material.WRITABLE_BOOK,
                mm("<aqua>Opis warpa</aqua>"),
                listOf(
                    parseLegacy(warp.description),
                    Component.empty(),
                    mm("<dark_gray>▸ <gray>LPM</gray> zmień opis</dark_gray>"),
                ),
            ),
        )
        val deleteLore = buildList {
            if (warp.ownerId == player.uniqueId) {
                add(mm("<gray>Zwraca <white>2 bloki szmaragdu</white></gray>"))
            }
            add(Component.empty())
            add(mm("<dark_gray>▸ <red>LPM</red> usuń na stałe</dark_gray>"))
        }
        inventory.setItem(
            SLOT_DELETE,
            menuItem(Material.REDSTONE_BLOCK, mm("<red>Usuń warp</red>"), deleteLore),
        )
        inventory.setItem(
            SLOT_BACK,
            menuItem(
                Material.ARROW,
                mm("<aqua>← Powrót</aqua>"),
                listOf(mm("<dark_gray>▸ <gray>LPM</gray> wróć do listy</dark_gray>")),
            ),
        )
        inventory.setItem(
            SLOT_CLOSE,
            menuItem(
                Material.BARRIER,
                mm("<red>Zamknij</red>"),
                listOf(mm("<dark_gray>▸ <gray>LPM</gray> opuść menu</dark_gray>")),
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
            title = mm("<aqua>Nazwa warpa</aqua>"),
            label = mm("<gray>Podaj nową nazwę warpa:</gray>"),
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
            title = mm("<aqua>Opis warpa</aqua>"),
            label = mm("<gray>Podaj nowy opis warpa:</gray>"),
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
            title = mm("<aqua>Symbol warpa</aqua>"),
            label = mm("<gray>Podaj symbol warpa (np. DIAMOND, COMPASS):</gray>"),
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
        redraw()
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
        val BORDER_SLOTS = listOf(0..3, 5..8, listOf(10, 12, 14, 16)).flatten()
        val FOOTER_SLOTS = listOf(18, 20, 21, 22, 23, 24, 26)
        const val SLOT_PREVIEW = 4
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
