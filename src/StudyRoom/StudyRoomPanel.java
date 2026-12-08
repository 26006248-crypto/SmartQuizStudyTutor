package member4;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * Single-computer SmartStudy Room prototype.
 *
 * This version is intentionally local-only. Participant names are clearly
 * marked as demo participants; they are not real network users.
 */
public final class StudyRoomPanel extends JPanel {

    private static final Path HISTORY_FILE = Path.of("studyroom_sessions.txt");
    private static final String[] ROOMS = {
        "The Quiet Library",
        "Late Night Study",
        "Focus Lounge",
        "Coding Corner",
        "Exam Preparation"
    };
    private static final String[] DEMO_PARTICIPANTS = {
        "Mia  ·  Focusing  ·  18 min",
        "Daniel  ·  On a break",
        "Aiden  ·  Focusing  ·  32 min",
        "You  ·  Not started"
    };
    private static final String[] ENCOURAGEMENTS = {
        "Keep going!",
        "You got this!",
        "One step at a time!",
        "Take a short break if you need one!",
        "Great job staying focused!"
    };

    private final String studentName;
    private final JComboBox<String> roomChoice = new JComboBox<>(ROOMS);
    private final JTextField topicField = new JTextField(20);
    private final JCheckBox shareTopic = new JCheckBox("Show my topic in this room");
    private final JLabel roomDescription = new JLabel("Choose a room and start your study session.");
    private final JLabel timerLabel = new JLabel("00:00:00", SwingConstants.CENTER);
    private final JLabel statusLabel = new JLabel("Status: Not focusing");
    private final JLabel topicPreview = new JLabel("Currently studying: Not shared");
    private final JTextArea participantsArea = new JTextArea(8, 24);
    private final JTextArea messageArea = new JTextArea(8, 24);
    private final JTextArea historyArea = new JTextArea(8, 32);
    private final JButton startButton = new JButton("Start Focus");
    private final JButton pauseButton = new JButton("Pause");
    private final JButton endButton = new JButton("End Session");
    private final JButton sendButton = new JButton("Send encouragement");
    private final JComboBox<String> encouragementChoice = new JComboBox<>(ENCOURAGEMENTS);

    private final javax.swing.Timer clock;
    private boolean running;
    private boolean paused;
    private long startedAtNanos;
    private long accumulatedNanos;
    private long displayedSeconds;
    private String sessionTopic = "";

    public StudyRoomPanel(String studentName) {
        super(new BorderLayout(12, 12));
        this.studentName = studentName == null || studentName.isBlank()
                ? "Student" : studentName;

        setBorder(new EmptyBorder(16, 16, 16, 16));
        add(buildHeader(), BorderLayout.NORTH);
        add(buildMainContent(), BorderLayout.CENTER);
        add(buildBottom(), BorderLayout.SOUTH);

        pauseButton.setEnabled(false);
        endButton.setEnabled(false);
        clock = new javax.swing.Timer(1000, event -> updateTimer());
        refreshParticipants();
        refreshHistory();
        updateTopicPreview();

        roomChoice.addActionListener(event -> {
            roomDescription.setText("You are viewing: " + roomChoice.getSelectedItem()
                    + "  ·  Local demo room");
            refreshParticipants();
        });
        shareTopic.addActionListener(event -> updateTopicPreview());
        topicField.addActionListener(event -> updateTopicPreview());
        startButton.addActionListener(event -> startFocus());
        pauseButton.addActionListener(event -> togglePause());
        endButton.addActionListener(event -> endFocus());
        sendButton.addActionListener(event -> sendEncouragement());
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(8, 8));
        JLabel title = new JLabel("SmartStudy Room");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        JLabel subtitle = new JLabel("Study together, stay focused, and keep making progress.");
        JPanel text = new JPanel(new GridLayout(0, 1, 2, 2));
        text.add(title);
        text.add(subtitle);
        header.add(text, BorderLayout.NORTH);

