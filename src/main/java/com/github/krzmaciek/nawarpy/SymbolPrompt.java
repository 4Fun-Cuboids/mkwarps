// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import org.bukkit.Material;
import org.bukkit.conversations.Prompt;
import org.bukkit.ChatColor;
import org.bukkit.conversations.ConversationContext;
import org.bukkit.conversations.StringPrompt;

public class SymbolPrompt extends StringPrompt
{
    private final WarpEditGUI warpEditGUI;
    
    public SymbolPrompt(final WarpEditGUI warpEditGUI) {
        this.warpEditGUI = warpEditGUI;
    }
    
    public String getPromptText(final ConversationContext context) {
        return ChatColor.translateAlternateColorCodes('&', "&ePodaj symbol warpa&7:");
    }
    
    public Prompt acceptInput(final ConversationContext context, final String input) {
        try {
            final Material symbol = Material.valueOf(input);
            this.warpEditGUI.getPlayerWarp().symbol = symbol;
            this.warpEditGUI.redraw();
            context.getForWhom().sendRawMessage(ChatColor.GREEN + "Ustawiono nowy symbol warpa");
        }
        catch (final IllegalArgumentException e) {
            context.getForWhom().sendRawMessage(ChatColor.RED + "Nie znaleziono symbolu o nazwie " + input);
        }
        this.warpEditGUI.open();
        return SymbolPrompt.END_OF_CONVERSATION;
    }
}
