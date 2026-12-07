package minitai.server;

import java.security.SecureRandom;
import java.util.HexFormat;
import minitai.model.User;

/** In-memory browser and companion sessions. Restart revokes every session. */
final class WebSessions {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Session[] entries = new Session[1024];
    private final long ttlMillis;

    private record Session(String token, User user, long expiresAt) { }

    WebSessions(int ttlSeconds) {
        ttlMillis = Math.max(1, Math.min(ttlSeconds, 28800)) * 1000L;
    }

    /** Issues a random bearer token without exposing any account material. */
    synchronized String issue(User user) {
        long now = System.currentTimeMillis();
        int slot = -1;
        for (int i = 0; i < entries.length; i++) {
            if (entries[i] == null || entries[i].expiresAt() <= now) {
                slot = i;
                break;
            }
        }
        if (slot < 0) throw new IllegalStateException("Too many active sessions. Sign out on another device and retry.");
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        entries[slot] = new Session(token, user, now + ttlMillis);
        return token;
    }

    synchronized User userFor(String token) {
        int index = indexOf(token);
        return index < 0 ? null : entries[index].user();
    }

    synchronized void revoke(String token) {
        int index = indexOf(token);
        if (index >= 0) entries[index] = null;
    }

    synchronized void revokeOtherSessions(User user, String currentToken) {
        for (int i = 0; i < entries.length; i++) {
            Session session = entries[i];
            if (session != null && session.user() == user && !session.token().equals(currentToken)) {
                entries[i] = null;
            }
        }
    }

    private int indexOf(String token) {
        if (token.length() != 64) return -1;
        long now = System.currentTimeMillis();
        for (int i = 0; i < entries.length; i++) {
            Session session = entries[i];
            if (session == null) continue;
            if (session.expiresAt() <= now) entries[i] = null;
            else if (session.token().equals(token)) return i;
        }
        return -1;
    }
}
