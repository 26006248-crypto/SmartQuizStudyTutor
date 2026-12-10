package service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signed login tokens: {@code base64url(userId|expiresAt) + "." + base64url(HMAC-SHA256)}.
 * Nothing is stored on the server, so tokens keep working after a restart as long as
 * SESSION_SECRET stays the same. Without SESSION_SECRET a random secret is used, and everyone
 * has to log in again after a restart.
 */
public class SessionTokens {
    public static final long LIFETIME_SECONDS = 30L * 24 * 60 * 60;   // 30 days

    private final byte[] secret;
    private final boolean persistent;

    public SessionTokens(String configuredSecret) {
        if (configuredSecret != null && configuredSecret.trim().length() >= 32) {
            secret = configuredSecret.trim().getBytes(StandardCharsets.UTF_8);
            persistent = true;
        } else {
            secret = new byte[32];
            new SecureRandom().nextBytes(secret);
            persistent = false;
        }
    }

    /** True when SESSION_SECRET was set, so logins survive a server restart. */
    public boolean isPersistent() { return persistent; }

    public String issue(String userId) {
        long expires = System.currentTimeMillis() / 1000 + LIFETIME_SECONDS;
        String payload = userId.trim().toUpperCase() + "|" + expires;
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        return b64.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + b64.encodeToString(sign(payload));
    }

    /** The user ID inside a valid, unexpired token, or null. */
    public String verify(String token) {
        if (token == null) return null;
        int dot = token.indexOf('.');
        if (dot <= 0) return null;
        try {
            String payload = new String(Base64.getUrlDecoder().decode(token.substring(0, dot)), StandardCharsets.UTF_8);
            byte[] signature = Base64.getUrlDecoder().decode(token.substring(dot + 1));
            if (!MessageDigest.isEqual(signature, sign(payload))) return null;
            int bar = payload.lastIndexOf('|');
            if (bar <= 0) return null;
            long expires = Long.parseLong(payload.substring(bar + 1));
            if (expires < System.currentTimeMillis() / 1000) return null;
            return payload.substring(0, bar);
        } catch (IllegalArgumentException damaged) {
            return null;
        }
    }

    private byte[] sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (Exception unavailable) {
            throw new IllegalStateException("HmacSHA256 is not available.", unavailable);
        }
    }
}
