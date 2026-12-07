// 
// Decompiled by Procyon v0.6.0
// 

package com.github.krzmaciek.nawarpy;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;

public class PlayerWarp
{
    public String name;
    public String description;
    public Material symbol;
    public Location location;
    public UUID ownerID;
    
    public PlayerWarp(final String name, final String description, final Material symbol, final Location location, final UUID ownerID) {
        this.name = name;
        this.description = description;
        this.symbol = symbol;
        this.location = location;
        this.ownerID = ownerID;
    }
}
