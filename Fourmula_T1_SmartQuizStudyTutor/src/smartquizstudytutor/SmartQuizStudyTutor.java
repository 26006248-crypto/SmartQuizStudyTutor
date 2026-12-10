package smartquizstudytutor;

import ai.AIHelper;
import ai.AITutor;
import app.ApiServer;
import app.ConsoleMenu;
import app.GoogleVerifier;
import service.SessionTokens;
import storage.GitHubBackup;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Scanner;
import service.LearningHub;
import storage.DataStore;

/**
 * Entry point of SmartQuiz - UM Learning Hub.
 *
 *   java -cp build/classes smartquizstudytutor.SmartQuizStudyTutor            text menu (Scanner)
 *   java -cp build/classes smartquizstudytutor.SmartQuizStudyTutor --server   API server only
 *   optional: --port=8080 --data=data --config=config.txt --web=web   (web interface at http://localhost:8080/)
 *             --host=127.0.0.1 (default, this PC only); --host=0.0.0.0 for a hosted run such as Docker/Render
 *             --port=env uses the PORT environment variable (set by Render), or 8080 if it is missing
 *
 * Data is stored in .txt files in the data folder; the AI key is read from config.txt.
 *
 * @author loo chia hui (original), upgraded for SmartQuiz - UM Learning Hub
 */
public class SmartQuizStudyTutor {

    public static void main(String[] args) {
        boolean serverOnly = false;
        int port = 8080;
        Path dataFolder = Path.of("data");
        Path config = Path.of("config.txt");
        Path web = Path.of("web");
        String host = "127.0.0.1";
        for (String arg : args) {
            if (arg.startsWith("--web=")) web = Path.of(arg.substring(6));
            if (arg.equals("--server")) serverOnly = true;
            else if (arg.equals("--port=env")) port = parsePort(System.getenv("PORT") == null ? "8080" : System.getenv("PORT"));
            else if (arg.startsWith("--port=")) port = parsePort(arg.substring(7));
            else if (arg.startsWith("--host=")) host = arg.substring(7).trim();
            else if (arg.startsWith("--data=")) dataFolder = Path.of(arg.substring(7));
            else if (arg.startsWith("--config=")) config = Path.of(arg.substring(9));
        }
        // Optional GitHub backup of the data files (for hosts that wipe the disk, e.g. Render's free plan).
        GitHubBackup backup = GitHubBackup.fromEnvironment();
        if (backup != null) backup.restore(dataFolder);
        LearningHub hub;
        try {
            DataStore store = new DataStore(dataFolder);
            AITutor tutor = new AITutor(new AIHelper(config, dataFolder.resolve("ai_log.txt")));
            hub = new LearningHub(store, tutor);
            System.out.println(hub.aiStatusLine());   // never prints the key itself
            if (store.getSkippedLines() > 0) {
                System.out.println("Warning: " + store.getSkippedLines() + " damaged line(s) in the data files were skipped.");
            }
            if (backup != null) {
                store.setBackup(backup);
                if (backup.isPushAllowed() && backup.getRestoredFiles() == 0) backup.markAllDirty(DataStore.DATA_FILES);   // first run: upload the new files
                backup.start();
                Runtime.getRuntime().addShutdownHook(new Thread(backup::stop));
            }
        } catch (IOException failure) {
            System.out.println("Could not open the data folder " + dataFolder.toAbsolutePath() + ": " + failure.getMessage());
            return;
        }
        ApiServer api = new ApiServer(hub, port, readSetting(config, "ALLOWED_ORIGIN"));
        api.setWebFolder(web);
        api.setHost(host);
        SessionTokens tokens = new SessionTokens(System.getenv("SESSION_SECRET"));
        if (!tokens.isPersistent()) {
            System.out.println("Note: SESSION_SECRET is not set, so users must log in again after each restart.");
        }
        api.setAuth(tokens, new GoogleVerifier(System.getenv("GOOGLE_CLIENT_ID")));
        if (serverOnly) {
            try {
                api.start();
                if (!api.getHost().equals("127.0.0.1") && !api.getHost().equals("localhost")) {
                    System.out.println("Listening on " + api.getHost() + ":" + port + " (reachable from other machines).");
                }
                if (api.hasWebInterface()) System.out.println("SmartQuiz web app: http://localhost:" + port + "/");
                System.out.println("SmartQuiz API running at http://localhost:" + port + "/api/health");
                System.out.println("Data folder: " + dataFolder.toAbsolutePath());
                System.out.println("Press Ctrl+C to stop.");
                Runtime.getRuntime().addShutdownHook(new Thread(api::stop));
            } catch (IOException failure) {
                System.out.println("Could not start the server on port " + port + ": " + failure.getMessage());
            }
            return;
        }
        Scanner in = new Scanner(System.in);
        try {
            new ConsoleMenu(hub, api, in).run();
        } catch (IllegalStateException inputClosed) {
            System.out.println("\nInput closed. Data has been saved.");
            api.stop();
        }
    }

    private static int parsePort(String text) {
        try {
            int port = Integer.parseInt(text.trim());
            if (port > 0 && port < 65536) return port;
        } catch (NumberFormatException ignored) {
            // use the default below
        }
        System.out.println("Invalid port '" + text + "', using 8080.");
        return 8080;
    }

    /** Reads one KEY=VALUE setting from config.txt, or "" if it is missing. */
    private static String readSetting(Path config, String key) {
        if (!Files.exists(config)) return "";
        try (BufferedReader reader = Files.newBufferedReader(config, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                int equals = line.indexOf('=');
                if (equals > 0 && line.substring(0, equals).trim().equals(key)) return line.substring(equals + 1).trim();
            }
        } catch (IOException unreadable) {
            return "";
        }
        return "";
    }
}
