package net.onelitefeather.lanius;

/** Kinds of payload pattern the honeypot detects in attacker-controlled text. */
enum PayloadKind {
    JNDI("jndi"),
    URL("url"),
    OVERSIZED("oversized");

    private final String contractName;

    PayloadKind(String contractName) {
        this.contractName = contractName;
    }

    String contractName() {
        return contractName;
    }
}
