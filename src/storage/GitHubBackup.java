package storage;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;

/**
 * Keeps the .txt data files safe on hosts whose disk is wiped on every restart (such as Render's
 * free plan). On start it copies the files from a private GitHub repository into the data folder;
 * after a change it commits the changed files back (one commit for all of them, at most every
 * {@link #PUSH_INTERVAL_MS} ms, and once more when the server shuts down).
 *
 * Settings come from environment variables, never from source code:
 * GITHUB_TOKEN (fine-grained token with Contents read/write on that one repository),
 * GITHUB_REPO ("owner/name"), GITHUB_BRANCH (default "main") and GITHUB_DATA_PATH (default "data").
 * The token is never printed or logged. JSON is built and read with String methods only.
 */
public class GitHubBackup {
    public static final long PUSH_INTERVAL_MS = 30_000;
    private static final int MAX_FILES = 64;
    private static final String API = "https://api.github.com";

    private final String token;
    private final String repo;
    private final String branch;
    private final String dataPath;
    private Path folder;

    // Plain arrays instead of a collection: file names and whether each one changed since the last push.
    private final String[] names = new String[MAX_FILES];
    private final boolean[] dirty = new boolean[MAX_FILES];
    private int nameCount = 0;

    private boolean pushAllowed = false;   // false until a restore succeeded, so a failed restore never overwrites GitHub
    private int restoredFiles = 0;
    private Thread worker;
    private volatile boolean running;

    public GitHubBackup(String token, String repo, String branch, String dataPath) {
        this.token = token.trim();
        this.repo = repo.trim();
        this.branch = branch == null || branch.isBlank() ? "main" : branch.trim();
        String p = dataPath == null || dataPath.isBlank() ? "data" : dataPath.trim();
        while (p.startsWith("/")) p = p.substring(1);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        this.dataPath = p;
    }

    /** Returns a backup configured from the environment, or null when GITHUB_TOKEN / GITHUB_REPO are not set. */
    public static GitHubBackup fromEnvironment() {
        String token = System.getenv("GITHUB_TOKEN");
        String repo = System.getenv("GITHUB_REPO");
        if (token == null || token.isBlank() || repo == null || repo.indexOf('/') <= 0) return null;
        return new GitHubBackup(token, repo, System.getenv("GITHUB_BRANCH"), System.getenv("GITHUB_DATA_PATH"));
    }

    public String describe() { return repo + " (branch " + branch + ", folder " + dataPath + "/)"; }

    public int getRestoredFiles() { return restoredFiles; }

    public boolean isPushAllowed() { return pushAllowed; }

    // ------------------------------------------------------------------ restore

