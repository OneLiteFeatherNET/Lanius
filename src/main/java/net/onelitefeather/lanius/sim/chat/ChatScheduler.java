package net.onelitefeather.lanius.sim.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Decides when the fake lobby says something. Chat lines come about every 20 to 40 seconds with 20 online and
 * scale with the population (100 online: every 4 to 8 seconds). Staff lines and moderation actions are rare and
 * need staff online. Broadcasts come every 5 to 10 minutes. Time is passed in; nothing sleeps and no clock is read.
 * Not thread-safe: call it from one scheduler task.
 */
public final class ChatScheduler {

    /** One line for the lobby. {@code speaker} is the fake player's name; {@code broadcast} marks server broadcasts. */
    public record Line(String speaker, Speaker kind, String text, boolean broadcast) {
    }

    static final String BROADCAST_SPEAKER = "Server";

    private static final int REFERENCE_ONLINE = 20;
    private static final long CHAT_BASE_MIN_MS = 20_000L;
    private static final long CHAT_BASE_MAX_MS = 40_000L;
    private static final long BROADCAST_MIN_MS = 300_000L;
    private static final long BROADCAST_MAX_MS = 600_000L;
    private static final double STAFF_SHARE = 0.05;

    private final RandomGenerator random;
    private final ChatLines lines;
    private Long nextChatAt;
    private Long nextBroadcastAt;

    public ChatScheduler(RandomGenerator random) {
        this(random, ChatLines.builtIn());
    }

    ChatScheduler(RandomGenerator random, ChatLines lines) {
        this.random = random;
        this.lines = lines;
    }

    /**
     * Returns the line due at {@code nowMillis}, if one is due. At most one line per call. The first call with
     * players online only arms the timers.
     *
     * @param speakers       names of the online fake players
     * @param staffSpeakers  names of the online fake staff, a subset of {@code speakers}
     */
    public Optional<Line> next(long nowMillis, int onlineCount, List<String> speakers, List<String> staffSpeakers) {
        if (onlineCount <= 0 || speakers.isEmpty()) {
            nextChatAt = null;
            nextBroadcastAt = null;
            return Optional.empty();
        }
        if (nextChatAt == null || nextBroadcastAt == null) {
            nextChatAt = nowMillis + chatInterval(onlineCount);
            nextBroadcastAt = nowMillis + broadcastInterval();
            return Optional.empty();
        }
        if (nowMillis >= nextBroadcastAt) {
            nextBroadcastAt = nowMillis + broadcastInterval();
            return Optional.of(new Line(BROADCAST_SPEAKER, Speaker.STAFF, pick(lines.broadcasts()), true));
        }
        if (nowMillis >= nextChatAt) {
            nextChatAt = nowMillis + chatInterval(onlineCount);
            return Optional.of(chatLine(speakers, staffSpeakers));
        }
        return Optional.empty();
    }

    private long chatInterval(int onlineCount) {
        long base = random.nextLong(CHAT_BASE_MIN_MS, CHAT_BASE_MAX_MS);
        return base * REFERENCE_ONLINE / Math.max(1, onlineCount);
    }

    private long broadcastInterval() {
        return random.nextLong(BROADCAST_MIN_MS, BROADCAST_MAX_MS);
    }

    private Line chatLine(List<String> speakers, List<String> staffSpeakers) {
        if (!staffSpeakers.isEmpty() && random.nextDouble() < STAFF_SHARE) {
            return staffLine(speakers, staffSpeakers);
        }
        List<String> regulars = new ArrayList<>(speakers);
        regulars.removeAll(staffSpeakers);
        if (regulars.isEmpty()) {
            regulars = speakers;
        }
        return new Line(pick(regulars), Speaker.NORMAL, pick(lines.normal()), false);
    }

    private Line staffLine(List<String> speakers, List<String> staffSpeakers) {
        String staff = pick(staffSpeakers);
        List<String> others = new ArrayList<>(speakers);
        others.remove(staff);
        double roll = random.nextDouble();
        if (roll < 0.5 || others.isEmpty()) {
            String player = pick(speakers);
            return new Line(staff, Speaker.STAFF, ChatLines.fill(pick(lines.staffModeration()), player), false);
        }
        if (roll < 0.75) {
            return new Line(staff, Speaker.STAFF, pick(lines.staffAnnouncements()), false);
        }
        String target = pick(others);
        String text = pick(lines.staffActions()).replace("{staff}", staff).replace("{target}", target);
        return new Line(staff, Speaker.STAFF, text, false);
    }

    private <T> T pick(List<T> list) {
        return list.get(random.nextInt(list.size()));
    }
}
