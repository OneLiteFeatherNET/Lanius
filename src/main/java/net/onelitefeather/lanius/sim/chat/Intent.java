package net.onelitefeather.lanius.sim.chat;

/** What a visitor's text is about. Selects the reply pool; the text itself is never used as output. */
public enum Intent {
    GREETING,
    QUESTION,
    HELP,
    INSULT,
    OP_REQUEST,
    GENERIC
}