    /**
     * Downloads every .txt file under GITHUB_DATA_PATH into the data folder. Tries 3 times. If it
     * still fails, backups stay switched off for this run, so the empty local folder can never
     * replace the real data on GitHub.
     */
    public void restore(Path dataFolder) {
        this.folder = dataFolder;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                Files.createDirectories(dataFolder);
                restoredFiles = download(dataFolder);
                pushAllowed = true;
                System.out.println("GitHub backup: restored " + restoredFiles + " data file(s) from " + describe() + ".");
                return;
            } catch (IOException failure) {
                System.out.println("GitHub backup: restore attempt " + attempt + " failed: " + failure.getMessage());
                sleep(2000L * attempt);
            }
        }
        System.out.println("GitHub backup: could not restore, so backups are OFF for this run to protect the saved data. "
                + "Check GITHUB_TOKEN / GITHUB_REPO and restart.");
    }

    private int download(Path dataFolder) throws IOException {
        Response tree = call("GET", "/repos/" + repo + "/git/trees/" + branch + "?recursive=1", null);
        if (tree.status == 404 || tree.status == 409) {
            throw new IOException("branch '" + branch + "' not found (create the repository with a README first)");
        }
        tree.requireOk();
        int start = tree.body.indexOf("\"tree\"");
        if (start < 0) throw new IOException("unexpected reply from GitHub");
        String prefix = dataPath.isEmpty() ? "" : dataPath + "/";
        int count = 0;
        int pos = tree.body.indexOf('{', start);
        while (pos >= 0) {
            int end = tree.body.indexOf('}', pos);
            if (end < 0) break;
            String entry = tree.body.substring(pos, end + 1);
            String path = field(entry, "path");
            String type = field(entry, "type");
            String sha = field(entry, "sha");
            String name = path.startsWith(prefix) ? path.substring(prefix.length()) : "";
            if (type.equals("blob") && isDataFileName(name)) {
                Response blob = call("GET", "/repos/" + repo + "/git/blobs/" + sha, null);
                blob.requireOk();
                String encoded = field(blob.body, "content").replace("\\n", "").replace("\n", "");
                byte[] bytes = Base64.getMimeDecoder().decode(encoded);
                Path temp = dataFolder.resolve(name + ".tmp");
                Files.write(temp, bytes);
                Files.move(temp, dataFolder.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                count++;
            }
            pos = tree.body.indexOf('{', end);
        }
        return count;
    }

    /** Only plain file names ending in .txt (no folders, no "..") are restored or pushed. */
    private static boolean isDataFileName(String name) {
        return name.endsWith(".txt") && !name.equals("ai_log.txt") && name.indexOf('/') < 0 && name.indexOf('\\') < 0 && !name.startsWith(".")
                && name.length() <= 80;
    }

    // ------------------------------------------------------------------ change tracking

    /** Called by DataStore after a file is written. */
    public synchronized void markDirty(String fileName) {
        if (!isDataFileName(fileName)) return;
        for (int i = 0; i < nameCount; i++) {
            if (names[i].equals(fileName)) { dirty[i] = true; return; }
        }
        if (nameCount < MAX_FILES) {
            names[nameCount] = fileName;
            dirty[nameCount] = true;
            nameCount++;
        }
    }

    /** Marks the given files as changed when they exist (used on the very first run to upload them). */
    public void markAllDirty(String[] fileNames) {
        if (folder == null) return;
        for (String name : fileNames) {
            if (Files.isRegularFile(folder.resolve(name))) markDirty(name);
        }
    }

    /** Starts the background thread that pushes changes every PUSH_INTERVAL_MS. */
    public void start() {
        if (worker != null) return;
        running = true;
        worker = new Thread(() -> {
            while (running) {
                sleep(PUSH_INTERVAL_MS);
                if (running) flush();
            }
        }, "github-backup");
        worker.setDaemon(true);
        worker.start();
    }

    private final Object pushLock = new Object();

    /** Takes the names of the changed files and clears their flags (a later change marks them again). */
    private synchronized String[] takeDirty() {
        String[] batch = new String[nameCount];
        int batchCount = 0;
        for (int i = 0; i < nameCount; i++) {
            if (dirty[i]) { batch[batchCount++] = names[i]; dirty[i] = false; }
        }
        String[] exact = new String[batchCount];
        for (int i = 0; i < batchCount; i++) exact[i] = batch[i];
        return exact;
    }

    /**
     * Pushes every changed file now (also called on shutdown). The network work runs outside the
     * lock used by markDirty, so saving data is never slowed down by GitHub. Failures keep the
     * files marked for the next try.
     */
    public void flush() {
        if (!pushAllowed || folder == null) return;
        synchronized (pushLock) {
            String[] batch = takeDirty();
            if (batch.length == 0) return;
            try {
                commit(batch, batch.length);
            } catch (IOException first) {
                try {
                    commit(batch, batch.length);   // one retry, e.g. when the branch moved in between
                } catch (IOException failure) {
                    for (String name : batch) markDirty(name);
                    System.out.println("GitHub backup: push failed, will retry: " + failure.getMessage());
                }
            }
        }
    }

    public void stop() {
        running = false;
        flush();
    }

    /** One commit containing the current content of the given files. */
    private void commit(String[] files, int count) throws IOException {
        Response ref = call("GET", "/repos/" + repo + "/git/ref/heads/" + branch, null);
        ref.requireOk();
        String parent = field(ref.body.substring(Math.max(0, ref.body.indexOf("\"object\""))), "sha");
        Response parentCommit = call("GET", "/repos/" + repo + "/git/commits/" + parent, null);
        parentCommit.requireOk();
        String baseTree = field(parentCommit.body.substring(Math.max(0, parentCommit.body.indexOf("\"tree\""))), "sha");

        StringBuilder entries = new StringBuilder();
        int written = 0;
        for (int i = 0; i < count; i++) {
            Path file = folder.resolve(files[i]);
            if (!Files.isRegularFile(file)) continue;
            String content = Files.readString(file, StandardCharsets.UTF_8);
            if (written > 0) entries.append(',');
            String path = dataPath.isEmpty() ? files[i] : dataPath + "/" + files[i];
            entries.append("{\"path\":").append(quote(path))
                    .append(",\"mode\":\"100644\",\"type\":\"blob\",\"content\":").append(quote(content)).append('}');
            written++;
        }
        if (written == 0) return;
        Response tree = call("POST", "/repos/" + repo + "/git/trees",
                "{\"base_tree\":" + quote(baseTree) + ",\"tree\":[" + entries + "]}");
        tree.requireOk();
        String treeSha = field(tree.body, "sha");
        Response newCommit = call("POST", "/repos/" + repo + "/git/commits",
                "{\"message\":" + quote("SmartQuiz data backup (" + written + " file(s))") + ",\"tree\":" + quote(treeSha)
                        + ",\"parents\":[" + quote(parent) + "]}");
        newCommit.requireOk();
        String commitSha = field(newCommit.body, "sha");
        Response update = call("PATCH", "/repos/" + repo + "/git/refs/heads/" + branch,
                "{\"sha\":" + quote(commitSha) + ",\"force\":false}");
        update.requireOk();
    }

    // ------------------------------------------------------------------ HTTP + JSON helpers

    private static final class Response {
        final int status;
        final String body;

        Response(int status, String body) { this.status = status; this.body = body; }

        void requireOk() throws IOException {
            if (status < 200 || status > 299) {
                String message = field(body, "message");
                throw new IOException("GitHub returned HTTP " + status + (message.isEmpty() ? "" : " (" + message + ")"));
            }
        }
    }

    /** The JDK's HttpClient (java.net.http) is used here because HttpURLConnection cannot send PATCH. */
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private Response call(String method, String path, String json) throws IOException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(API + path))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "SmartQuiz-data-backup");
        if (json == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json; charset=utf-8")
                    .method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        }
        try {
            HttpResponse<String> reply = http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(reply.statusCode(), reply.body() == null ? "" : reply.body());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
    }

    /** The first string value of "name" in the JSON text (enough for GitHub's flat replies). */
    static String field(String json, String name) {
        String key = "\"" + name + "\"";
        int k = json.indexOf(key);
        if (k < 0) return "";
        int colon = json.indexOf(':', k + key.length());
        if (colon < 0) return "";
        int i = colon + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) i++;
        if (i >= json.length() || json.charAt(i) != '"') return "";
        StringBuilder out = new StringBuilder();
        for (i = i + 1; i < json.length(); i++) {
            char ch = json.charAt(i);
            if (ch == '"') return out.toString();
            if (ch == '\\' && i + 1 < json.length()) {
                char next = json.charAt(++i);
                if (next == 'n') out.append('\n');
                else if (next == 't') out.append('\t');
                else if (next == 'r') out.append('\r');
                else if (next == 'u' && i + 4 < json.length()) {
                    out.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                    i += 4;
                } else out.append(next);
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }

    static String quote(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (ch < 0x20) out.append(String.format("\\u%04x", (int) ch));
                    else out.append(ch);
            }
        }
        return out.append('"').toString();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        }
    }
}
