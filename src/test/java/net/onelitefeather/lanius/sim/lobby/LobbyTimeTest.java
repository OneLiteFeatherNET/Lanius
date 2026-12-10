package net.onelitefeather.lanius.sim.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import org.junit.jupiter.api.Test;

/** The lobby time is the wall clock at a quarter of the vanilla rate; no test sleeps or reads the system clock. */
@EnvTest
class LobbyTimeTest {

    private static final long SEED = 42L;

    @Test
    void timeOfDayIsTheEpochInGameTicksAtAQuarterRateModuloOneDay() {
        Instant instant = Instant.parse("2026-12-09T15:20:05.123Z");
        long ticks = instant.toEpochMilli() / 200;

        assertEquals(ticks % 24_000, LobbyWorld.timeOfDay(instant), "time of day at " + instant);
    }

    @Test
    void timeOfDayIsTheSameOneDayApart() {
        Instant instant = Instant.parse("2026-12-09T15:20:05Z");

        assertEquals(LobbyWorld.timeOfDay(instant), LobbyWorld.timeOfDay(instant.plusSeconds(86_400)),
                "one wall-clock day is one lobby day");
    }

    @Test
    void oneSecondAdvancesTheTimeByFiveGameTicks() {
        Instant instant = Instant.parse("2026-12-09T15:20:05Z");

        assertEquals(5, LobbyWorld.timeOfDay(instant.plusSeconds(1)) - LobbyWorld.timeOfDay(instant),
                "a second is five ticks at a quarter of the vanilla rate");
    }

    @Test
    void twoLobbiesWriteTheSameTimeAtTheSameInstant(Env env) {
        Instant now = Instant.parse("2026-12-09T15:20:05Z");
        LobbyWorld first = LobbyWorld.create(env.process().instance(), SEED, "Lanius");
        LobbyWorld second = LobbyWorld.create(env.process().instance(), SEED, "Lanius");

        first.syncTime(now);
        second.syncTime(now);

        assertEquals(first.instance().getTime(), second.instance().getTime(), "two pods disagree on the lobby time");
        assertEquals(LobbyWorld.timeOfDay(now), first.instance().getTime(), "the lobby shows the wall-clock time");
    }
}
