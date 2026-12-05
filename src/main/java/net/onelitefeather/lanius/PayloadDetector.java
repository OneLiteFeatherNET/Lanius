package net.onelitefeather.lanius;

import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** Pure detection of payload kinds. Never evaluates or logs the text it inspects. */
final class PayloadDetector {

    private static final int OVERSIZED_LENGTH = 256;

    private PayloadDetector() {
    }

    /** Each kind appears at most once per text. */
    static Set<PayloadKind> detect(@Nullable String text) {
        EnumSet<PayloadKind> kinds = EnumSet.noneOf(PayloadKind.class);
        if (text == null) {
            return kinds;
        }
        if (text.contains("${")) {
            kinds.add(PayloadKind.JNDI);
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("http://") || lower.contains("https://")) {
            kinds.add(PayloadKind.URL);
        }
        if (text.length() > OVERSIZED_LENGTH) {
            kinds.add(PayloadKind.OVERSIZED);
        }
        return kinds;
    }
}
