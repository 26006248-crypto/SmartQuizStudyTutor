package service;

/** What the student sees after submitting an answer. */
public class AnswerResult {
    private final String attemptId;
    private final boolean correct;
    private final double earned;
    private final double maximum;
    private final String correctAnswer;
    private final String insight;
    private final String explanation;

    public AnswerResult(String attemptId, boolean correct, double earned, double maximum,
                        String correctAnswer, String insight, String explanation) {
        this.attemptId = attemptId;
        this.correct = correct;
        this.earned = earned;
        this.maximum = maximum;
        this.correctAnswer = correctAnswer;
        this.insight = insight;
        this.explanation = explanation;
    }

    public String getAttemptId() { return attemptId; }
    public boolean isCorrect() { return correct; }
    public double getEarned() { return earned; }
    public double getMaximum() { return maximum; }
    public String getCorrectAnswer() { return correctAnswer; }
    public String getInsight() { return insight; }
    public String getExplanation() { return explanation; }
}
