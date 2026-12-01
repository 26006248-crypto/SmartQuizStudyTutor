package model;

/** One student's answer attempt. Validation is enforced by QuizManager. */
public class QuizAttempt {
    private String attemptId;
    private String studentId;
    private String questionId;
    private String submittedAnswer;
    private boolean isCorrect;
    private double earnedScore;
    private double maxScore;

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

    public String getAttemptId() { return attemptId; }
    public String getStudentId() { return studentId; }
    public String getQuestionId() { return questionId; }
    public String getSubmittedAnswer() { return submittedAnswer; }
    public boolean isCorrect() { return isCorrect; }
    public double getEarnedScore() { return earnedScore; }
    public double getMaxScore() { return maxScore; }
}
