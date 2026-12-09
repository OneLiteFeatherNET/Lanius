package net.onelitefeather.lanius.sim.chat;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Built-in line pools for the fake lobby chat. Mostly German with some English, casual slang included.
 * Templates use {@code {name}}, {@code {staff}} and {@code {target}}; the pools are fixed data and immutable.
 */
public final class ChatLines {

    private static final List<String> NORMAL = List.of(
            "hat wer diamanten?", "lag?", "gg", "wer kommt mit farmen", "brb", "lol",
            "lol das war knapp", "wer hat nen netherstar?", "ich hab grad 3 eisen gefunden",
            "jemand bock auf bedwars?", "kann mir wer bei den elytren helfen", "der server laggt heute voll",
            "wie viel kostet vip?", "bin gleich wieder da", "ez", "nice build am spawn", "wer will zu skyblock?",
            "hab mein haus verloren xD", "gibts hier nen shop?", "wann kommt die nächste season?",
            "bin müde, geh schlafen", "ist der event heute?", "nope, noch nicht", "hat jemand nen tipp für die farm?",
            "das ding is so broken", "hab grad nen creeper gesehen", "gg wp", "wer ist online?",
            "ich brauch dringend nen pickaxe", "ne danke", "ja klar", "lmao", "xD", "omg der boss",
            "wer hilft mir beim bauen?", "könnt ihr mal ins spawn kommen", "bin neu hier",
            "wie lange dauert die warteschlange", "kennt wer den besten enchant?", "anyone up for bedwars",
            "anyone got diamonds?", "is the server down?", "gonna grind some xp, brb", "lol that was insane",
            "who wants to trade?", "wait what happened", "how do i get to skyblock", "nice, thanks",
            "any good shops around here?", "ok ok fair", "wtf that lag", "does anyone have a spare elytra",
            "let's go bedwars", "i'm stuck in the hole lol", "gg everyone", "anyone here from germany?",
            "yo this lobby is nice", "where do i find the shop?", "same here lol", "pls someone help me",
            "ich hab schon wieder verloren :/", "kommt wer mit zur insel?", "bro der hat mich gekillt",
            "ok bis später", "der mob spawner ist kaputt", "hab 2k münzen gefarmt",
            "eigentlich ganz cool hier", "hab heute keine lust mehr", "wer ist der beste builder?",
            "gleich gibts pizza", "fast 3 uhr, ich geh pennen", "nochmal bitte", "lol wer hat das gebaut",
            "wie spät ist es da bei euch?", "gute nacht leute", "kann man hier fliegen?", "too laggy, leaving",
            "wer spielt survival?", "bin grad auf skyblock insel 3", "super lobby", "heute mal kein pvp",
            "wieso ist der server so leer", "ich will nen kuchen", "anyone wanna raid?",
            "hahaha das ist so gut", "hat wer nen anker für mich?", "pvp arena wer?",
            "vielen dank für die hilfe", "boah der lag", "hi everyone", "ist das ein bug oder normal?",
            "I'm so bored", "gib mir mal 5 eisen", "jo, bin da", "gg, nice fight", "nice try lol",
            "wer kann mir ein haus bauen", "das update war mega", "ich hab 3 tage nicht geschlafen lol",
            "hab den drachen besiegt", "wo ist das end portal?", "anyone know how to get xp fast?",
            "damn, what a clutch", "I want a pet", "okay this server is actually fun",
            "wer ist heute bei bedwars dabei?", "meine maus ist kaputt", "nach dem restart wieder online",
            "ich bin auf der suche nach nem team", "never gonna give up lol", "bruh", "ich hol mir nen kaffee",
            "so, wer kommt mit?", "keiner da? :(", "is it just me or is it laggy", "bro kannst du mal chillen",
            "ich farm grad sand", "ahh nicht schon wieder", "ach komm schon", "fair enough", "was geht ab hier",
            "hab nen dude gefragt, keine antwort", "shopkeeper ist offline?", "cool, danke dir", "damn lol",
            "wer hat den mob farm gebaut", "ich glaub das ist ein bug");

    private static final List<String> GREETINGS = List.of(
            "hi {name}", "wb {name}", "hey", "moin", "hey {name}", "hallo {name}", "willkommen {name}");

    private static final List<String> QUESTION_REPLIES = List.of(
            "gute frage", "keine ahnung ehrlich gesagt", "frag mal im chat", "weiß ich nicht sorry",
            "hm, glaub schon?", "no clue, sorry", "lol keine ahnung", "wieso fragst du?");

    private static final List<String> HELP_REPLIES = List.of(
            "schau mal in /help rein", "probier /spawn oder /warp", "frag im discord nach, die helfen",
            "einfach /help eingeben", "try /help lol", "check /warp list");

    private static final List<String> INSULT_REPLIES = List.of(
            "bro chill", "lol okay", "ok und?", "mimimi", "ruhig bleiben digga", "not nice bro", "wow, nice");

    private static final List<String> OP_NORMAL_REPLIES = List.of(
            "lol nein", "haha nope", "träum weiter", "lmao nein", "ne bro, op gibts nicht");

    private static final List<String> GENERIC_REPLIES = List.of(
            "lol", "haha", "ja", "stimmt", "same", "ahah ok", "nice", "wirklich?", "hm ja", "ok",
            "hey {name}, was gibts?", "{name} lol ja");

