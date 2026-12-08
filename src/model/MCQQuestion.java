package model;

/**
 * Multiple-choice question. The answer key is an option letter (A, B, C, ...).
 *
 * @author loo chia hui (original), upgraded for SmartQuiz - UM Learning Hub
 */
public class MCQQuestion extends Question {
    private String[] options;
    private String correctOption;

    public MCQQuestion(String questionId, String courseCode, String topic, String prompt, int points,
                       String[] options, String correctOption) {
        super(questionId, courseCode, topic, prompt, points);
        setOptions(options);
        setCorrectOption(correctOption);
    }

    @Override
    public String[] getOptions() {
        String[] copy = new String[options.length];
        for (int i = 0; i < options.length; i++) copy[i] = options[i];
        return copy;
    }

    /** Stores the options without any "A:" / "A)" prefix; letters are added when displayed. */
    public void setOptions(String[] options) {
        if (options == null || options.length < 2 || options.length > 6) {
            throw new IllegalArgumentException("MCQ must have between 2 and 6 options.");
        }
        this.options = new String[options.length];
        for (int i = 0; i < options.length; i++) {
            if (options[i] == null || options[i].trim().isEmpty()) {
                throw new IllegalArgumentException("Option cannot be blank.");
            }
            this.options[i] = stripLetter(options[i].trim());
        }
    }

    public String getCorrectOption() { return correctOption; }

    /** Accepts a single letter that matches one of the options. */
    public void setCorrectOption(String correctOption) {
        if (correctOption == null || correctOption.trim().length() != 1) {
            throw new IllegalArgumentException("Correct option must be a single letter such as A.");
        }
        char letter = Character.toUpperCase(correctOption.trim().charAt(0));
        if (letter < 'A' || letter >= 'A' + options.length) {
            throw new IllegalArgumentException("Correct option must be between A and "
                    + (char) ('A' + options.length - 1) + ".");
        }
        this.correctOption = String.valueOf(letter);
    }

    /** Option text with its letter, e.g. "B) a.length - 1". */
    public String getLabelledOption(int index) {
        return (char) ('A' + index) + ") " + options[index];
    }

    @Override
    public boolean evaluateAnswer(String userAnswer) {
        if (userAnswer == null || userAnswer.trim().isEmpty()) return false;
        String answer = userAnswer.trim();
        if (answer.length() == 1) return answer.equalsIgnoreCase(correctOption);
        // Students may also type the full option text instead of the letter.
        int index = correctOption.charAt(0) - 'A';
        return answer.equalsIgnoreCase(options[index]);
    }

    @Override
    public String getQuestionType() { return "MCQ"; }

    @Override
    public String getAnswerKey() { return correctOption; }

    @Override
    public String getCorrectAnswerDisplay() {
        return getLabelledOption(correctOption.charAt(0) - 'A');
    }

    /**
     * Removes a leading "A: ", "A) ", "A. " or "(A)" label from option text. Only capital A-F followed
     * by a space counts as a label, so code such as "a.length - 1" is kept as it is.
     */
    private static String stripLetter(String option) {
        if (option.length() > 3 && option.charAt(0) >= 'A' && option.charAt(0) <= 'F'
                && (option.charAt(1) == ':' || option.charAt(1) == ')' || option.charAt(1) == '.')
                && option.charAt(2) == ' ') {
            return option.substring(3).trim();
        }
        if (option.length() > 3 && option.charAt(0) == '(' && option.charAt(2) == ')') {
            return option.substring(3).trim();
        }
        return option;
    }
}
