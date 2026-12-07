// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

public class WtpCompleter implements TabCompleter
{
    public List<String> onTabComplete(final CommandSender sender, final Command command, final String alias, final String[] args) {
        final LinkedList<String> warpNames = new LinkedList<String>();
        for (final PlayerWarp p : NaWarpy.playerWarps) {
            final String warpName = NaWarpy.stripColorCodes(p.name);
            if (warpName.startsWith(args[0])) {
                warpNames.add(warpName);
            }
        }
        return warpNames;
    }
}