        JPanel roomRow = new JPanel(new BorderLayout(8, 4));
        roomRow.add(new JLabel("Choose a study room:"), BorderLayout.WEST);
        roomRow.add(roomChoice, BorderLayout.CENTER);
        header.add(roomRow, BorderLayout.CENTER);
        header.add(roomDescription, BorderLayout.SOUTH);
        return header;
    }

    private JPanel buildMainContent() {
        JPanel main = new JPanel(new GridLayout(1, 2, 12, 0));

        JPanel left = new JPanel(new BorderLayout(8, 8));
        left.setBorder(BorderFactory.createTitledBorder("Your focus session"));

        JPanel controls = new JPanel(new GridLayout(0, 1, 6, 6));
        JPanel topicRow = new JPanel(new BorderLayout(6, 4));
        topicRow.add(new JLabel("Currently studying (optional):"), BorderLayout.NORTH);
        topicRow.add(topicField, BorderLayout.CENTER);
        controls.add(topicRow);
        controls.add(shareTopic);

        timerLabel.setFont(timerLabel.getFont().deriveFont(Font.BOLD, 34f));
        controls.add(timerLabel);
        controls.add(statusLabel);
        controls.add(topicPreview);

        JPanel buttons = new JPanel(new GridLayout(1, 3, 6, 6));
        buttons.add(startButton);
        buttons.add(pauseButton);
        buttons.add(endButton);
        controls.add(buttons);

        left.add(controls, BorderLayout.NORTH);
        historyArea.setEditable(false);
        historyArea.setLineWrap(true);
        historyArea.setWrapStyleWord(true);
        left.add(new JScrollPane(historyArea), BorderLayout.CENTER);

        JPanel right = new JPanel(new GridLayout(2, 1, 0, 10));
        JPanel participants = new JPanel(new BorderLayout(6, 6));
        participants.setBorder(BorderFactory.createTitledBorder("Room participants"));
        participantsArea.setEditable(false);
        participantsArea.setLineWrap(true);
        participants.add(new JScrollPane(participantsArea), BorderLayout.CENTER);
        JLabel localNote = new JLabel("Demo participants only — multiplayer is not connected.");
        participants.add(localNote, BorderLayout.SOUTH);

        JPanel encouragement = new JPanel(new BorderLayout(6, 6));
        encouragement.setBorder(BorderFactory.createTitledBorder("Encouragement corner"));
        messageArea.setEditable(false);
        messageArea.setLineWrap(true);
        messageArea.setWrapStyleWord(true);
        encouragement.add(new JScrollPane(messageArea), BorderLayout.CENTER);
        JPanel sendRow = new JPanel(new BorderLayout(6, 4));
        sendRow.add(encouragementChoice, BorderLayout.CENTER);
        sendRow.add(sendButton, BorderLayout.SOUTH);
        encouragement.add(sendRow, BorderLayout.SOUTH);

        right.add(participants);
        right.add(encouragement);
        main.add(left);
        main.add(right);
        return main;
    }

    private JPanel buildBottom() {
        JPanel bottom = new JPanel(new BorderLayout());
        JLabel note = new JLabel("Your focus history is saved locally in studyroom_sessions.txt.");
        bottom.add(note, BorderLayout.WEST);
        return bottom;
    }

    private void startFocus() {
        if (running) {
            return;
        }
        sessionTopic = shareTopic.isSelected() ? topicField.getText().trim() : "";
        accumulatedNanos = 0L;
        startedAtNanos = System.nanoTime();
        displayedSeconds = 0L;
        running = true;
        paused = false;
        clock.start();
        startButton.setEnabled(false);
        pauseButton.setEnabled(true);
        endButton.setEnabled(true);
        statusLabel.setText("Status: Focusing");
        updateTopicPreview();
        refreshParticipants();
        appendMessage("System", studentName + " started focusing in " + roomChoice.getSelectedItem() + ".");
        updateTimer();
    }

    private void togglePause() {
        if (!running) {
            return;
        }
        if (!paused) {
            accumulatedNanos += System.nanoTime() - startedAtNanos;
            paused = true;
            clock.stop();
            pauseButton.setText("Resume");
            statusLabel.setText("Status: On a break");
        } else {
            startedAtNanos = System.nanoTime();
            paused = false;
            clock.start();
            pauseButton.setText("Pause");
            statusLabel.setText("Status: Focusing");
        }
        refreshParticipants();
    }

    private void endFocus() {
        if (!running) {
            return;
        }
        if (!paused) {
            accumulatedNanos += System.nanoTime() - startedAtNanos;
        }
        clock.stop();
        long seconds = accumulatedNanos / 1_000_000_000L;
        if (seconds < 1) {
            seconds = 1;
        }
        saveSession(seconds);
        running = false;
        paused = false;
        accumulatedNanos = 0L;
        displayedSeconds = 0L;
        timerLabel.setText("00:00:00");
        statusLabel.setText("Status: Session completed");
        startButton.setEnabled(true);
        pauseButton.setEnabled(false);
        endButton.setEnabled(false);
        pauseButton.setText("Pause");
        appendMessage("System", studentName + " completed a focus session. Well done!");
        updateTopicPreview();
        refreshParticipants();
        refreshHistory();
    }

    private void updateTimer() {
        long total = accumulatedNanos;
        if (running && !paused) {
            total += System.nanoTime() - startedAtNanos;
        }
        long seconds = total / 1_000_000_000L;
        if (seconds != displayedSeconds) {
            displayedSeconds = seconds;
            long hours = seconds / 3600;
            long minutes = (seconds % 3600) / 60;
            long remainder = seconds % 60;
            timerLabel.setText(String.format("%02d:%02d:%02d", hours, minutes, remainder));
        }
    }

    private void sendEncouragement() {
        String message = (String) encouragementChoice.getSelectedItem();
        if (message != null) {
            appendMessage(studentName, message);
        }
    }

    private void appendMessage(String sender, String message) {
        messageArea.append(sender + ": " + message + "\n");
        messageArea.setCaretPosition(messageArea.getDocument().getLength());
    }

    private void updateTopicPreview() {
        String topic = topicField.getText().trim();
        if (!shareTopic.isSelected() || topic.isEmpty()) {
            topicPreview.setText("Currently studying: Not shared");
        } else {
            topicPreview.setText("Currently studying: " + topic);
        }
    }

    private void refreshParticipants() {
        StringBuilder text = new StringBuilder();
        text.append("Room: ").append(roomChoice.getSelectedItem()).append("\n\n");
        for (int i = 0; i < DEMO_PARTICIPANTS.length; i++) {
            if (i == DEMO_PARTICIPANTS.length - 1) {
                text.append(studentName).append("  ·  ");
                if (!running) {
                    text.append("Not started");
                } else if (paused) {
                    text.append("On a break");
                } else {
                    text.append("Focusing");
                }
                if (running && shareTopic.isSelected() && !sessionTopic.isEmpty()) {
                    text.append("  ·  ").append(sessionTopic);
                }
            } else {
                text.append(DEMO_PARTICIPANTS[i]);
            }
            text.append("\n");
        }
        participantsArea.setText(text.toString());
    }

    private void saveSession(long seconds) {
        String safeTopic = sessionTopic.replace("|", "/")
                .replace("\n", " ").replace("\r", " ");
        String safeRoom = String.valueOf(roomChoice.getSelectedItem()).replace("|", "/");
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        try (BufferedWriter writer = Files.newBufferedWriter(HISTORY_FILE,
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            writer.write(timestamp + "|" + studentName.replace("|", "/") + "|"
                    + safeRoom + "|" + safeTopic + "|" + seconds);
            writer.newLine();
        } catch (IOException failure) {
            JOptionPane.showMessageDialog(this,
                    "Could not save the study session:\n" + failure.getMessage(),
                    "Save error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshHistory() {
        StringBuilder history = new StringBuilder("Your recent focus sessions\n");
        history.append("--------------------------------\n");
        if (!Files.exists(HISTORY_FILE)) {
            history.append("No completed sessions yet. Start your first focus session!");
            historyArea.setText(history.toString());
            return;
        }

        int shown = 0;
        try (BufferedReader reader = Files.newBufferedReader(HISTORY_FILE, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\\|", -1);
                if (fields.length != 5 || !fields[1].equals(studentName)) {
                    continue;
                }
                long seconds;
                try {
                    seconds = Long.parseLong(fields[4]);
                } catch (NumberFormatException invalidRecord) {
                    continue;
                }
                history.append(fields[0]).append("\n")
                        .append(fields[2]).append(" · ")
                        .append(fields[3].isEmpty() ? "Topic not shared" : fields[3])
                        .append(" · ").append(formatDuration(seconds)).append("\n\n");
                shown++;
            }
        } catch (IOException failure) {
            history.append("Unable to read history: ").append(failure.getMessage());
        }
        if (shown == 0) {
            history.append("No completed sessions yet. Start your first focus session!");
        }
        historyArea.setText(history.toString());
        historyArea.setCaretPosition(0);
    }

    private static String formatDuration(long seconds) {
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remainder = seconds % 60;
        if (hours > 0) {
            return String.format("%d hr %d min", hours, minutes);
        }
        if (minutes > 0) {
            return String.format("%d min %d sec", minutes, remainder);
        }
        return remainder + " sec";
    }
}

