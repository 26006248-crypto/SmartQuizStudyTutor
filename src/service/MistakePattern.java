package service;

/**
 * A recurring or confident mistake on one question (Misconception Detector).
 * Wrong answers are counted in a small plain array so the most repeated one can be reported.
 */
public class MistakePattern {
    private static final int MAX_DISTINCT = 10;

    private final String questionId;
    private final String courseCode;
    private final String topic;
    private int wrongCount;
    private int confidentWrong;
    private boolean fixed;
    private final String[] answers = new String[MAX_DISTINCT];
    private final int[] answerCounts = new int[MAX_DISTINCT];
    private int distinct;

    public MistakePattern(String questionId, String courseCode, String topic) {
        this.questionId = questionId;
        this.courseCode = courseCode;
        this.topic = topic;
    }

    void addWrong(String answer, boolean veryConfident) {
        wrongCount++;
        if (veryConfident) confidentWrong++;
        String key = answer == null ? "" : answer.trim().toLowerCase();
        for (int i = 0; i < distinct; i++) {
            if (answers[i].equals(key)) {
                answerCounts[i]++;
                return;
            }
        }
        if (distinct < MAX_DISTINCT) {
            answers[distinct] = key;
            answerCounts[distinct++] = 1;
        }
    }

    void setFixed(boolean fixed) { this.fixed = fixed; }

    public String getQuestionId() { return questionId; }
    public String getCourseCode() { return courseCode; }
    public String getTopic() { return topic; }
    public int getWrongCount() { return wrongCount; }
    public int getConfidentWrong() { return confidentWrong; }
    /** True when the student's latest answer to this question was correct. */
    public boolean isFixed() { return fixed; }
    public boolean isRecurring() { return wrongCount >= 2; }

    /** The wrong answer given most often. */
    public String getCommonWrongAnswer() {
        int best = 0;
        for (int i = 1; i < distinct; i++) if (answerCounts[i] > answerCounts[best]) best = i;
        return distinct == 0 ? "" : answers[best];
    }

    public int getCommonWrongCount() {
        int best = 0;
        for (int i = 0; i < distinct; i++) best = Math.max(best, answerCounts[i]);
        return best;
    }

    /** Ranking score: repeated and confident mistakes that are not fixed yet come first. */
    public int getSeverity() { return wrongCount * 2 + confidentWrong * 3 + getCommonWrongCount() - (fixed ? 5 : 0); }

    /** Short diagnosis label. */
    public String getDiagnosis() {
        if (getCommonWrongCount() >= 2) return "Repeats the same wrong answer - likely misconception";
        if (confidentWrong > 0) return "Wrong while very confident - possible misconception";
        return "Recurring mistake";
    }
}
