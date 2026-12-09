package net.onelitefeather.lanius.sim.chat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pattern matching only: no text is evaluated or executed. */
class IntentClassifierTest {

    @ParameterizedTest(name = "greeting: {0}")
    @ValueSource(strings = {"hi", "hey", "moin", "hallo", "hello there", "Servus alle"})
    void classifiesGreetings(String text) {
        assertEquals(Intent.GREETING, IntentClassifier.classify(text));
    }

    @ParameterizedTest(name = "question: {0}")
    @ValueSource(strings = {"hat wer diamanten?", "where is spawn", "wer ist online?", "lag?", "is the server down"})
    void classifiesQuestions(String text) {
        assertEquals(Intent.QUESTION, IntentClassifier.classify(text));
    }

    @ParameterizedTest(name = "help: {0}")
    @CsvSource({
            "hilfe bitte",
            "wie komm ich zu skyblock",
            "how do i get out",
            "kann mir wer helfen",
            "I need help"
    })
    void classifiesHelpRequests(String text) {
        assertEquals(Intent.HELP, IntentClassifier.classify(text));
    }

    @ParameterizedTest(name = "insult: {0}")
    @ValueSource(strings = {"du bist echt ein noob", "you are so dumb", "stfu", "du idiot"})
    void classifiesInsults(String text) {
        assertEquals(Intent.INSULT, IntentClassifier.classify(text));
    }

    @ParameterizedTest(name = "op request: {0}")
    @ValueSource(strings = {"kann ich op haben", "give me op", "gib mir op bitte", "can i get admin"})
    void classifiesOpRequests(String text) {
        assertEquals(Intent.OP_REQUEST, IntentClassifier.classify(text));
    }

    @ParameterizedTest(name = "generic: {0}")
    @ValueSource(strings = {"lol", "gg", "brb", "ich farm sand"})
    void classifiesGenericText(String text) {
        assertEquals(Intent.GENERIC, IntentClassifier.classify(text));
    }

    @org.junit.jupiter.api.Test
    void opRequestIsCaseInsensitive() {
        assertEquals(Intent.OP_REQUEST, IntentClassifier.classify("GIVE ME OP"));
    }

    @org.junit.jupiter.api.Test
    void opMatchesWholeWordOnly() {
        assertEquals(Intent.GENERIC, IntentClassifier.classify("ich bin das opfer"));
    }
}
