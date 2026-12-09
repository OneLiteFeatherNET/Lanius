package net.onelitefeather.lanius.sim.chat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.random.RandomGenerator;

/**
 * Scripted replies from fake players and staff to a visitor. A visitor's text only selects a pool; the only part of
 * the visitor's input that can appear in a reply is the username, when it matches {@code [A-Za-z0-9_]{1,16}}.
 *
 * <p>Limits per visitor: at most one reply per 20 seconds and at most 6 in any 10 minutes. Replies are scheduled
 * 2 to 8 seconds after the trigger; the limits are checked on the scheduled times, so they hold for what is sent.
 * Greetings after a join are not replies to the visitor's text and are not limited. Time is passed in.
 * Not thread-safe: call it from one scheduler task.
 */
public final class ReactionEngine {

    /** A reply that is due at {@code atMillis}. {@code whisper} is true for private replies. */
    public record Scheduled(long atMillis, String speaker, String text, boolean whisper) {
    }

    private static final long MIN_DELAY_MS = 2_000L;
    private static final long MAX_DELAY_MS = 8_000L;
    private static final long JOIN_MIN_DELAY_MS = 3_000L;
    private static final long JOIN_MAX_DELAY_MS = 10_000L;
    private static final long MIN_GAP_MS = 20_000L;
    private static final long WINDOW_MS = 600_000L;
    private static final int MAX_PER_WINDOW = 6;

    private static final long SAME_TEXT_WINDOW_MS = 30_000L;
    private static final int SAME_TEXT_LIMIT = 3;
    private static final long BURST_WINDOW_MS = 10_000L;
    private static final int BURST_LIMIT = 6;
    private static final int MAX_HISTORY = 64;
    private static final int PRUNE_AT = 4_096;

    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final String WORD_START = "(?<![\\p{L}\\p{N}_])";
    private static final String WORD_END = "(?![\\p{L}\\p{N}_])";

    private final RandomGenerator random;
    private final ChatLines lines;
    private final Map<String, Visitor> visitors = new HashMap<>();

    public ReactionEngine(RandomGenerator random, ChatLines lines) {
        this.random = random;
        this.lines = lines;
    }

