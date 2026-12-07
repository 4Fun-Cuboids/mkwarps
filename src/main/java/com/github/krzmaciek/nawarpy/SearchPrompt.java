// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import org.bukkit.conversations.Prompt;
import org.bukkit.conversations.ConversationContext;
import org.bukkit.conversations.StringPrompt;

public class SearchPrompt extends StringPrompt
{
    WarpGUI warpGUI;
    
    public SearchPrompt(final WarpGUI warpGUI) {
        this.warpGUI = warpGUI;
    }
    
    public String getPromptText(final ConversationContext context) {
        return "Podaj hasło wyszukiwania:";
    }
    
    public Prompt acceptInput(final ConversationContext context, final String input) {
        if (input == null) {
            this.warpGUI.open();
            return SearchPrompt.END_OF_CONVERSATION;
        }
        this.warpGUI.searchTerm = input.toLowerCase();
        this.warpGUI.redraw();
        this.warpGUI.open();
        return SearchPrompt.END_OF_CONVERSATION;
    }
}
