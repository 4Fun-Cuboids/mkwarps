// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import java.util.Iterator;
import java.util.LinkedList;
import org.bukkit.conversations.Prompt;
import org.bukkit.ChatColor;
import org.bukkit.conversations.ConversationContext;
import org.bukkit.conversations.StringPrompt;

public class NamePrompt extends StringPrompt
{
    private final WarpEditGUI editGUI;
    
    public NamePrompt(final WarpEditGUI editGUI) {
        this.editGUI = editGUI;
    }
    
    public String getPromptText(final ConversationContext context) {
        return ChatColor.translateAlternateColorCodes('&', "&ePodaj nową nazwę warpa&7:");
    }
    
    public Prompt acceptInput(final ConversationContext context, final String input) {
        if (input == null) {
            return NamePrompt.END_OF_CONVERSATION;
        }
        if (input.length() < 3 || input.length() > 16) {
            context.getForWhom().sendRawMessage(ChatColor.RED + "&cNazwa ma nieprawidłową długość, dozwolona ma od 3 do 16 znaków");
            return NamePrompt.END_OF_CONVERSATION;
        }
        final LinkedList<String> warpNames = new LinkedList<String>();
        for (final PlayerWarp playerWarp : NaWarpy.playerWarps) {
            warpNames.add(playerWarp.name);
        }
        if (warpNames.contains(input)) {
            context.getForWhom().sendRawMessage(ChatColor.RED + "&cIstnieje już warp o tej nazwie");
            return NamePrompt.END_OF_CONVERSATION;
        }
        this.editGUI.getPlayerWarp().name = input;
        this.editGUI.redraw();
        context.getForWhom().sendRawMessage(ChatColor.GREEN + "&aUstawiono nową nazwę warpa");
        this.editGUI.open();
        return NamePrompt.END_OF_CONVERSATION;
    }
}
