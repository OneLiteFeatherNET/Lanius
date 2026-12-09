package net.onelitefeather.lanius.sim.chat;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatLinesTest {

    private static final Pattern GERMAN_MARKER = Pattern.compile(
            "(?i)(?<![\\p{L}])(ich|nicht|wer|ist|du|bin|hab|der|die|das|und|mit|kann|wie|hat|nen|gibts|wann|"
                    + "jemand|mal|bitte|danke|schon|heute|hier|euch|leute|komm|wieso|ein|eine|gleich|dann|noch|"
                    + "könnt|kommt|will|nach|auf|über|bei|für|sind|mein|meine|ne|jo|so|wirklich|ach)(?![\\p{L}])");

    private final ChatLines lines = ChatLines.builtIn();

    @Test
    void normalPoolHasAtLeast120Lines() {
        assertTrue(lines.normal().size() >= 120, "normal pool has " + lines.normal().size() + " lines");
    }

    @Test
    void normalPoolIsMostlyGerman() {
        long german = lines.normal().stream().filter(line -> GERMAN_MARKER.matcher(line).find()).count();
        double share = (double) german / lines.normal().size();
        assertTrue(share >= 0.55, "German share is " + share);
    }

    @Test
    void normalPoolContainsEnglishLines() {
        assertTrue(lines.normal().contains("anyone up for bedwars"));
    }

    @Test
    void normalPoolHasNoPlaceholders() {
        assertFalse(lines.normal().stream().anyMatch(line -> line.contains("{")));
    }

    @Test
    void greetingPoolUsesNamePlaceholder() {
        assertTrue(lines.greetings().contains("hi {name}"));
    }

    @Test
    void staffOpAnswerIsTheFixedNoticeText() {
        assertTrue(lines.replies(Intent.OP_REQUEST, Speaker.STAFF)
                .contains("Nein, OP gibt es nicht. Bewirb dich im Discord."));
    }

    @Test
    void normalOpAnswerIsLolNein() {
        assertTrue(lines.replies(Intent.OP_REQUEST, Speaker.NORMAL).contains("lol nein"));
    }

    @Test
    void everyIntentHasReplyLinesForBothSpeakers() {
        for (Intent intent : Intent.values()) {
            for (Speaker speaker : Speaker.values()) {
                assertFalse(lines.replies(intent, speaker).isEmpty(), intent + " " + speaker);
            }
        }
    }

    @Test
    void moderationAndAnnouncementPoolsAreNonEmpty() {
        assertFalse(lines.staffModeration().isEmpty());
        assertFalse(lines.staffAnnouncements().isEmpty());
        assertFalse(lines.staffActions().isEmpty());
        assertFalse(lines.broadcasts().isEmpty());
    }

    @Test
    void staffActionsNameTheStaffAndTheTarget() {
        assertTrue(lines.staffActions().stream().allMatch(line -> line.contains("{staff}") || line.contains("{target}")));
    }

    @Test
    void poolsAreUnmodifiable() {
        List<String> normal = lines.normal();
        org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class, () -> normal.add("x"));
    }

    @Test
    void fillRemovesNameAndItsPunctuationWhenNoNameIsKnown() {
        assertEquals("Bitte kein Spam im Chat.", ChatLines.fill("Bitte kein Spam im Chat, {name}.", ""));
    }

    @Test
    void fillReplacesNameWhenKnown() {
        assertEquals("hi Bob_1", ChatLines.fill("hi {name}", "Bob_1"));
    }
}
