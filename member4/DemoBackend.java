package member4;

import java.nio.file.Files;
import java.nio.file.Path;

final class DemoBackend implements StudyBackend {
    private final Question[] questions = new Question[100];
    private int count = 3;
    private int attempts;
    private long totalPoints;
    private long maximumPoints;
    private int sessions;
    private long minutes;
    private long totalFocus;

    DemoBackend() {
        questions[0] = new Question("Q001", "WIX1002", "Arrays", 10,
                "What is the last valid index in an array a of length greater than zero?",
                new String[]{"A: 0", "B: a.length - 1", "C: a.length"}, "B");
        questions[1] = new Question("Q002", "WIX1002", "Loops", 10,
                "Which Java loop checks its condition after executing the loop body?",
                new String[0], "do-while");
        questions[2] = new Question("Q003", "WIX1002", "Arrays", 5,
                "What is the starting index of a Java array?",
                new String[]{"A: 0", "B: 1", "C: -1"}, "A");
    }

    @Override
    public Session signIn(String userId, Role role) {
        if (role == Role.STUDENT && userId.equalsIgnoreCase("S001")) {
            return new Session("S001", "Demo Student", role);
        }
        if (role == Role.INSTRUCTOR && userId.equalsIgnoreCase("I001")) {
            return new Session("I001", "Demo Instructor", role);
        }
        throw new IllegalArgumentException("Use S001 for Student or I001 for Instructor.");
    }

    @Override
    public Question[] questions() {
        Question[] active = new Question[count];
        System.arraycopy(questions, 0, active, 0, count);
        return active;
    }

    @Override
    public Result submit(Session student, String questionId, String answer) {
        requireRole(student, Role.STUDENT);
        Question question = questions[indexOf(questionId)];
        if (answer.isBlank()) throw new IllegalArgumentException("Enter an answer.");
        boolean correct = question.correctAnswer().equalsIgnoreCase(answer.trim());
        int earned = correct ? question.points() : 0;
        attempts++;
        totalPoints += earned;
        maximumPoints += question.points();
        return new Result(correct, earned, question.points(), question.correctAnswer());
    }

    @Override
    public void logStudy(Session student, String course, String topic, int duration, int focus) {
        requireRole(student, Role.STUDENT);
        if (course.isBlank() || topic.isBlank() || duration <= 0 || focus < 0 || focus > 100) {
            throw new IllegalArgumentException("Enter a course, topic, positive duration and focus from 0 to 100.");
        }
        sessions++;
        minutes += duration;
        totalFocus += focus;
    }

    @Override
    public void saveQuestion(Session instructor, String existingId, Question question) {
        requireRole(instructor, Role.INSTRUCTOR);
        if (question.id().isBlank() || question.course().isBlank() || question.topic().isBlank()
                || question.prompt().isBlank() || question.points() <= 0 || question.correctAnswer().isBlank()) {
            throw new IllegalArgumentException("Complete all question fields and enter positive points.");
        }
        if (question.multipleChoice()) {
            if (question.options().length < 2 || question.options().length > 26) {
                throw new IllegalArgumentException("Provide between 2 and 26 options.");
            }
            String correct = question.correctAnswer();
            if (correct.length() != 1 || correct.charAt(0) < 'A'
                    || correct.charAt(0) >= 'A' + question.options().length) {
                throw new IllegalArgumentException("Enter the letter of a listed option.");
            }
        }
        int target = existingId == null ? count : indexOf(existingId);
        for (int i = 0; i < count; i++) {
            if (i != target && questions[i].id().equalsIgnoreCase(question.id())) {
                throw new IllegalArgumentException("The question ID already exists.");
            }
        }
        if (target == count && count == questions.length) {
            throw new IllegalArgumentException("The demo question bank is full.");
        }
        questions[target] = question;
        if (target == count) count++;
    }

    @Override
    public void removeQuestion(Session instructor, String questionId) {
        requireRole(instructor, Role.INSTRUCTOR);
        int index = indexOf(questionId);
        for (int i = index; i < count - 1; i++) questions[i] = questions[i + 1];
        questions[--count] = null;
    }

    @Override
    public Path exportReport(Session instructor) throws Exception {
        requireRole(instructor, Role.INSTRUCTOR);
        Path path = Files.createTempFile(Path.of("."), "demo-report-", ".txt");
        double score = maximumPoints == 0 ? 0 : 100.0 * totalPoints / maximumPoints;
        double focus = sessions == 0 ? 0 : (double) totalFocus / sessions;
        Files.writeString(path, String.format(
                "Smart Quiz and Study Tutor - Demo Report%nAttempts: %d%nScore: %.1f%%%n"
                + "Study sessions: %d%nStudy time: %d minutes%nAverage focus: %.1f%n",
                attempts, score, sessions, minutes, focus));
        return path.toAbsolutePath().normalize();
    }

    private int indexOf(String id) {
        for (int i = 0; i < count; i++) {
            if (questions[i].id().equalsIgnoreCase(id)) return i;
        }
        throw new IllegalArgumentException("Question ID not found.");
    }

    private static void requireRole(Session session, Role role) {
        if (session == null || session.role() != role) {
            throw new IllegalArgumentException("Switch to the appropriate role first.");
        }
    }
}
