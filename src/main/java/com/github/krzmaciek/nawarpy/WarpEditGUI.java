// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import java.util.HashMap;
import me.lucko.helper.menu.Item;
import me.lucko.helper.menu.scheme.MenuPopulator;
import org.bukkit.inventory.ItemStack;
import org.bukkit.conversations.Conversable;
import org.bukkit.conversations.Prompt;
import org.bukkit.plugin.Plugin;
import org.bukkit.conversations.ConversationFactory;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.ChatColor;
import me.lucko.helper.item.ItemStackBuilder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import me.lucko.helper.menu.scheme.MenuScheme;
import me.lucko.helper.menu.Gui;

public class WarpEditGUI extends Gui
{
    private final PlayerWarp playerWarp;
    private final MenuScheme details;
    
    public WarpEditGUI(final Player player, final PlayerWarp playerWarp) {
        super(player, 3, "Edycja warpa");
        this.details = new MenuScheme().mask("000000000").mask("101010101").mask("010000010");
        this.playerWarp = playerWarp;
    }
    
    public void redraw() {
        final MenuPopulator detailsPopulator = this.details.newPopulator((Gui)this);
        final Item nameEdit = ItemStackBuilder.of(Material.PAPER).name("Nazwa twojego warpa").lore(new String[] { this.playerWarp.name, ChatColor.WHITE + "LPM by edytować" }).build(ClickType.LEFT, () -> {
            this.close();
            final ConversationFactory convF = new ConversationFactory((Plugin)NaWarpy.main);
            convF.withFirstPrompt((Prompt)new NamePrompt(this)).buildConversation((Conversable)this.getPlayer()).begin();
            return;
        });
        final Item descritipnEdit = ItemStackBuilder.of(Material.FEATHER).name("Opis twojego warpa").lore(new String[] { this.playerWarp.description, ChatColor.WHITE + "LPM by edytować" }).build(ClickType.LEFT, () -> {
            this.close();
            final ConversationFactory convF2 = new ConversationFactory((Plugin)NaWarpy.main);
            convF2.withFirstPrompt((Prompt)new DescriptionPrompt(this)).buildConversation((Conversable)this.getPlayer()).begin();
            return;
        });
        final Item symbolEdit = ItemStackBuilder.of(this.playerWarp.symbol).name("Symbol twojego warpa").lore(new String[] { this.playerWarp.symbol.toString(), ChatColor.WHITE + "LPM by edytować", ChatColor.WHITE + "PPM by ustawić na trzymany przedmiot" }).build(() -> {
            final Material symbol = this.getPlayer().getInventory().getItemInMainHand().getType();
            if (symbol == Material.AIR) {
                return;
            }
            else {
                this.playerWarp.symbol = symbol;
                this.redraw();
                return;
            }
        }, () -> {
            this.close();
            final ConversationFactory convF3 = new ConversationFactory((Plugin)NaWarpy.main);
            convF3.withFirstPrompt((Prompt)new SymbolPrompt(this)).buildConversation((Conversable)this.getPlayer()).begin();
            return;
        });
        final Item locationEdit = ItemStackBuilder.of(Material.COMPASS).name("Lokalizacja twojego warpa").lore(ChatColor.WHITE + "LPM by ustawić na obecną").build(ClickType.LEFT, () -> {
            this.playerWarp.location = this.getPlayer().getLocation();
            this.getPlayer().sendMessage(ChatColor.GREEN + "Ustawiono nową lokalizację warpa");
            return;
        });
        final Item warpDelete = ItemStackBuilder.of(Material.REDSTONE_BLOCK).name("Usuń warpa").build(ClickType.LEFT, () -> {
            this.close();
            NaWarpy.playerWarps.remove(this.playerWarp);
            new WarpGUI(this.getPlayer()).open();
            final ItemStack warpCost = new ItemStack(Material.EMERALD_BLOCK);
            warpCost.setAmount(2);
            final HashMap notAdded = this.getPlayer().getInventory().addItem(new ItemStack[] { warpCost });
            if (!notAdded.isEmpty()) {
                this.getPlayer().getWorld().dropItem(this.getPlayer().getLocation(), (ItemStack)notAdded.get(0));
            }
            this.getPlayer().sendMessage(ChatColor.GREEN + "Usunięto warpa");
            return;
        });
        final Item previousMenu = ItemStackBuilder.of(Material.ARROW).name("Powrót do poprzedniego menu").lore(ChatColor.WHITE + "Kliknij by wrócić do menu głównego").build(ClickType.LEFT, () -> {
            this.close();
            new WarpGUI(this.getPlayer()).open();
            return;
        });
        final Item closeGUI = ItemStackBuilder.of(Material.BARRIER).name("&cWyjdź").lore(ChatColor.WHITE + "Kliknij by opuścić menu").build(ClickType.LEFT, this::close);
        detailsPopulator.accept(nameEdit).accept(symbolEdit).accept(locationEdit).accept(descritipnEdit).accept(warpDelete).accept(previousMenu).accept(closeGUI);
    }
    
    public PlayerWarp getPlayerWarp() {
        return this.playerWarp;
    }
}