    private static final List<String> STAFF_OP_REPLIES = List.of(
            "Nein, OP gibt es nicht. Bewirb dich im Discord.",
            "Kein OP für niemanden, sorry. Bewerbungen laufen im Discord.",
            "OP gibt es nicht. Wer mitarbeiten will: Bewerbung im Discord.",
            "No OP here. Apply on the Discord if you want to help out.");

    private static final List<String> STAFF_GENERIC_REPLIES = List.of(
            "Schau in /help, da steht alles.", "Frag im Discord nach, der Support hilft dir.",
            "Danke für den Hinweis.", "Hilfe gibt's im Discord.", "Bitte keine Beleidigungen, {name}.");

    private static final List<String> STAFF_MODERATION = List.of(
            "Bitte kein Spam im Chat, {name}.", "Hacks werden hier gebannt.", "{name}, bitte halte dich an die Regeln.",
            "Keine Werbung im Chat, {name}.", "Beleidigungen werden gemutet. Bitte fair bleiben.",
            "Bitte keine Caps und kein Spam im Chat.", "Regelverstoß gemeldet, {name}.");

    private static final List<String> STAFF_ANNOUNCEMENTS = List.of(
            "Server-Neustart heute um 4 Uhr.", "Vergesst nicht zu voten: /vote",
            "Neues Update ist live, schaut im Discord vorbei.", "Der Shop wurde aktualisiert: /shop",
            "Event heute um 20 Uhr am Spawn.", "Bewerbungen für Builder sind offen, siehe Discord.");

    private static final List<String> STAFF_ACTIONS = List.of(
            "{staff} hat {target} für 1h gemutet (Spam)", "{target} wurde von {staff} gekickt.",
            "{staff} hat {target} für 30 Minuten gemutet (Werbung)", "{staff} hat {target} gekickt (Beleidigung).");

    private static final List<String> BROADCASTS = List.of(
            "Vergesst nicht zu voten: /vote", "Server-Neustart heute um 4 Uhr.", "Tipp: Mit /help siehst du alle Befehle.",
            "Neue Season: schaut am Spawn vorbei!", "Shop-Update ist live: /shop",
            "Bewerbungen für Builder sind offen, siehe Discord.", "Bitte keine Werbung im Chat. Danke!");

    private static final ChatLines BUILT_IN = new ChatLines();

    private final Map<Intent, List<String>> normalReplies = new EnumMap<>(Intent.class);
    private final Map<Intent, List<String>> staffReplies = new EnumMap<>(Intent.class);

    private ChatLines() {
        normalReplies.put(Intent.GREETING, GREETINGS);
        normalReplies.put(Intent.QUESTION, QUESTION_REPLIES);
        normalReplies.put(Intent.HELP, HELP_REPLIES);
        normalReplies.put(Intent.INSULT, INSULT_REPLIES);
        normalReplies.put(Intent.OP_REQUEST, OP_NORMAL_REPLIES);
        normalReplies.put(Intent.GENERIC, GENERIC_REPLIES);

        staffReplies.put(Intent.GREETING, GREETINGS);
        staffReplies.put(Intent.QUESTION, STAFF_GENERIC_REPLIES);
        staffReplies.put(Intent.HELP, STAFF_GENERIC_REPLIES);
        staffReplies.put(Intent.INSULT, STAFF_MODERATION);
        staffReplies.put(Intent.OP_REQUEST, STAFF_OP_REPLIES);
        staffReplies.put(Intent.GENERIC, STAFF_GENERIC_REPLIES);
    }

    /** The shared, immutable built-in pools. */
    public static ChatLines builtIn() {
        return BUILT_IN;
    }

    /** Casual chat from regular fake players. */
    public List<String> normal() {
        return NORMAL;
    }

    /** Greetings, with {@code {name}} for the visitor or another player. */
    public List<String> greetings() {
        return GREETINGS;
    }

    /** Reply pool for an intent and the speaker kind. */
    public List<String> replies(Intent intent, Speaker speaker) {
        Map<Intent, List<String>> pools = speaker == Speaker.STAFF ? staffReplies : normalReplies;
        return pools.get(intent);
    }

    /** Staff moderation notices. {@code {name}} is a player, never the visitor's raw text. */
    public List<String> staffModeration() {
        return STAFF_MODERATION;
    }

    /** Staff announcements in chat. */
    public List<String> staffAnnouncements() {
        return STAFF_ANNOUNCEMENTS;
    }

    /** Fake moderation actions about other fake players: {@code {staff}} and {@code {target}}. */
    public List<String> staffActions() {
        return STAFF_ACTIONS;
    }

    /** Server broadcasts, sent a few times an hour. */
    public List<String> broadcasts() {
        return BROADCASTS;
    }

    /**
     * Replaces {@code {name}} with a name. An empty name removes the placeholder together with the punctuation
     * in front of it, so "Chat, {name}." becomes "Chat.".
     */
    static String fill(String template, String name) {
        if (name == null || name.isEmpty()) {
            return template.replaceAll("[ ,:]*\\{name\\}", "").trim();
        }
        return template.replace("{name}", name);
    }
}
