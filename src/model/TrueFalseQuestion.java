package model;

/**
 * True/false question. It is a multiple-choice question with the fixed options
 * A) True and B) False, but it overrides the type and marking so students may also
 * answer "true", "false", "t" or "f".
 */
public class TrueFalseQuestion extends MCQQuestion {

    public TrueFalseQuestion(String questionId, String courseCode, String topic, String prompt, int points,
                             boolean correctValue) {
        super(questionId, courseCode, topic, prompt, points, new String[]{"True", "False"}, correctValue ? "A" : "B");
    }

    /** Accepts "A"/"B", "true"/"false" or "t"/"f" as the stored answer key. */
    public static boolean parseValue(String answer) {
        String value = answer == null ? "" : answer.trim().toLowerCase();
        if (value.equals("a") || value.equals("true") || value.equals("t")) return true;
        if (value.equals("b") || value.equals("false") || value.equals("f")) return false;
        throw new IllegalArgumentException("A true/false answer must be True or False.");
    }

    public boolean getCorrectValue() { return getCorrectOption().equals("A"); }

    @Override
    public boolean evaluateAnswer(String userAnswer) {
        try {
            return parseValue(userAnswer) == getCorrectValue();
        } catch (IllegalArgumentException notTrueOrFalse) {
            return false;
        }
    }

    @Override
    public String getQuestionType() { return "TF"; }
}
