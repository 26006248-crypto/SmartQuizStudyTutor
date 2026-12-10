package ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;

/**
 * The single class that talks to the AI. Every AI request goes through ask(String prompt).
 * It reads API_KEY, API_URL and API_MODEL from config.txt, sends an OpenAI-compatible
 * Chat Completions request with java.net.HttpURLConnection, extracts the reply with
 * String methods (indexOf / substring / charAt) and appends every reply to ai_log.txt.
 * Any failure is reported as AIServiceException so callers can fall back gracefully.
 */
public class AIHelper {
    private static final int MAX_REPLY_BYTES = 1_048_576;

    private final Path configFile;
    private final Path logFile;

    public AIHelper(Path configFile, Path logFile) {
        this.configFile = configFile;
        this.logFile = logFile;
    }

    /** True when config.txt exists and has a key that is not the placeholder. */
    public boolean isConfigured() {
        try {
            String[] config = readConfig();
            return !config[0].isEmpty() && !config[1].isEmpty() && !config[2].isEmpty();
        } catch (AIServiceException missing) {
            return false;
        }
    }

    /**
     * One line describing whether a key was found, for the startup message. It never contains the key,
     * only its length, so a wrongly pasted key (spaces, quotes, missing characters) is easy to spot.
     */
    public String statusLine() {
        try {
            String[] config = readConfig();
            if (config[0].isEmpty()) return "AI offline: API_KEY in " + configFile + " is empty or still the placeholder.";
            if (config[1].isEmpty() || config[2].isEmpty()) return "AI offline: API_URL or API_MODEL is missing in " + configFile + ".";
            String source = !env("API_KEY").isEmpty() || !env("GEMINI_API_KEY").isEmpty()
                    ? "the environment" : configFile.toString();
            return "AI ready: key loaded from " + source + " (" + config[0].length() + " characters, model "
                    + config[2] + ").";
        } catch (AIServiceException missing) {
            return missing.getMessage();
        }
    }

