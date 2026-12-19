package dev.legate.common.protocol;

/**
 * Known FML2/FML3 handshake message discriminators carried inside {@code fml:loginwrapper}
 * targeting the {@code fml:handshake} channel.
 */
public enum FmlHandshakeType {
    S2C_MOD_LIST(1),
    C2S_MOD_LIST_REPLY(2),
    S2C_REGISTRY(3),
    S2C_CONFIG_DATA(4),
    S2C_MOD_DATA(5),
    S2C_RESET(98),
    C2S_ACKNOWLEDGE(99),
    UNKNOWN(-1);

    private final int id;

    FmlHandshakeType(int id) {
        this.id = id;
    }

    public int id() {
        return id;
    }

    public boolean isClientToServer() {
        return this == C2S_MOD_LIST_REPLY || this == C2S_ACKNOWLEDGE;
    }

    public boolean isServerToClient() {
        return this == S2C_MOD_LIST
                || this == S2C_REGISTRY
                || this == S2C_CONFIG_DATA
                || this == S2C_MOD_DATA
                || this == S2C_RESET;
    }

    public static FmlHandshakeType fromId(int id) {
        for (FmlHandshakeType value : values()) {
            if (value.id == id) {
                return value;
            }
        }
        return UNKNOWN;
    }
}
