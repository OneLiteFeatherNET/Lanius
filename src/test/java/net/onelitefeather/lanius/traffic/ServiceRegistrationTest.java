package net.onelitefeather.lanius.traffic;

import org.junit.jupiter.api.Test;

import java.nio.channels.spi.SelectorProvider;
import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceRegistrationTest {

    @Test
    void theProviderIsListedAsASelectorProviderService() {
        // stream().type() reads the service file without instantiating the provider, so no socket layer is touched.
        boolean listed = ServiceLoader.load(SelectorProvider.class).stream()
                .map(ServiceLoader.Provider::type)
                .anyMatch(CountingSelectorProvider.class::equals);

        assertTrue(listed, "META-INF/services/java.nio.channels.spi.SelectorProvider must name CountingSelectorProvider");
    }
}
