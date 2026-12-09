package net.onelitefeather.lanius.sim.chat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Simulated time only: the scheduler is ticked with explicit timestamps, nothing sleeps. */
class ChatSchedulerTest {

    private static final long HOUR_MS = 3_600_000L;
    private static final long TICK_MS = 1_000L;

    private static List<String> names(int count) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            names.add("Example_" + i);
        }
        return names;
    }

    /** Ticks once per second for an hour and returns every line produced. */
    private static List<ChatScheduler.Line> runHour(long seed, int online, List<String> speakers, List<String> staff) {
        ChatScheduler scheduler = new ChatScheduler(new Random(seed));
        List<ChatScheduler.Line> produced = new ArrayList<>();
        for (long now = 0; now <= HOUR_MS; now += TICK_MS) {
            Optional<ChatScheduler.Line> line = scheduler.next(now, online, speakers, staff);
            line.ifPresent(produced::add);
        }
        return produced;
    }

    private static List<ChatScheduler.Line> chatOnly(List<ChatScheduler.Line> lines) {
        return lines.stream().filter(line -> !line.broadcast()).toList();
    }

    @Test
    void noChatLineComesBeforeTheMinimumIntervalAtTwentyOnline() {
        ChatScheduler scheduler = new ChatScheduler(new Random(1));
        List<String> speakers = names(20);
        for (long now = 0; now < 19_500; now += 500) {
            assertTrue(scheduler.next(now, 20, speakers, List.of()).isEmpty(), "line at " + now);
        }
    }

    @Test
    void twentyOnlineProducesAboutOneLinePerThirtySeconds() {
        int chat = chatOnly(runHour(7, 20, names(20), List.of())).size();
        assertTrue(chat >= 90 && chat <= 150, "chat lines in an hour at 20 online: " + chat);
    }

    @Test
    void oneHundredOnlineProducesAboutOneLinePerSixSeconds() {
        int chat = chatOnly(runHour(7, 100, names(100), List.of())).size();
        assertTrue(chat >= 450 && chat <= 700, "chat lines in an hour at 100 online: " + chat);
    }

    @Test
    void eightyOnlineChatsAboutFourTimesAsOftenAsTwenty() {
        int twenty = chatOnly(runHour(11, 20, names(20), List.of())).size();
        int eighty = chatOnly(runHour(11, 80, names(80), List.of())).size();
        double ratio = (double) eighty / twenty;
        assertTrue(ratio >= 3.0 && ratio <= 5.0, "ratio 80:20 is " + ratio + " (" + eighty + " vs " + twenty + ")");
    }

    @Test
    void broadcastsAreSpacedFiveToTenMinutesApart() {
        List<Long> times = new ArrayList<>();
        ChatScheduler scheduler = new ChatScheduler(new Random(3));
        List<String> speakers = names(30);
        for (long now = 0; now <= 4 * HOUR_MS; now += TICK_MS) {
            Optional<ChatScheduler.Line> line = scheduler.next(now, 30, speakers, List.of());
            if (line.isPresent() && line.get().broadcast()) {
                times.add(now);
            }
        }
        assertTrue(times.size() >= 20, "broadcasts in four hours: " + times.size());
        for (int i = 1; i < times.size(); i++) {
            long gap = times.get(i) - times.get(i - 1);
            assertTrue(gap >= 300_000L && gap < 600_000L, "gap " + gap + " ms");
        }
    }

    @Test
    void noLineIsProducedWithoutOnlinePlayers() {
        assertTrue(runHour(5, 0, List.of(), List.of()).isEmpty());
    }

    @Test
    void normalLinesComeFromThePoolAndNamedSpeakers() {
        List<String> speakers = names(25);
        ChatLines pool = ChatLines.builtIn();
        for (ChatScheduler.Line line : chatOnly(runHour(9, 25, speakers, List.of()))) {
            assertEquals(Speaker.NORMAL, line.kind());
            assertTrue(speakers.contains(line.speaker()), "speaker " + line.speaker());
            assertTrue(pool.normal().contains(line.text()), "text " + line.text());
        }
    }

    @Test
    void staffLinesAreOnlyProducedWhenStaffIsOnline() {
        List<ChatScheduler.Line> lines = runHour(13, 40, names(40), List.of());
        assertTrue(lines.stream().filter(line -> line.kind() == Speaker.STAFF && !line.broadcast()).findAny().isEmpty());
    }

    @Test
    void staffLinesAreRarerThanNormalLines() {
        List<String> speakers = names(40);
        List<String> staff = List.of("Example_0", "Example_1");
        List<ChatScheduler.Line> chat = chatOnly(runHour(17, 40, speakers, staff));
        long staffLines = chat.stream().filter(line -> line.kind() == Speaker.STAFF).count();
        assertTrue(staffLines > 0, "some staff lines expected");
        assertTrue(staffLines * 5 < chat.size(), "staff lines " + staffLines + " of " + chat.size());
    }

    @Test
    void staffSpeakerNamesComeFromTheStaffList() {
        List<String> staff = List.of("Example_0", "Example_1");
        for (ChatScheduler.Line line : chatOnly(runHour(19, 40, names(40), staff))) {
            if (line.kind() == Speaker.STAFF) {
                assertTrue(staff.contains(line.speaker()), "staff speaker " + line.speaker());
            }
        }
    }

    @Test
    void broadcastIsMarkedAsBroadcastAndComesFromTheBroadcastPool() {
        ChatScheduler scheduler = new ChatScheduler(new Random(23));
        List<String> speakers = names(10);
        ChatScheduler.Line broadcast = null;
        for (long now = 0; now <= HOUR_MS && broadcast == null; now += TICK_MS) {
            broadcast = scheduler.next(now, 10, speakers, List.of()).filter(ChatScheduler.Line::broadcast).orElse(null);
        }
        assertTrue(broadcast != null, "a broadcast within an hour");
        assertTrue(ChatLines.builtIn().broadcasts().contains(broadcast.text()), broadcast.text());
    }
}