    /** Between zero and two greetings from online fake players, 3 to 10 seconds after the join. */
    public List<Scheduled> onVisitorJoin(String visitor, long now, List<String> onlineFakes) {
        List<String> fakes = new ArrayList<>(onlineFakes);
        shuffle(fakes);
        int count = Math.min(random.nextInt(3), fakes.size());
        String name = sanitize(visitor);
        List<Scheduled> greetings = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long at = now + random.nextLong(JOIN_MIN_DELAY_MS, JOIN_MAX_DELAY_MS + 1);
            greetings.add(new Scheduled(at, fakes.get(i), ChatLines.fill(pick(lines.greetings()), name), false));
        }
        return greetings;
    }

    /**
     * Reacts to a visitor's chat line. A staff reaction to an OP request or a spam pattern comes first when staff is
     * online. Otherwise an online fake player whose name is mentioned answers with a pool for the text's intent.
     */
    public List<Scheduled> onVisitorChat(String visitor, String text, long now, List<String> onlineFakes,
                                         Set<String> staff) {
        Visitor state = visitorState(visitor, now);
        String normalised = text.trim().toLowerCase(Locale.ROOT);
        state.record(now, normalised);

        Intent intent = IntentClassifier.classify(text);
        String name = sanitize(visitor);
        boolean spam = state.isSpam(now, normalised);

        TreeSet<String> onlineStaff = new TreeSet<>(staff);
        if ((intent == Intent.OP_REQUEST || spam) && !onlineStaff.isEmpty()) {
            String moderator = pick(new ArrayList<>(onlineStaff));
            List<String> pool = spam ? lines.staffModeration() : lines.replies(Intent.OP_REQUEST, Speaker.STAFF);
            return reply(state, now, moderator, ChatLines.fill(pick(pool), name), false);
        }

        String mentioned = firstMentioned(text, onlineFakes);
        if (mentioned == null) {
            return List.of();
        }
        return reply(state, now, mentioned, ChatLines.fill(pick(lines.replies(intent, Speaker.NORMAL)), name), false);
    }

    /** A private reply when the target is an online fake player; nothing for an offline or unknown target. */
    public List<Scheduled> onVisitorWhisper(String visitor, String target, String text, long now,
                                            Set<String> onlineFakes) {
        String fake = findOnline(target, onlineFakes);
        if (fake == null) {
            return List.of();
        }
        Visitor state = visitorState(visitor, now);
        Intent intent = IntentClassifier.classify(text);
        String name = sanitize(visitor);
        return reply(state, now, fake, ChatLines.fill(pick(lines.replies(intent, Speaker.NORMAL)), name), true);
    }

    /** Whether the text names one of the online fake players as a whole word. Reads no random value. */
    public static boolean namesOnlineFake(String text, List<String> onlineFakes) {
        for (String fake : onlineFakes) {
            if (!fake.isEmpty() && mentions(text, fake)) {
                return true;
            }
        }
        return false;
    }

    /** Returns the username when it is a valid Minecraft-style name, otherwise an empty string. */
    static String sanitize(String username) {
        if (username != null && VALID_NAME.matcher(username).matches()) {
            return username;
        }
        return "";
    }

    private List<Scheduled> reply(Visitor state, long now, String speaker, String text, boolean whisper) {
        OptionalLong at = state.reserve(now, random);
        if (at.isEmpty()) {
            return List.of();
        }
        return List.of(new Scheduled(at.getAsLong(), speaker, text, whisper));
    }

    private Visitor visitorState(String visitor, long now) {
        if (visitors.size() >= PRUNE_AT) {
            visitors.values().removeIf(state -> now - state.lastSeen > WINDOW_MS);
        }
        Visitor state = visitors.computeIfAbsent(visitor.toLowerCase(Locale.ROOT), key -> new Visitor());
        state.lastSeen = now;
        return state;
    }

    private String firstMentioned(String text, List<String> onlineFakes) {
        List<String> matches = new ArrayList<>();
        for (String fake : new TreeSet<>(onlineFakes)) {
            if (!fake.isEmpty() && mentions(text, fake)) {
                matches.add(fake);
            }
        }
        return matches.isEmpty() ? null : pick(matches);
    }

    private static boolean mentions(String text, String fake) {
        Pattern whole = Pattern.compile(WORD_START + Pattern.quote(fake) + WORD_END,
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        return whole.matcher(text).find();
    }

    private static String findOnline(String target, Set<String> onlineFakes) {
        if (target == null) {
            return null;
        }
        for (String fake : new TreeSet<>(onlineFakes)) {
            if (fake.equalsIgnoreCase(target)) {
                return fake;
            }
        }
        return null;
    }

    private void shuffle(List<String> items) {
        items.sort(null);
        for (int i = items.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            String tmp = items.get(i);
            items.set(i, items.get(j));
            items.set(j, tmp);
        }
    }

    private <T> T pick(List<T> list) {
        return list.get(random.nextInt(list.size()));
    }

    /** Per-visitor state: recent chat for spam checks and the times of scheduled replies. */
    private static final class Visitor {
        private final Deque<Message> recent = new ArrayDeque<>();
        private final Deque<Long> sent = new ArrayDeque<>();
        private Long last;
        private long lastSeen;

        private record Message(long at, String normalised) {
        }

        void record(long now, String normalised) {
            recent.addLast(new Message(now, normalised));
            while (!recent.isEmpty() && now - recent.peekFirst().at() > SAME_TEXT_WINDOW_MS) {
                recent.pollFirst();
            }
            while (recent.size() > MAX_HISTORY) {
                recent.pollFirst();
            }
        }

        boolean isSpam(long now, String normalised) {
            int same = 0;
            int burst = 0;
            for (Message message : recent) {
                if (message.normalised().equals(normalised)) {
                    same++;
                }
                if (now - message.at() < BURST_WINDOW_MS) {
                    burst++;
                }
            }
            return same >= SAME_TEXT_LIMIT || burst >= BURST_LIMIT;
        }

        /** Schedules a reply 2 to 8 seconds out, or none when a limit would be broken. */
        OptionalLong reserve(long now, RandomGenerator random) {
            long at = now + random.nextLong(MIN_DELAY_MS, MAX_DELAY_MS + 1);
            if (last != null) {
                at = Math.max(at, last + MIN_GAP_MS);
            }
            if (at > now + MAX_DELAY_MS) {
                return OptionalLong.empty();
            }
            long windowStart = at - WINDOW_MS;
            sent.removeIf(time -> time <= windowStart);
            if (sent.size() >= MAX_PER_WINDOW) {
                return OptionalLong.empty();
            }
            sent.addLast(at);
            last = at;
            return OptionalLong.of(at);
        }
    }
}
