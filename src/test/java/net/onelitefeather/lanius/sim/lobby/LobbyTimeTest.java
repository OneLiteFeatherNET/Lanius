package net.onelitefeather.lanius.sim.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import org.junit.jupiter.api.Test;

/**
 * The lobby time is the wall clock at a quarter of the vanilla rate. It is set at boot and corrected only when it
 * drifts; no test sleeps, ticks the server or reads the system clock.
 */
@EnvTest
class LobbyTimeTest {

    private static final long SEED = 42L;
    private static final Instant NOW = Instant.parse("2026-12-09T15:20:05Z");

    @Test
    void timeOfDayIsTheEpochInGameTicksAtAQuarterRateModuloOneDay() {
        Instant instant = Instant.parse("2026-12-09T15:20:05.123Z");
        long ticks = instant.toEpochMilli() / 200;

        assertEquals(ticks % 24_000, LobbyWorld.timeOfDay(instant), "time of day at " + instant);
    }

    @Test
    void timeOfDayIsTheSameOneDayApart() {
        assertEquals(LobbyWorld.timeOfDay(NOW), LobbyWorld.timeOfDay(NOW.plusSeconds(86_400)),
                "one wall-clock day is one lobby day");
    }

    @Test
    void oneSecondAdvancesTheTimeByFiveGameTicks() {
        assertEquals(5, LobbyWorld.timeOfDay(NOW.plusSeconds(1)) - LobbyWorld.timeOfDay(NOW),
                "a second is five ticks at a quarter of the vanilla rate");
    }

    @Test
    void driftIsMeasuredTheShortWayRoundTheDay() {
        assertEquals(10, LobbyWorld.drift(23_995, 5), "midnight is ten units away from 23995");
        assertEquals(12_000, LobbyWorld.drift(0, 12_000), "opposite times are half a day apart");
    }

    @Test
    void bootSetsTheTimeFromTheWallClock(Env env) {
        LobbyWorld world = LobbyWorld.create(env.process().instance(), SEED, "Lanius");

        world.setTimeFrom(NOW);

        assertEquals(LobbyWorld.timeOfDay(NOW), world.instance().getTime(), "the lobby starts at the wall-clock time");
    }

    @Test
    void twoLobbiesStartAtTheSameTimeAtTheSameInstant(Env env) {
        LobbyWorld first = LobbyWorld.create(env.process().instance(), SEED, "Lanius");
        LobbyWorld second = LobbyWorld.create(env.process().instance(), SEED, "Lanius");

        first.setTimeFrom(NOW);
        second.setTimeFrom(NOW);

        assertEquals(first.instance().getTime(), second.instance().getTime(), "two pods disagree on the lobby time");
    }

    @Test
    void driftOfTwentyUnitsOrLessIsNotCorrected(Env env) {
        LobbyWorld world = bootedAt(env, NOW);
        long expected = LobbyWorld.timeOfDay(NOW);
        world.instance().setTime(expected + 20);

        world.correctDrift(NOW);

        assertEquals(expected + 20, world.instance().getTime(), "a drift of 20 units is left alone");
    }

    @Test
    void driftAboveTwentyUnitsIsCorrectedToTheWallClock(Env env) {
        LobbyWorld world = bootedAt(env, NOW);
        long expected = LobbyWorld.timeOfDay(NOW);
        world.instance().setTime(expected - 21);

        world.correctDrift(NOW);

        assertEquals(expected, world.instance().getTime(), "a drift of 21 units is set back to the wall clock");
    }

    private static LobbyWorld bootedAt(Env env, Instant now) {
        LobbyWorld world = LobbyWorld.create(env.process().instance(), SEED, "Lanius");
        world.setTimeFrom(now);
        return world;
    }
}
