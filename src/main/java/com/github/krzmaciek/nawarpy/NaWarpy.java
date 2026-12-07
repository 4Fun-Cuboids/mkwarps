// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import me.lucko.helper.command.CommandInterruptException;
import java.util.Optional;
import me.lucko.helper.command.context.CommandContext;
import java.util.regex.Pattern;
import org.bukkit.entity.Player;
import org.bukkit.World;
import java.util.Iterator;
import org.bukkit.configuration.ConfigurationSection;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.TabCompleter;
import org.bukkit.command.PluginCommand;
import me.lucko.helper.Schedulers;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import me.lucko.helper.Commands;
import java.util.ArrayList;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class NaWarpy extends JavaPlugin
{
    public static FileConfiguration pluginConfig;
    public static NaWarpy main;
    public static ArrayList<PlayerWarp> playerWarps;
    
    public void onEnable() {
        (NaWarpy.main = this).saveDefaultConfig();
        NaWarpy.pluginConfig = this.getConfig();
        this.loadWarps();
        Commands.create().assertPlayer(ChatColor.RED + "Komendy może użyć tylko gracz!").handler(c -> new WarpGUI((Player)c.sender()).open()).register(new String[] { "pwarp" });
        Commands.create().assertPlayer(ChatColor.RED + "Komendy może użyć tylko gracz!").assertUsage("<nazwa_warpa>", "Poprawne użycie: {usage}").handler(c -> {
            final Optional<String> name = c.arg(0).value();
            if (!name.isPresent()) {
                ((Player)c.sender()).sendMessage(ChatColor.RED + "Nie podano nazwy warpa!");
                return;
            }
            PlayerWarp found = null;
            for (final PlayerWarp w : NaWarpy.playerWarps) {
                if (stripColorCodes(w.name).equals(stripColorCodes(name.get()))) {
                    found = w;
                    break;
                }
            }
            if (found == null) {
                ((Player)c.sender()).sendMessage(ChatColor.RED + "Nie znaleziono takiego warpa!");
                return;
            }
            warpPlayer((Player)c.sender(), found.location);
        }).register(new String[] { "wtp", "przenies", "ptp", "tl" });
        final PluginCommand wtpCommand = Bukkit.getPluginCommand("wtp");
        if (wtpCommand != null) {
            final TabCompleter wtpCompleter = (TabCompleter)new WtpCompleter();
            wtpCommand.setTabCompleter(wtpCompleter);
        }
        Schedulers.sync().runRepeating(this::saveWarps, 0L, 6000L);
    }
    
    public void onDisable() {
        this.saveWarps();
    }
    
    public void loadWarps() {
        ConfigurationSection warpsSection = NaWarpy.pluginConfig.getConfigurationSection("warps");
        if (warpsSection == null) {
            warpsSection = NaWarpy.pluginConfig.createSection("warps");
        }
        for (final String warpName : warpsSection.getKeys(false)) {
            final String warpDescription = warpsSection.getString(warpName + ".description");
            if (warpDescription == null) {
                continue;
            }
            final String symbolName = warpsSection.getString(warpName + ".symbol");
            if (symbolName == null) {
                continue;
            }
            Material warpSymbol;
            try {
                warpSymbol = Material.valueOf(symbolName);
            }
            catch (final IllegalArgumentException e) {
                continue;
            }
            final double undefinedValue = 69.6969;
            final double x = warpsSection.getDouble(warpName + ".location.x", undefinedValue);
            final double y = warpsSection.getDouble(warpName + ".location.y", undefinedValue);
            final double z = warpsSection.getDouble(warpName + ".location.z", undefinedValue);
            if (x == undefinedValue || y == undefinedValue) {
                continue;
            }
            if (z == undefinedValue) {
                continue;
            }
            final String worldName = warpsSection.getString(warpName + ".location.world");
            if (worldName == null) {
                continue;
            }
            final World warpWorld = Bukkit.getWorld(worldName);
            if (warpWorld == null) {
                continue;
            }
            final Location warpLocation = new Location(warpWorld, x, y, z);
            final String warpOwner = warpsSection.getString(warpName + ".owner");
            if (warpOwner == null) {
                continue;
            }
            final UUID warpOwnerID = UUID.fromString(warpOwner);
            final PlayerWarp loadedWarp = new PlayerWarp(warpName, warpDescription, warpSymbol, warpLocation, warpOwnerID);
            NaWarpy.playerWarps.add(loadedWarp);
        }
    }
    
    public void saveWarps() {
        NaWarpy.pluginConfig.set("warps", (Object)null);
        ConfigurationSection warpsSection = NaWarpy.pluginConfig.getConfigurationSection("warps");
        if (warpsSection == null) {
            warpsSection = NaWarpy.pluginConfig.createSection("warps");
        }
        for (final PlayerWarp playerWarp : NaWarpy.playerWarps) {
            ConfigurationSection warpSection = warpsSection.getConfigurationSection(playerWarp.name);
            if (warpSection == null) {
                warpSection = warpsSection.createSection(playerWarp.name);
            }
            warpSection.set("description", (Object)playerWarp.description);
            warpSection.set("symbol", (Object)playerWarp.symbol.name());
            ConfigurationSection locationSection = warpsSection.getConfigurationSection("location");
            if (locationSection == null) {
                locationSection = warpSection.createSection("location");
            }
            locationSection.set("world", (Object)playerWarp.location.getWorld().getName());
            locationSection.set("x", (Object)playerWarp.location.getX());
            locationSection.set("y", (Object)playerWarp.location.getY());
            locationSection.set("z", (Object)playerWarp.location.getZ());
            warpSection.set("owner", (Object)playerWarp.ownerID.toString());
        }
        this.saveConfig();
    }
    
    public static void warpPlayer(final Player player, final Location location) {
        player.sendMessage(ChatColor.YELLOW + "Rozpoczynam teleportację (poczekaj 5 sekund bez poruszania się)");
        final Location startLoc = player.getLocation();
        startLoc.setYaw(0.0f);
        startLoc.setPitch(0.0f);
        Schedulers.sync().runLater(() -> {
            final Location endLoc = player.getLocation();
            endLoc.setYaw(0.0f);
            endLoc.setPitch(0.0f);
            if (endLoc.equals((Object)startLoc)) {
                player.teleport(location);
                player.sendMessage(ChatColor.YELLOW + "Przeteleportowano");
            }
            else {
                player.sendMessage(ChatColor.RED + "Poruszyłeś(aś) się");
            }
        }, 100L);
    }
    
    public static String stripColorCodes(final String toStrip) {
        return toStrip.replaceAll(Pattern.quote("&[a-zA-Z0-9]"), "");
    }
    
    static {
        NaWarpy.playerWarps = new ArrayList<PlayerWarp>();
    }
}
