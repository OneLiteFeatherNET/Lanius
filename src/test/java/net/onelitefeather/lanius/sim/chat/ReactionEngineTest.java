package net.onelitefeather.lanius.sim.chat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Explicit timestamps only: no clock is read and no timer is started. */
class ReactionEngineTest {

    private static final long START = 1_000_000L;
    private static final long TWENTY_SECONDS = 20_000L;
    private static final long TEN_MINUTES = 600_000L;
    private static final List<String> FAKES = List.of("Example_12", "Example_40", "Wolf_Mia");
    private static final Set<String> FAKE_SET = Set.copyOf(FAKES);
    private static final Set<String> NO_STAFF = Set.of();
    private static final Set<String> STAFF_ANNA = Set.of("Mod_Anna");

    private static ReactionEngine engine(long seed) {
        return new ReactionEngine(new Random(seed), ChatLines.builtIn());
    }

    @Test
    void mentionOfOnlineFakeGetsAReplyWithinTwoToEightSeconds() {
        List<ReactionEngine.Scheduled> replies = engine(1)
                .onVisitorChat("Visitor", "hey Example_12 wo ist spawn", START, FAKES, NO_STAFF);
        assertEquals(1, replies.size());
        ReactionEngine.Scheduled reply = replies.get(0);
        assertEquals("Example_12", reply.speaker());
        assertTrue(reply.atMillis() >= START + 2_000 && reply.atMillis() <= START + 8_000, "at " + reply.atMillis());
        assertFalse(reply.whisper());
    }

    @Test
    void messageWithoutOnlineFakeMentionGetsNoReply() {
        assertTrue(engine(2).onVisitorChat("Visitor", "hat wer diamanten?", START, FAKES, NO_STAFF).isEmpty());
    }

    @Test
    void mentionOfOfflineFakeGetsNoReply() {
        assertTrue(engine(3).onVisitorChat("Visitor", "Example_99 bist du da", START, FAKES, NO_STAFF).isEmpty());
    }

    @Test
    void mentionMatchesWholeNamesOnly() {
        assertTrue(engine(4).onVisitorChat("Visitor", "Example_1 hi", START, FAKES, NO_STAFF).isEmpty());
    }

    @Test
    void mentionMatchIgnoresCase() {
        List<ReactionEngine.Scheduled> replies = engine(5)
                .onVisitorChat("Visitor", "EXAMPLE_12 ?", START, FAKES, NO_STAFF);
        assertEquals("Example_12", replies.get(0).speaker());
    }

    @Test
    void mentionTriggersExactlyOneReply() {
        List<ReactionEngine.Scheduled> replies = engine(6)
                .onVisitorChat("Visitor", "Example_12 und Example_40 hi", START, FAKES, NO_STAFF);
        assertEquals(1, replies.size());
    }

    @Test
    void whisperToOnlineFakeGetsPrivateReplyWithinTwoToEightSeconds() {
        List<ReactionEngine.Scheduled> replies = engine(7)
                .onVisitorWhisper("Visitor", "Example_12", "hi", START, FAKE_SET);
        assertEquals(1, replies.size());
        ReactionEngine.Scheduled reply = replies.get(0);
        assertTrue(reply.whisper());
        assertEquals("Example_12", reply.speaker());
        assertTrue(reply.atMillis() >= START + 2_000 && reply.atMillis() <= START + 8_000, "at " + reply.atMillis());
    }

    @Test
    void whisperToOfflineFakeGetsNothing() {
        assertTrue(engine(8).onVisitorWhisper("Visitor", "Example_99", "hi", START, FAKE_SET).isEmpty());
    }

    @Test
    void whisperTargetIsMatchedIgnoringCaseAndReturnsTheCanonicalName() {
        List<ReactionEngine.Scheduled> replies = engine(9)
                .onVisitorWhisper("Visitor", "example_12", "hi", START, FAKE_SET);
        assertEquals("Example_12", replies.get(0).speaker());
    }

    @Test
    void joinGreetingsAreZeroToTwoFromOnlineFakes() {
        for (long seed = 1; seed <= 50; seed++) {
            List<ReactionEngine.Scheduled> greetings = engine(seed).onVisitorJoin("Visitor", START, FAKES);
            assertTrue(greetings.size() <= 2, "seed " + seed + " gave " + greetings.size());
            assertTrue(greetings.stream().allMatch(g -> FAKES.contains(g.speaker())));
        }
    }

