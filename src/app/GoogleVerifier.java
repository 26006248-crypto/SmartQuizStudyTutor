package app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import model.AuthenticationException;
import model.InvalidInputException;

/**
 * Checks a "Sign in with Google" ID token. Google's tokeninfo endpoint verifies the signature;
 * this class then checks that the token was made for our client ID, by Google, is not expired
 * and has a verified email. Uses HttpURLConnection and String-method JSON parsing (Json.parse).
 */
public class GoogleVerifier {
    private static final String TOKENINFO = "https://oauth2.googleapis.com/tokeninfo?id_token=";
    private final String clientId;

    public GoogleVerifier(String clientId) {
        this.clientId = clientId == null ? "" : clientId.trim();
    }

    public boolean isConfigured() { return !clientId.isEmpty(); }

    public String getClientId() { return clientId; }

    /** Returns {googleId, email, name} for a valid token, or throws AuthenticationException. */
    public String[] verify(String idToken) throws AuthenticationException {
        if (!isConfigured()) throw new AuthenticationException("Google sign-in is not set up on this server.");
        if (idToken == null || idToken.isBlank() || idToken.length() > 4096) {
            throw new AuthenticationException("Google did not send a sign-in token.");
        }
        String reply;
        int status;
        try {
            HttpURLConnection c = (HttpURLConnection) URI.create(TOKENINFO
                    + URLEncoder.encode(idToken.trim(), StandardCharsets.UTF_8)).toURL().openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            if (in != null) try (InputStream input = in) { input.transferTo(buffer); }
            reply = buffer.toString(StandardCharsets.UTF_8);
            c.disconnect();
        } catch (IOException offline) {
            throw new AuthenticationException("Could not reach Google to check the sign-in. Try again.");
        }
        if (status != 200) throw new AuthenticationException("Google sign-in was not accepted. Try again.");
        Json.Body t;
        try {
            t = Json.parse(reply);
        } catch (InvalidInputException bad) {
            throw new AuthenticationException("Google sent an unexpected reply.");
        }
        String issuer = t.get("iss");
        if (!t.get("aud").equals(clientId)) throw new AuthenticationException("This Google sign-in was made for another app.");
        if (!issuer.equals("accounts.google.com") && !issuer.equals("https://accounts.google.com")) {
            throw new AuthenticationException("This sign-in did not come from Google.");
        }
        long expires;
        try {
            expires = Long.parseLong(t.get("exp").trim());
        } catch (NumberFormatException bad) {
            throw new AuthenticationException("Google sent an unexpected reply.");
        }
        if (expires < System.currentTimeMillis() / 1000) throw new AuthenticationException("The Google sign-in expired. Try again.");
        if (!t.get("email_verified").trim().equalsIgnoreCase("true")) {
            throw new AuthenticationException("Your Google email is not verified.");
        }
        String googleId = t.get("sub").trim();
        String email = t.get("email").trim().toLowerCase();
        if (googleId.isEmpty() || email.isEmpty()) throw new AuthenticationException("Google did not share your email.");
        return new String[]{googleId, email, t.get("name").trim()};
    }
}
