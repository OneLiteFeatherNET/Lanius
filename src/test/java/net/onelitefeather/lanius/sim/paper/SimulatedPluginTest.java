package net.onelitefeather.lanius.sim.paper;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimulatedPluginTest {

    @Test
    void tableHasExactlyTwentyFivePlugins() {
        assertEquals(25, SimulatedPlugin.all().size());
    }

    @Test
    void pluginNamesAreUnique() {
        Set<String> names = new HashSet<>();
        SimulatedPlugin.all().forEach(plugin -> assertTrue(names.add(plugin.name()), plugin.name()));
    }

    @Test
    void everyPluginHasAVersionAndAnAuthor() {
        for (SimulatedPlugin plugin : SimulatedPlugin.all()) {
            assertFalse(plugin.version().isBlank(), plugin.name());
            assertFalse(plugin.authors().isEmpty(), plugin.name());
        }
    }

    @Test
    void queryListNamesEveryPluginWithItsVersionInTableOrder() {
        String list = SimulatedPlugin.queryList();

        assertTrue(list.startsWith("EssentialsX 2.21.0; EssentialsXChat 2.21.0; EssentialsXSpawn 2.21.0; "
                + "LuckPerms 5.4.150; Vault 1.7.3; "), list);
        assertTrue(list.endsWith("; spark 1.10.115"), list);
        assertEquals(25, list.split("; ").length);
    }

}
