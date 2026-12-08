
package studyroom;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class StudyRoomManager {

    private static final Path HISTORY_FILE =
            Path.of("studyroom_sessions.txt");

    private long startTime;
    private long accumulatedSeconds;
    private boolean running;
    private boolean sessionActive;

    private String currentRoom = "The Quiet Library";
    private String currentTopic = "";

    private int totalSessions;
    private long totalStudySeconds;

    public StudyRoomManager() {
        loadStatistics();
    }

    public void startSession(String room, String topic) {
        if (sessionActive) {
            throw new IllegalStateException(
                    "Please end your current session first."
            );
        }

        currentRoom = room;
        currentTopic = topic;
        accumulatedSeconds = 0;
        startTime = System.currentTimeMillis();
        running = true;
        sessionActive = true;
    }

    public void pauseSession() {
        if (!sessionActive || !running) {
            return;
        }

        accumulatedSeconds +=
                (System.currentTimeMillis() - startTime) / 1000;

        running = false;
    }

    public void resumeSession() {
        if (!sessionActive || running) {
            return;
        }

        startTime = System.currentTimeMillis();
        running = true;
    }

    public long getElapsedSeconds() {
        if (!sessionActive) {
            return accumulatedSeconds;
        }

        if (running) {
            return accumulatedSeconds
                    + (System.currentTimeMillis() - startTime) / 1000;
        }

        return accumulatedSeconds;
    }

    public void endSession() throws IOException {
        if (!sessionActive) {
            throw new IllegalStateException(
                    "There is no active study session."
            );
        }

        if (running) {
            accumulatedSeconds +=
                    (System.currentTimeMillis() - startTime) / 1000;
        }

        running = false;
        sessionActive = false;

        saveSession();

        totalSessions++;
        totalStudySeconds += accumulatedSeconds;
    }

    private void saveSession() throws IOException {
        LocalDateTime now = LocalDateTime.now();

        String date = now.format(
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        );

        String safeTopic = currentTopic
                .replace("|", "/")
                .replace("\n", " ");

        String safeRoom = currentRoom
                .replace("|", "/");

        try (BufferedWriter writer = Files.newBufferedWriter(
                HISTORY_FILE,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
        )) {
            writer.write(date + "|"
                    + safeRoom + "|"
                    + safeTopic + "|"
                    + accumulatedSeconds);
            writer.newLine();
        }
    }

    private void loadStatistics() {
        if (!Files.exists(HISTORY_FILE)) {
            return;
        }

        try {
            for (String line : Files.readAllLines(
                    HISTORY_FILE, StandardCharsets.UTF_8)) {

                String[] parts = line.split("\\|", -1);

                if (parts.length == 4) {
                    try {
                        long seconds = Long.parseLong(parts[3]);

                        totalSessions++;
                        totalStudySeconds += seconds;

                    } catch (NumberFormatException ignored) {
                        // Skip invalid records.
                    }
                }
            }
        } catch (IOException ignored) {
            // Statistics will start from zero if the file cannot be read.
        }
    }

    public boolean isRunning() {
        return running;
    }

    public boolean hasActiveSession() {
        return sessionActive;
    }

    public String getCurrentRoom() {
        return currentRoom;
    }

    public String getCurrentTopic() {
        return currentTopic;
    }

    public int getTotalSessions() {
        return totalSessions;
    }

    public long getTotalStudySeconds() {
        return totalStudySeconds;
    }
}
