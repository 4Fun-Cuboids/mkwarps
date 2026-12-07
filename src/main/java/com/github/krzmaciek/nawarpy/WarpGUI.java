// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import java.util.Iterator;
import java.util.HashMap;
import java.util.List;
import java.util.ListIterator;
import me.lucko.helper.menu.Item;
import org.bukkit.conversations.Conversable;
import org.bukkit.conversations.Prompt;
import org.bukkit.plugin.Plugin;
import org.bukkit.conversations.ConversationFactory;
import org.bukkit.event.inventory.ClickType;
import java.util.LinkedList;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import java.util.ArrayList;
import me.lucko.helper.item.ItemStackBuilder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import me.lucko.helper.menu.scheme.MenuPopulator;
import me.lucko.helper.menu.scheme.MenuScheme;
import me.lucko.helper.menu.Gui;

public class WarpGUI extends Gui
{
    private static final MenuScheme warps;
    private static final MenuScheme bottomMenu;
    private boolean onlyOwn;
    String searchTerm;
    private final int pageSize;
    private int page;
    MenuPopulator warpsPopulator;
    
    public WarpGUI(final Player player) {
        super(player, 6, "Warpy graczy");
        this.onlyOwn = false;
        this.searchTerm = null;
        this.pageSize = WarpGUI.warps.getMaskedIndexes().size();
        this.page = 0;
        this.warpsPopulator = WarpGUI.warps.newPopulator((Gui)this);
    }
    
