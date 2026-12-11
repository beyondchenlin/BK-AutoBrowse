package com.example.videobrowseassistant;

/**
 * Process-memory copy of the device token the user typed into the gateway card.
 * It is never written to disk. The accessibility service can read it for a stuck-state
 * vision call; an empty token means the call must not be sent.
 */
final class ModelGatewaySession {
    private static volatile String deviceToken = "";

    private ModelGatewaySession() {
    }

    static void updateToken(String raw) {
        deviceToken = InteractionSession.normalize(raw, 512);
    }

    static String token() {
        String current = deviceToken;
        return current == null ? "" : current;
    }

    static void clear() {
        deviceToken = "";
    }
}
