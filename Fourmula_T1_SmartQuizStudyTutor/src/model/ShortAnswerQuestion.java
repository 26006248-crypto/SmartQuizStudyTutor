package model;

/**
 * Short-answer question. Several accepted answers can be stored separated by ';'
 * (e.g. "do-while;do while"). Marking ignores letter case, extra spaces and end punctuation.
 *
 * @author loo chia hui (original), upgraded for SmartQuiz - UM Learning Hub
 */
public class ShortAnswerQuestion extends Question {
    private String expectedAnswer;

    public ShortAnswerQuestion(String questionId, String courseCode, String topic, String prompt, int points,
                               String expectedAnswer) {
        super(questionId, courseCode, topic, prompt, points);
        setExpectedAnswer(expectedAnswer);
    }

    public String getExpectedAnswer() { return expectedAnswer; }

    public void setExpectedAnswer(String expectedAnswer) {
        if (expectedAnswer == null || expectedAnswer.trim().isEmpty()) {
            throw new IllegalArgumentException("Expected answer cannot be blank.");
        }
        this.expectedAnswer = expectedAnswer.trim();
    }

    @Override
    public boolean evaluateAnswer(String userAnswer) {
        if (userAnswer == null) return false;
        String given = normalise(userAnswer);
        if (given.isEmpty()) return false;
        String[] accepted = expectedAnswer.split(";");
        for (String option : accepted) {
            if (normalise(option).equals(given)) return true;
        }
        return false;
    }

    @Override
    public String getQuestionType() { return "SHORT"; }

    @Override
    public String getAnswerKey() { return expectedAnswer; }

    @Override
    public String getCorrectAnswerDisplay() {
        return expectedAnswer.replace(";", " / ");
    }

    /** Lower-cases, collapses spaces and drops a trailing full stop. */
    private static String normalise(String text) {
        String value = text.trim().toLowerCase().replaceAll("\\s+", " ");
        while (value.endsWith(".") || value.endsWith("!")) {
            value = value.substring(0, value.length() - 1).trim();
        }
        return value;
    }
}
