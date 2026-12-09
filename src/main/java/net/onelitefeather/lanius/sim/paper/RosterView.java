package net.onelitefeather.lanius.sim.paper;

import net.kyori.adventure.text.format.NamedTextColor;

import java.util.List;

/**
 * What the simulated population shows to a visitor: the counts and the names, which must agree with the tab list,
 * the status ping and the query.
 */
public interface RosterView {

    /** The number of online players, fake and admitted real players together. */
    int online();

    /** The maximum shown to visitors, {@code LANIUS_DISPLAY_MAX_PLAYERS}. */
    int max();

    /** The online players, staff first. */
    List<RosterEntry> entries();

    /**
     * One online player as shown in {@code /list}.
     *
     * @param name      the player name
     * @param rankPrefix the group name shown in {@code /list}, for example {@code Owner} or {@code Spieler}
     * @param rankColor the colour of the group name
     * @param staff     whether the player belongs to a staff group
     * @param afk       whether the player is shown as away from keyboard
     * @param latencyMs the latency shown in the tab list
     */
    record RosterEntry(String name, String rankPrefix, NamedTextColor rankColor, boolean staff, boolean afk,
                       int latencyMs) {
    }
}
