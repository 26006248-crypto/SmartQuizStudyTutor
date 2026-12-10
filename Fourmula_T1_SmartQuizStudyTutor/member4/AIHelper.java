package member4;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;

public final class AIHelper {
    private final Path config;
    private final Path log;

    public AIHelper() {
        this(Path.of("config.txt"), Path.of("ai_log.txt"));
    }

    AIHelper(Path config, Path log) {
        this.config = config;
        this.log = log;
    }

    public String ask(String prompt) throws AIServiceException {
        if (prompt == null || prompt.isBlank()) {
            throw new AIServiceException("Enter a question first.");
        }
        HttpURLConnection connection = null;
        try {
            String key = "", url = "", model = "";
            try (var reader = Files.newBufferedReader(config)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int separator = line.indexOf('=');
                    if (separator < 0) continue;
                    String value = line.substring(separator + 1).trim();
                    switch (line.substring(0, separator).trim()) {
                        case "API_KEY": key = value; break;
                        case "API_URL": url = value; break;
                        case "API_MODEL": model = value; break;
                        default: break;
                    }
                }
            }
            if (key.isBlank() || url.isBlank() || model.isBlank()) {
                throw new AIServiceException("Complete API_KEY, API_URL and API_MODEL in config.txt.");
            }
            URI endpoint = URI.create(url);
            if (!"https".equalsIgnoreCase(endpoint.getScheme()) || endpoint.getHost() == null) {
                throw new AIServiceException("API_URL must be a valid HTTPS endpoint.");
            }
            connection = (HttpURLConnection) endpoint.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(20000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Authorization", "Bearer " + key);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setDoOutput(true);
            String body = "{\"model\":" + quote(model)
                    + ",\"messages\":[{\"role\":\"user\",\"content\":" + quote(prompt) + "}]}";
            try (var output = connection.getOutputStream()) {
                output.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new AIServiceException("AI service returned HTTP " + status + ".");
            }
            String reply;
            try (var input = connection.getInputStream()) {
                byte[] bytes = input.readNBytes(1_048_577);
                if (bytes.length > 1_048_576) throw new AIServiceException("AI response is too large.");
                reply = explanation(new String(bytes, StandardCharsets.UTF_8));
            }
            appendLog(prompt, reply);
            return reply;
        } catch (IOException | IllegalArgumentException failure) {
            throw new AIServiceException("AI could not load its configuration, complete the request, or write its log.", failure);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private synchronized void appendLog(String prompt, String reply) throws IOException {
        Files.writeString(log, "[" + LocalDateTime.now() + "] USER_PROMPT: "
                + quote(prompt) + " | AI_RESPONSE: " + quote(reply) + System.lineSeparator(),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    static String quote(String value) {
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

    static String explanation(String json) throws AIServiceException {
        Json cursor = new Json(json);
        cursor.field("choices");
        cursor.expect('[');
        cursor.field("message");
        cursor.field("content");
        String result = cursor.string();
        if (result.isBlank()) throw new AIServiceException("The AI returned an empty explanation.");
        return result;
    }

    private static final class Json {
        private final String text;
        private int index;

        Json(String text) { this.text = text; }

        char peek() {
            while (index < text.length() && Character.isWhitespace(text.charAt(index))) index++;
            return index == text.length() ? '\0' : text.charAt(index);
        }

        void expect(char token) throws AIServiceException {
            if (peek() != token) throw invalid();
            index++;
        }

        void field(String name) throws AIServiceException {
            expect('{');
            while (peek() != '}') {
                String key = string();
                expect(':');
                if (key.equals(name)) return;
                skip(0);
                if (peek() != ',') break;
                index++;
            }
            throw invalid();
        }

        void skip(int depth) throws AIServiceException {
            if (depth > 64) throw invalid();
            char token = peek();
            if (token == '"') {
                string();
            } else if (token == '{' || token == '[') {
                char end = token == '{' ? '}' : ']';
                index++;
                if (peek() != end) {
                    do {
                        if (token == '{') {
                            string();
                            expect(':');
                        }
                        skip(depth + 1);
                        if (peek() != ',') break;
                        index++;
                    } while (true);
                }
                expect(end);
            } else {
                int start = index;
                while (index < text.length() && ",]} \t\r\n".indexOf(text.charAt(index)) < 0) index++;
                if (start == index) throw invalid();
            }
        }

        String string() throws AIServiceException {
            expect('"');
            StringBuilder value = new StringBuilder();
            while (index < text.length()) {
                char c = text.charAt(index++);
                if (c == '"') return value.toString();
                if (c < 32) throw invalid();
                if (c != '\\') {
                    value.append(c);
                    continue;
                }
                if (index == text.length()) throw invalid();
                switch (text.charAt(index++)) {
                    case '"': value.append('"'); break;
                    case '\\': value.append('\\'); break;
                    case '/': value.append('/'); break;
                    case 'b': value.append('\b'); break;
                    case 'f': value.append('\f'); break;
                    case 'n': value.append('\n'); break;
                    case 'r': value.append('\r'); break;
                    case 't': value.append('\t'); break;
                    case 'u':
                        if (index + 4 > text.length()) throw invalid();
                        try {
                            value.append((char) Integer.parseInt(text.substring(index, index + 4), 16));
                        } catch (NumberFormatException failure) {
                            throw invalid();
                        }
                        index += 4;
                        break;
                    default: throw invalid();
                }
            }
            throw invalid();
        }

        AIServiceException invalid() {
            return new AIServiceException("AI response did not contain a readable explanation.");
        }
    }
}
