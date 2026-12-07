// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import org.bukkit.conversations.Prompt;
import org.bukkit.ChatColor;
import org.bukkit.conversations.ConversationContext;
import org.bukkit.conversations.StringPrompt;

public class DescriptionPrompt extends StringPrompt
{
    private final WarpEditGUI editGUI;
    
    public DescriptionPrompt(final WarpEditGUI editGUI) {
        this.editGUI = editGUI;
    }
    
    public String getPromptText(final ConversationContext context) {
        return ChatColor.translateAlternateColorCodes('&', "&ePodaj nowy opis warpa&7:");
    }
    
    public Prompt acceptInput(final ConversationContext context, final String input) {
        if (input == null) {
            return DescriptionPrompt.END_OF_CONVERSATION;
        }
        if (input.length() < 3 || input.length() > 40) {
            context.getForWhom().sendRawMessage(ChatColor.RED + "&cOpis ma nieprawidłową długość, dozwolona ma od 3 do 24 znaków");
            return DescriptionPrompt.END_OF_CONVERSATION;
        }
        this.editGUI.getPlayerWarp().description = input;
        this.editGUI.redraw();
        context.getForWhom().sendRawMessage(ChatColor.GREEN + "&aUstawiono nowy opis warpa!");
        this.editGUI.open();
        return DescriptionPrompt.END_OF_CONVERSATION;
    }
}
