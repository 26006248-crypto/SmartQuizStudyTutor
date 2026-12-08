package model;

/**
 * One student's answer to one question, including how confident they felt.
 * Course, topic and difficulty are copied from the question so analytics still
 * work if the question is later edited or deleted.
 */
public class QuizAttempt {
    /** Confidence levels picked by the student before seeing the result. */
    public static final int CONFIDENCE_NOT_SURE = 1;
    public static final int CONFIDENCE_SOMEWHAT = 2;
    public static final int CONFIDENCE_VERY = 3;

    private String attemptId;
    private String studentId;
    private String questionId;
    private String submittedAnswer;
    private boolean isCorrect;
    private double earnedScore;
    private double maxScore;
    private String courseCode = "";
    private String topic = "";
    private String difficulty = "MEDIUM";
    private int confidence = CONFIDENCE_SOMEWHAT;
    private String date = "";
    private String sessionId = "";

    public QuizAttempt(String attemptId, String studentId, String questionId,
                       String submittedAnswer, boolean isCorrect,
                       double earnedScore, double maxScore) {
        this.attemptId = attemptId;
        this.studentId = studentId;
        this.questionId = questionId;
        this.submittedAnswer = submittedAnswer;
        this.isCorrect = isCorrect;
        this.earnedScore = earnedScore;
        this.maxScore = maxScore;
    }

    /** Full constructor used by the quiz engine and when loading attempts.txt. */
    public QuizAttempt(String attemptId, String studentId, String questionId, String submittedAnswer,
                       boolean isCorrect, double earnedScore, double maxScore, String courseCode,
                       String topic, String difficulty, int confidence, String date) {
        this(attemptId, studentId, questionId, submittedAnswer, isCorrect, earnedScore, maxScore);
        this.courseCode = courseCode;
        this.topic = topic;
        this.difficulty = difficulty;
        setConfidence(confidence);
        this.date = date;
    }

    public String getAttemptId() { return attemptId; }
    public String getStudentId() { return studentId; }
    public String getQuestionId() { return questionId; }
    public String getSubmittedAnswer() { return submittedAnswer; }
    public boolean isCorrect() { return isCorrect; }
    public double getEarnedScore() { return earnedScore; }
    public double getMaxScore() { return maxScore; }
    public String getCourseCode() { return courseCode; }
    public String getTopic() { return topic; }
    public String getDifficulty() { return difficulty; }
    public int getConfidence() { return confidence; }
    public String getDate() { return date; }

    /** Quiz session this answer belongs to (blank for answers given outside a session). */
    public String getSessionId() { return sessionId; }

    public void setSessionId(String sessionId) { this.sessionId = sessionId == null ? "" : sessionId.trim().toUpperCase(); }

    public void setConfidence(int confidence) {
        if (confidence < CONFIDENCE_NOT_SURE || confidence > CONFIDENCE_VERY) {
            throw new IllegalArgumentException("Confidence must be 1 (not sure), 2 (somewhat) or 3 (very).");
        }
        this.confidence = confidence;
    }

    /** Text label for a confidence value. */
    public static String confidenceLabel(int confidence) {
        switch (confidence) {
            case CONFIDENCE_NOT_SURE: return "Not sure";
            case CONFIDENCE_VERY: return "Very confident";
            default: return "Somewhat confident";
        }
    }

    /**
     * Combines correctness and confidence into a learning insight:
     * correct + confident = Strong understanding, correct + not sure = Possible guessing,
     * wrong + very confident = Possible misconception, otherwise Knowledge gap.
     */
    public String getInsight() {
        if (isCorrect) {
            return confidence == CONFIDENCE_NOT_SURE ? "Possible guessing" : "Strong understanding";
        }
        return confidence == CONFIDENCE_VERY ? "Possible misconception" : "Knowledge gap";
    }
}