    /** Sends one prompt to the AI and returns its reply text. */
    public String ask(String prompt) throws AIServiceException {
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new AIServiceException("The AI prompt is empty.");
        }
        String[] config = readConfig();
        String key = config[0];
        String url = config[1];
        String model = config[2];
        if (key.isEmpty() || url.isEmpty() || model.isEmpty()) {
            throw new AIServiceException("AI is offline: fill in API_KEY, API_URL and API_MODEL in config.txt.");
        }
        HttpURLConnection connection = null;
        try {
            URI endpoint = URI.create(url);
            if (!"https".equalsIgnoreCase(endpoint.getScheme()) || endpoint.getHost() == null) {
                throw new AIServiceException("API_URL in config.txt must be an https:// address.");
            }
            connection = (HttpURLConnection) endpoint.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(60000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Authorization", "Bearer " + key);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setDoOutput(true);
            String body = "{\"model\":" + quote(model)
                    + ",\"messages\":[{\"role\":\"system\",\"content\":"
                    + quote("You are SmartQuiz, a friendly study tutor for Universiti Malaya students. "
                    + "Be accurate, concise and encouraging.")
                    + "},{\"role\":\"user\",\"content\":" + quote(prompt) + "}]}";
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                String detail = redact(errorDetail(connection.getErrorStream()), key);
                throw new AIServiceException("AI service returned HTTP " + status
                        + (detail.isEmpty() ? "." : ": " + detail));
            }
            String json;
            try (InputStream input = connection.getInputStream()) {
                byte[] bytes = input.readNBytes(MAX_REPLY_BYTES + 1);
                if (bytes.length > MAX_REPLY_BYTES) throw new AIServiceException("The AI reply was too large.");
                json = new String(bytes, StandardCharsets.UTF_8);
            }
            String reply = extractContent(json);
            log(prompt, reply);
            return reply;
        } catch (AIServiceException failure) {
            log(prompt, "FAILED (offline fallback used): " + redact(failure.getMessage(), key));
            throw failure;
        } catch (IOException | IllegalArgumentException failure) {
            log(prompt, "FAILED (offline fallback used): " + failure.getClass().getSimpleName());
            throw new AIServiceException("AI is unavailable (check your internet connection and config.txt).",
                    failure);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    /** Free Google Gemini model, used when only a key is given in the environment (OpenAI-compatible endpoint). */
    static final String DEFAULT_URL = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
    static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";

    private static String env(String name) {
        String value = System.getenv(name);
        return value == null ? "" : value.trim();
    }

    /**
     * Returns {key, url, model}. Environment variables (API_KEY or GEMINI_API_KEY, API_URL, API_MODEL) are
     * used first, so a hosted server (Render) needs no config.txt and the key never enters Git or the image.
     * With only a key in the environment, the free Gemini model is used. Otherwise config.txt is read;
     * MODEL is accepted as an alias of API_MODEL.
     */
    private String[] readConfig() throws AIServiceException {
        String envKey = env("API_KEY").isEmpty() ? env("GEMINI_API_KEY") : env("API_KEY");
        if (!envKey.isEmpty()) {
            String url = env("API_URL").isEmpty() ? DEFAULT_URL : env("API_URL");
            String model = env("API_MODEL").isEmpty() ? DEFAULT_MODEL : env("API_MODEL");
            return new String[]{envKey, url, model};
        }
        String key = "";
        String url = "";
        String model = "";
        if (!Files.exists(configFile)) {
            throw new AIServiceException("AI is offline: no API key. Set API_KEY (or GEMINI_API_KEY) on the server, "
                    + "or copy config.example.txt to config.txt and add your key.");
        }
        try (BufferedReader reader = Files.newBufferedReader(configFile, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("#")) continue;
                int equals = line.indexOf('=');
                if (equals < 0) continue;
                String name = line.substring(0, equals).trim();
                String value = line.substring(equals + 1).trim();
                if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                    value = value.substring(1, value.length() - 1).trim();
                }
                if (name.equals("API_KEY")) key = value;
                else if (name.equals("API_URL")) url = value;
                else if (name.equals("API_MODEL") || name.equals("MODEL")) model = value;
            }
        } catch (IOException failure) {
            throw new AIServiceException("AI is offline: config.txt could not be read.", failure);
        }
        if (key.equalsIgnoreCase("your_api_key_here")) key = "";
        return new String[]{key, url, model};
    }

    private synchronized void log(String prompt, String reply) {
        String entry = "[" + LocalDateTime.now().withNano(0) + "]" + System.lineSeparator()
                + "PROMPT: " + prompt.replace("\n", " / ") + System.lineSeparator()
                + "REPLY: " + reply.replace("\n", System.lineSeparator() + "       ") + System.lineSeparator()
                + "----" + System.lineSeparator();
        try {
            if (logFile.getParent() != null) Files.createDirectories(logFile.getParent());
            Files.writeString(logFile, entry, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // Logging must never stop the student from seeing the reply.
        }
    }

    /** Escapes a Java string as a JSON string literal (with quotes). */
    public static String quote(String value) {
        StringBuilder result = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': result.append("\\\""); break;
                case '\\': result.append("\\\\"); break;
                case '\n': result.append("\\n"); break;
                case '\r': result.append("\\r"); break;
                case '\t': result.append("\\t"); break;
                default:
                    if (c < 32) result.append(String.format("\\u%04x", (int) c));
                    else result.append(c);
            }
        }
        return result.append('"').toString();
    }

    /**
     * Finds choices[0].message.content in the reply using indexOf, then decodes the JSON string.
     */
    static String extractContent(String json) throws AIServiceException {
        int choices = json.indexOf("\"choices\"");
        int message = choices < 0 ? -1 : json.indexOf("\"message\"", choices);
        int content = message < 0 ? -1 : json.indexOf("\"content\"", message);
        if (content < 0) throw new AIServiceException("The AI reply did not contain any text.");
        int colon = json.indexOf(':', content + 9);
        int start = colon < 0 ? -1 : json.indexOf('"', colon);
        if (start < 0) throw new AIServiceException("The AI reply did not contain any text.");
        String text = readJsonString(json, start).trim();
        if (text.isEmpty()) throw new AIServiceException("The AI returned an empty reply.");
        return text;
    }

    /** Decodes the JSON string literal that starts at the given quote. */
    static String readJsonString(String json, int openingQuote) throws AIServiceException {
        StringBuilder value = new StringBuilder();
        int i = openingQuote + 1;
        while (i < json.length()) {
            char c = json.charAt(i++);
            if (c == '"') return value.toString();
            if (c != '\\') {
                value.append(c);
                continue;
            }
            if (i >= json.length()) break;
            char code = json.charAt(i++);
            switch (code) {
                case 'n': value.append('\n'); break;
                case 'r': value.append('\r'); break;
                case 't': value.append('\t'); break;
                case 'b': value.append('\b'); break;
                case 'f': value.append('\f'); break;
                case 'u':
                    if (i + 4 > json.length()) throw new AIServiceException("The AI reply was cut off.");
                    try {
                        value.append((char) Integer.parseInt(json.substring(i, i + 4), 16));
                    } catch (NumberFormatException bad) {
                        throw new AIServiceException("The AI reply was not valid JSON.");
                    }
                    i += 4;
                    break;
                default: value.append(code);
            }
        }
        throw new AIServiceException("The AI reply was cut off.");
    }

    /**
     * Removes the API key, and anything that looks like an API key, from text before it is shown or
     * logged. Some providers repeat part of the key in their error messages.
     */
    static String redact(String text, String key) {
        String safe = text;
        if (key != null && key.length() >= 4) {
            safe = safe.replace(key, "[hidden key]");
            if (key.length() >= 8) {
                safe = safe.replace(key.substring(0, 8), "[hidden]").replace(key.substring(key.length() - 4), "[hidden]");
            }
        }
        // Common key shapes: OpenAI "sk-...", Google "AIza...", and long random tokens.
        return safe.replaceAll("sk-[A-Za-z0-9_\\-*]{4,}", "[hidden key]")
                .replaceAll("AIza[A-Za-z0-9_\\-]{10,}", "[hidden key]")
                .replaceAll("[A-Za-z0-9_\\-]{32,}", "[hidden]");
    }

    /** Pulls a short "message" out of an error reply so the user sees why the call failed. */
    private static String errorDetail(InputStream error) {
        if (error == null) return "";
        try (InputStream input = error) {
            String json = new String(input.readNBytes(8192), StandardCharsets.UTF_8);
            int field = json.indexOf("\"message\"");
            if (field < 0) return "";
            int start = json.indexOf('"', json.indexOf(':', field) + 1);
            String text = start < 0 ? "" : readJsonString(json, start);
            return text.length() > 200 ? text.substring(0, 200) + "..." : text;
        } catch (IOException | AIServiceException | RuntimeException unreadable) {
            return "";
        }
    }
}