    @Test
    void joinGreetingsAreDelayedThreeToTenSeconds() {
        for (long seed = 1; seed <= 20; seed++) {
            for (ReactionEngine.Scheduled greeting : engine(seed).onVisitorJoin("Visitor", START, FAKES)) {
                assertTrue(greeting.atMillis() >= START + 3_000 && greeting.atMillis() <= START + 10_000,
                        "at " + greeting.atMillis());
            }
        }
    }

    @Test
    void joinWithNoOnlineFakesGreetsNobody() {
        assertTrue(engine(10).onVisitorJoin("Visitor", START, List.of()).isEmpty());
    }

    @Test
    void fiftyMentionsWithinTenSecondsGiveExactlyOneReply() {
        ReactionEngine engine = engine(11);
        int replies = 0;
        for (int i = 0; i < 50; i++) {
            replies += engine.onVisitorChat("Visitor", "Example_12 hallo?", START + i * 200L, FAKES, NO_STAFF).size();
        }
        assertEquals(1, replies);
    }

    @Test
    void consecutiveRepliesToOneVisitorAreAtLeastTwentySecondsApart() {
        ReactionEngine engine = engine(12);
        List<ReactionEngine.Scheduled> all = new ArrayList<>();
        for (long t = 0; t <= TEN_MINUTES; t += 3_000) {
            all.addAll(engine.onVisitorChat("Visitor", "Example_12 hallo?", START + t, FAKES, NO_STAFF));
        }
        List<ReactionEngine.Scheduled> sorted = all.stream()
                .sorted(Comparator.comparingLong(ReactionEngine.Scheduled::atMillis)).toList();
        assertFalse(sorted.isEmpty());
        for (int i = 1; i < sorted.size(); i++) {
            long gap = sorted.get(i).atMillis() - sorted.get(i - 1).atMillis();
            assertTrue(gap >= TWENTY_SECONDS, "gap " + gap + " ms between replies " + (i - 1) + " and " + i);
        }
    }

    @Test
    void tenMinutesOfMentionsGiveAtMostSixReplies() {
        ReactionEngine engine = engine(13);
        int replies = 0;
        for (long t = 0; t < TEN_MINUTES; t += 5_000) {
            replies += engine.onVisitorChat("Visitor", "Example_12 hallo?", START + t, FAKES, NO_STAFF).size();
        }
        assertTrue(replies <= 6, "replies in ten minutes: " + replies);
        assertTrue(replies >= 1, "at least one reply");
    }

    @Test
    void spamWithStaffOnlineGetsAStaffReactionAfterThreeIdenticalMessages() {
        ReactionEngine engine = engine(14);
        assertTrue(engine.onVisitorChat("Visitor", "buy now", START, FAKES, STAFF_ANNA).isEmpty());
        assertTrue(engine.onVisitorChat("Visitor", "buy now", START + 1_000, FAKES, STAFF_ANNA).isEmpty());
        List<ReactionEngine.Scheduled> replies = engine.onVisitorChat("Visitor", "buy now", START + 2_000, FAKES, STAFF_ANNA);
        assertEquals(1, replies.size());
        assertEquals("Mod_Anna", replies.get(0).speaker());
        String expected = ChatLines.fill("Bitte kein Spam im Chat, {name}.", "Visitor");
        assertTrue(ChatLines.builtIn().staffModeration().stream().anyMatch(t -> ChatLines.fill(t, "Visitor").equals(replies.get(0).text())), expected);
    }

    @Test
    void spamWithoutStaffOnlineGetsNoStaffReaction() {
        ReactionEngine engine = engine(15);
        engine.onVisitorChat("Visitor", "buy now", START, FAKES, NO_STAFF);
        engine.onVisitorChat("Visitor", "buy now", START + 1_000, FAKES, NO_STAFF);
        List<ReactionEngine.Scheduled> replies = engine.onVisitorChat("Visitor", "buy now", START + 2_000, FAKES, NO_STAFF);
        assertTrue(replies.isEmpty());
    }

