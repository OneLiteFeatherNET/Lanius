package net.onelitefeather.lanius.sim.population;

import net.kyori.adventure.text.format.NamedTextColor;

/** Ranks of the simulated network, from the owner down to the plain player. */
public enum Rank {
    OWNER("Owner", NamedTextColor.RED, true),
    ADMIN("Admin", NamedTextColor.RED, true),
    MOD("Mod", NamedTextColor.DARK_GREEN, true),
    SUPPORTER("Supporter", NamedTextColor.BLUE, true),
    MVP("MVP", NamedTextColor.AQUA, false),
    VIP("VIP", NamedTextColor.GOLD, false),
    PLAYER("Spieler", NamedTextColor.GRAY, false);

    private final String prefix;
    private final NamedTextColor color;
    private final boolean staff;

    Rank(String prefix, NamedTextColor color, boolean staff) {
        this.prefix = prefix;
        this.color = color;
        this.staff = staff;
    }

    public String prefix() {
        return prefix;
    }

    public NamedTextColor color() {
        return color;
    }

    public boolean staff() {
        return staff;
    }

    public int sortOrder() {
        return ordinal();
    }
}
