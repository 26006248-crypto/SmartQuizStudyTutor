package model;

/**
 * One quiz sitting: either adaptive PRACTICE or a timed EXAM (AI Exam Simulator).
 * It keeps the planned question list (exam) or the questions asked so far (practice)
 * in a plain array with a counter, plus running totals for quiz history.
 */
public class QuizSession {
    public static final String PRACTICE = "PRACTICE";
    public static final String EXAM = "EXAM";
    public static final int MAX_QUESTIONS = 50;

    private final String sessionId;
    private final String studentId;
    private final String mode;
    private final String courseCode;
    private final String topic;
    private final String startedAt;
    private final String deadline;
    private final int plannedCount;
    private final String[] questionIds = new String[MAX_QUESTIONS];
    private int questionCount;
    private int answered;
    private int correct;
    private double earned;
    private double maximum;
    private boolean finished;
    private String finishedAt = "";

    public QuizSession(String sessionId, String studentId, String mode, String courseCode, String topic,
                       String startedAt, String deadline, int plannedCount) {
        if (!PRACTICE.equals(mode) && !EXAM.equals(mode)) throw new IllegalArgumentException("Mode must be PRACTICE or EXAM.");
        if (plannedCount < 1 || plannedCount > MAX_QUESTIONS) {
            throw new IllegalArgumentException("A quiz must have between 1 and " + MAX_QUESTIONS + " questions.");
        }
        this.sessionId = sessionId;
        this.studentId = studentId.trim().toUpperCase();
        this.mode = mode;
        this.courseCode = courseCode == null ? "" : courseCode.trim().toUpperCase();
        this.topic = topic == null ? "" : topic.trim();
        this.startedAt = startedAt;
        this.deadline = deadline == null ? "" : deadline;
        this.plannedCount = plannedCount;
    }

    public String getSessionId() { return sessionId; }
    public String getStudentId() { return studentId; }
    public String getMode() { return mode; }
    public boolean isExam() { return EXAM.equals(mode); }
    public String getCourseCode() { return courseCode; }
    public String getTopic() { return topic; }
    public String getStartedAt() { return startedAt; }
    /** ISO date-time after which exam answers are not accepted (blank for practice). */
    public String getDeadline() { return deadline; }
    public int getPlannedCount() { return plannedCount; }
    public int getAnswered() { return answered; }
    public int getCorrect() { return correct; }
    public double getEarned() { return earned; }
    public double getMaximum() { return maximum; }
    public boolean isFinished() { return finished; }
    public String getFinishedAt() { return finishedAt; }

    public double getScorePercent() { return maximum == 0 ? 0 : earned * 100.0 / maximum; }

    /** Started date (yyyy-MM-dd) taken from startedAt. */
    public String getDate() { return startedAt.length() >= 10 ? startedAt.substring(0, 10) : startedAt; }

    public void addQuestionId(String questionId) {
        if (questionCount == questionIds.length) throw new IllegalStateException("This quiz is full.");
        questionIds[questionCount++] = questionId;
    }

    public boolean containsQuestion(String questionId) {
        for (int i = 0; i < questionCount; i++) if (questionIds[i].equalsIgnoreCase(questionId)) return true;
        return false;
    }

    public String[] getQuestionIds() {
        String[] copy = new String[questionCount];
        for (int i = 0; i < questionCount; i++) copy[i] = questionIds[i];
        return copy;
    }

    /** Adds one marked answer to the running totals. */
    public void recordAnswer(boolean isCorrect, double points, double maxPoints) {
        answered++;
        if (isCorrect) correct++;
        earned += points;
        maximum += maxPoints;
    }

    /** Restores totals when loading quiz_sessions.txt. */
    public void restoreTotals(int answered, int correct, double earned, double maximum, boolean finished, String finishedAt) {
        this.answered = answered;
        this.correct = correct;
        this.earned = earned;
        this.maximum = maximum;
        this.finished = finished;
        this.finishedAt = finishedAt == null ? "" : finishedAt;
    }

    public void finish(String when) {
        finished = true;
        finishedAt = when;
    }
}