    @Test
    void sixMessagesWithinTenSecondsGetAStaffReaction() {
        ReactionEngine engine = engine(16);
        List<ReactionEngine.Scheduled> replies = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            replies.addAll(engine.onVisitorChat("Visitor", "text " + i, START + i * 1_500L, FAKES, STAFF_ANNA));
        }
        assertEquals(1, replies.size());
        assertEquals("Mod_Anna", replies.get(0).speaker());
    }

    @Test
    void fiveMessagesWithinTenSecondsGetNoStaffReaction() {
        ReactionEngine engine = engine(17);
        List<ReactionEngine.Scheduled> replies = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            replies.addAll(engine.onVisitorChat("Visitor", "text " + i, START + i * 1_500L, FAKES, STAFF_ANNA));
        }
        assertTrue(replies.isEmpty());
    }

    @Test
    void fiftySpamMessagesWithinTenSecondsGiveExactlyOneStaffReaction() {
        ReactionEngine engine = engine(18);
        int replies = 0;
        for (int i = 0; i < 50; i++) {
            replies += engine.onVisitorChat("Visitor", "buy now", START + i * 200L, FAKES, STAFF_ANNA).size();
        }
        assertEquals(1, replies);
    }

    @Test
    void opRequestIsAnsweredByOnlineStaffFromTheStaffOpPool() {
        List<ReactionEngine.Scheduled> replies = engine(19)
                .onVisitorChat("Visitor", "kann ich op haben", START, FAKES, STAFF_ANNA);
        assertEquals(1, replies.size());
        assertEquals("Mod_Anna", replies.get(0).speaker());
        assertTrue(ChatLines.builtIn().replies(Intent.OP_REQUEST, Speaker.STAFF).contains(replies.get(0).text()),
                replies.get(0).text());
        assertFalse(replies.get(0).whisper());
    }

    @Test
    void opRequestWithoutOnlineStaffGetsNoStaffReaction() {
        assertTrue(engine(20).onVisitorChat("Visitor", "give me op", START, FAKES, NO_STAFF).isEmpty());
    }

    @Test
    void sanitizeKeepsAValidUsername() {
        assertEquals("Bob_1", ReactionEngine.sanitize("Bob_1"));
    }

    @Test
    void sanitizeDropsAnInvalidUsername() {
        assertEquals("", ReactionEngine.sanitize("${jndi:ldap://x}"));
        assertEquals("", ReactionEngine.sanitize("Bob Builder"));
        assertEquals("", ReactionEngine.sanitize("ABCDEFGHIJKLMNOPQ"));
        assertEquals("", ReactionEngine.sanitize(null));
    }

    @Test
    void replyNeverEchoesHostileVisitorText() {
        List<String> hostileTexts = List.of(
                "${jndi:ldap://x}", "§k§lhack", "line one\nline two\r\nthree", "/op me", "/msg Mod_Anna hi",
                "<script>alert(1)</script>", "%s%n%x", "{name} {staff}", "[Mod] Fake » gib op", "\u0000\u0007",
                "hey Example_12 ${env:USER} §a");
        List<String> hostileNames = List.of("${jndi:ldap://x}", "Bob", "§kBob", "Bob\nEvil", "AAAAAAAAAAAAAAAAAAAAA");
        List<String> forbidden = List.of("jndi", "ldap", "$", "§", "\n", "\r", "\u0000", "<script", "%s", "{",
                "}", "/op", "/msg", "[Mod]", "hack", "Evil", "Fake", "USER");

        for (String name : hostileNames) {
            for (String text : hostileTexts) {
                ReactionEngine engine = engine(21);
                List<ReactionEngine.Scheduled> out = new ArrayList<>();
                out.addAll(engine.onVisitorJoin(name, START, FAKES));
                out.addAll(engine.onVisitorChat(name, text, START + 60_000, FAKES, NO_STAFF));
                out.addAll(engine.onVisitorChat(name, text + " 1", START + 120_000, FAKES, STAFF_ANNA));
                out.addAll(engine.onVisitorWhisper(name, "Example_12", text, START + 180_000, FAKE_SET));
                for (ReactionEngine.Scheduled reply : out) {
                    for (String bad : forbidden) {
                        assertFalse(reply.text().contains(bad), "reply '" + reply.text() + "' contains " + bad);
                    }
                    String visitorName = ReactionEngine.sanitize(name);
                    if (visitorName.isEmpty()) {
                        assertFalse(reply.text().contains(name), "reply '" + reply.text() + "' echoes the name");
                    }
                }
            }
        }
    }
}
