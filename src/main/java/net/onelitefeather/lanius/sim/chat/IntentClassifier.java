package net.onelitefeather.lanius.sim.chat;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Classifies a visitor's text by a few keyword patterns in German and English. Matching only: the text is never
 * evaluated, executed or echoed. The first matching pattern wins, in the order of {@link Intent}'s checks.
 */
public final class IntentClassifier {

    private static final String WORD_START = "(?<![\\p{L}\\p{N}_])";
    private static final String WORD_END = "(?![\\p{L}\\p{N}_])";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final Pattern OP_REQUEST = Pattern.compile(WORD_START
            + "(?:op|opme|operator|admin|adminrechte|mod|moderator)" + WORD_END, FLAGS);

    private static final Pattern INSULT = Pattern.compile(WORD_START
            + "(?:noob|idiot|dumm|dumb|trottel|lappen|kacke|scheiße|scheisse|shit|fuck|bastard|stfu|hurensohn"
            + "|trash|garbage|loser|stupid)" + WORD_END, FLAGS);

    private static final Pattern HELP = Pattern.compile(WORD_START
            + "(?:hilfe|hilft|helfen|help|wie komm|wie kann ich|wie geht|wie funktioniert|how do i|how can i"
            + "|how to|anyone help)" + WORD_END, FLAGS);

    private static final Pattern GREETING = Pattern.compile("^\\s*(?:hi|hey|hallo|hello|moin|servus|yo|sup|wb"
            + "|willkommen|guten (?:morgen|tag|abend))" + WORD_END, FLAGS);

    private static final Pattern QUESTION = Pattern.compile("\\?|^\\s*(?:wer|wie|wo|was|warum|wann|welche"
            + "|welcher|welches|wieso|weshalb|who|what|where|why|when|how|does|do|is|are|anyone|hat|gibt|kann"
            + "|can|could|will)" + WORD_END, FLAGS);

    private IntentClassifier() {
    }

    /** Returns the intent of the text; {@link Intent#GENERIC} when nothing matches or the text is null. */
    public static Intent classify(String text) {
        if (text == null) {
            return Intent.GENERIC;
        }
        if (OP_REQUEST.matcher(text).find()) {
            return Intent.OP_REQUEST;
        }
        if (INSULT.matcher(text).find()) {
            return Intent.INSULT;
        }
        if (HELP.matcher(text).find()) {
            return Intent.HELP;
        }
        if (GREETING.matcher(text).find()) {
            return Intent.GREETING;
        }
        if (QUESTION.matcher(text.toLowerCase(Locale.ROOT)).find()) {
            return Intent.QUESTION;
        }
        return Intent.GENERIC;
    }
}