    public void redraw() {
        int skipped = 0;
        final Item emptyItem = ItemStackBuilder.of(Material.AIR).buildItem().build();
        this.warpsPopulator.reset();
        final ListIterator<PlayerWarp> warpsIterator = NaWarpy.playerWarps.listIterator(this.page * this.pageSize);
        while (warpsIterator.hasNext() && warpsIterator.nextIndex() < (this.page + 1) * this.pageSize + skipped) {
            final PlayerWarp playerWarp = warpsIterator.next();
            if ((this.onlyOwn && !playerWarp.ownerID.equals(this.getPlayer().getUniqueId())) || (this.searchTerm != null && !playerWarp.name.toLowerCase().contains(this.searchTerm))) {
                ++skipped;
            }
            else {
                final List<String> loreList = new ArrayList<String>();
                if (playerWarp.ownerID.equals(this.getPlayer().getUniqueId())) {
                    loreList.add(ChatColor.WHITE + playerWarp.description);
                    loreList.add(ChatColor.GRAY + "Twój warp");
                    loreList.add(ChatColor.DARK_GRAY + "LPM by przeteleportować");
                    loreList.add(ChatColor.DARK_GRAY + "PPM by edytować");
                }
                else {
                    loreList.add(ChatColor.WHITE + playerWarp.description);
                    loreList.add(ChatColor.GRAY + "Gracza " + Bukkit.getOfflinePlayer(playerWarp.ownerID).getName());
                    loreList.add(ChatColor.DARK_GRAY + "LPM by przeteleportować");
                    if (this.getPlayer().hasPermission("nawarpy.admin")) {
                        loreList.add(ChatColor.DARK_GRAY + "PPM by edytować (jako admin)");
                    }
                }
                final String[] lore = loreList.toArray(new String[0]);
                final Item playerWarpItem = ItemStackBuilder.of(playerWarp.symbol).name(playerWarp.name).lore(lore).build(() -> {
                    if (this.getPlayer().getUniqueId().equals(playerWarp.ownerID) || this.getPlayer().hasPermission("nawarpy.admin")) {
                        new WarpEditGUI(this.getPlayer(), playerWarp).open();
                    }
                    return;
                }, () -> {
                    this.close();
                    NaWarpy.warpPlayer(this.getPlayer(), playerWarp.location);
                    return;
                });
                this.warpsPopulator.accept(playerWarpItem);
            }
        }
        for (int toFill = this.warpsPopulator.getRemainingSpace(), x = 0; x < toFill; ++x) {
            this.warpsPopulator.accept(emptyItem);
        }
        final Item onlyOwnFilter = ItemStackBuilder.of(this.onlyOwn ? Material.STRING : Material.COBWEB).name(this.onlyOwn ? "Pokazuję tylko twoje warpy" : "Pokazuję wszystkie warpy").lore("Kliknij LPM by zmienić").build(() -> {
            this.onlyOwn = !this.onlyOwn;
            this.redraw();
            return;
        });
        final Item addWarpItem = ItemStackBuilder.of(Material.GREEN_WOOL).name("Dodaj nowy warp").lore("Kliknij LPM by użyć").build(() -> {
            final ItemStack warpCost = new ItemStack(Material.EMERALD_BLOCK);
            warpCost.setAmount(2);
            final HashMap<Integer, ItemStack> notAdded = this.getPlayer().getInventory().removeItem(new ItemStack[] { warpCost });
            if (!notAdded.isEmpty()) {
                warpCost.setAmount(2 - notAdded.get(0).getAmount());
                this.getPlayer().getInventory().addItem(new ItemStack[] { warpCost });
                this.getPlayer().sendMessage("Do założenia warpa potrzeba 2 bloków emeraldów");
                return;
            }
            else {
                final LinkedList<String> warpNames = new LinkedList<String>();
                for (final PlayerWarp playerWarp2 : NaWarpy.playerWarps) {
                    warpNames.add(playerWarp2.name);
                }
                String baseName;
                int idTry;
                String fullName;
                for (baseName = "Warp gracza " + this.getPlayer().getName() + " #", idTry = 1, fullName = baseName + idTry; warpNames.contains(fullName); fullName = baseName + ++idTry) {}
                final String description = "Zmień opis w menu edycji!";
                Material symbol = Material.COMPASS;
                final Material playerMainHand = this.getPlayer().getInventory().getItemInMainHand().getType();
                if (playerMainHand != Material.AIR) {
                    symbol = playerMainHand;
                }
                final PlayerWarp newWarp = new PlayerWarp(fullName, description, symbol, this.getPlayer().getLocation(), this.getPlayer().getUniqueId());
                NaWarpy.playerWarps.add(newWarp);
                this.redraw();
                this.getPlayer().sendMessage(ChatColor.GREEN + "Utworzono nowy warp, kliknij na niego prawym by edytować.");
                return;
            }
        });
        final Item closeGUI = ItemStackBuilder.of(Material.BARRIER).name("Wyjdź").lore("Kliknij by opuścić menu").build(ClickType.LEFT, this::close);
        final Item goLeft = ItemStackBuilder.of(Material.ARROW).name("Przewiń w lewo").lore((this.page == 0) ? (ChatColor.RED + "Pierwsza strona") : "Kliknij by przewinąć").build(ClickType.LEFT, () -> {
            if (this.page > 0) {
                --this.page;
                this.redraw();
            }
            return;
        });
        final Item goRight = ItemStackBuilder.of(Material.ARROW).name("Przewiń w prawo").lore(warpsIterator.hasNext() ? "Kliknij by przewinąć" : (ChatColor.RED + "Ostatnia strona")).build(ClickType.LEFT, () -> {
            if (warpsIterator.hasNext()) {
                ++this.page;
                this.redraw();
            }
            return;
        });
        final Item search = ItemStackBuilder.of(Material.NAME_TAG).name("Wyszukaj").lore(new String[] { "LPM by wyszukać", "PPM by zresetować", "Obecne hasło: " + ((this.searchTerm == null) ? "brak" : this.searchTerm) }).build(() -> {
            this.searchTerm = null;
            this.redraw();
            return;
        }, () -> {
            final ConversationFactory convF = new ConversationFactory((Plugin)NaWarpy.main).withFirstPrompt((Prompt)new SearchPrompt(this));
            this.close();
            convF.buildConversation((Conversable)this.getPlayer()).begin();
            return;
        });
        final Item pageInfo = ItemStackBuilder.of(Material.PAPER).name("Aktualna strona").lore("Numer " + (this.page + 1)).buildItem().build();
        final MenuPopulator bottomMenuPopulator = new MenuPopulator((Gui)this, WarpGUI.bottomMenu);
        bottomMenuPopulator.accept(onlyOwnFilter).accept(addWarpItem).accept(goLeft).accept(pageInfo).accept(goRight).accept(search).accept(closeGUI);
    }
    
    static {
        warps = new MenuScheme().mask("000000000").mask("011111110").mask("011111110").mask("011111110");
        bottomMenu = new MenuScheme().maskEmpty(5).mask("011111110");
    }
}
