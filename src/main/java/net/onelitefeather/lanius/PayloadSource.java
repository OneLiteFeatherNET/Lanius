package net.onelitefeather.lanius;

/** Where a payload pattern was found. */
enum PayloadSource {
    USERNAME("username"),
    CHAT("chat"),
    COMMAND("command"),
    SERVER_ADDRESS("server_address");

    private final String contractName;

    PayloadSource(String contractName) {
        this.contractName = contractName;
    }

    String contractName() {
        return contractName;
    }
}
