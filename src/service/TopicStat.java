package service;

/**
 * Performance of one student on one course topic: used by the Knowledge Map,
 * weakness detection, recommendations and reports.
 */
public class TopicStat {
    /** Mastery levels shown on the knowledge map, from strongest to weakest. */
    public static final String MASTERED = "Mastered";
    public static final String ALMOST_MASTERED = "Almost Mastered";
    public static final String LEARNING = "Learning";
    public static final String NEEDS_PRACTICE = "Needs Practice";
    public static final String WEAK = "Weak Topic";

    private final String courseCode;
    private final String topic;
    private int attempts;
    private int correct;
    private int earlyAttempts;
    private int earlyCorrect;
    private int recentAttempts;
    private int recentCorrect;
    private int guesses;
    private int misconceptions;

    public TopicStat(String courseCode, String topic) {
        this.courseCode = courseCode;
        this.topic = topic;
    }

    void addAttempt(boolean isCorrect, String insight) {
        attempts++;
        if (isCorrect) correct++;
        if (insight.equals("Possible guessing")) guesses++;
        if (insight.equals("Possible misconception")) misconceptions++;
    }

    void addEarly(boolean isCorrect) {
        earlyAttempts++;
        if (isCorrect) earlyCorrect++;
    }

    void addRecent(boolean isCorrect) {
        recentAttempts++;
        if (isCorrect) recentCorrect++;
    }

    public String getCourseCode() { return courseCode; }
    public String getTopic() { return topic; }
    public int getAttempts() { return attempts; }
    public int getCorrect() { return correct; }
    public int getGuesses() { return guesses; }
    public int getMisconceptions() { return misconceptions; }

    public double getAccuracy() { return attempts == 0 ? 0 : correct * 100.0 / attempts; }

    /** Before-vs-now comparison is only meaningful once there are at least 4 attempts. */
    public boolean hasProgress() { return attempts >= 4; }

    public double getEarlyAccuracy() { return earlyAttempts == 0 ? 0 : earlyCorrect * 100.0 / earlyAttempts; }

    public double getRecentAccuracy() { return recentAttempts == 0 ? 0 : recentCorrect * 100.0 / recentAttempts; }

    /**
     * Mastery level. Correct answers that were guesses count as half, so lucky guesses do not hide
     * a weak topic. With 3+ attempts: Mastered (85%+ and no confident mistakes), Almost Mastered (70%+),
     * Needs Practice (40%+), otherwise Weak Topic. With fewer than 3 attempts there is not enough
     * evidence, so the topic is "Learning" unless the student is clearly struggling (under 40%).
     */
    public String getStatus() {
        double adjusted = attempts == 0 ? 0 : (correct - guesses * 0.5) * 100.0 / attempts;
        if (attempts < 3) return adjusted < 40 ? NEEDS_PRACTICE : LEARNING;
        if (adjusted >= 85 && misconceptions == 0) return MASTERED;
        if (adjusted >= 70) return ALMOST_MASTERED;
        if (adjusted >= 40) return NEEDS_PRACTICE;
        return WEAK;
    }

    /** Needs Practice or Weak Topic. */
    public boolean isWeak() {
        String status = getStatus();
        return status.equals(NEEDS_PRACTICE) || status.equals(WEAK);
    }

    /** Points gained from the first to the latest attempts (0 when there is not enough history). */
    public double getImprovement() { return hasProgress() ? getRecentAccuracy() - getEarlyAccuracy() : 0; }

    /** One readable line, used in reports and AI prompts. */
    public String summary() {
        String line = String.format("%s - %s: %d/%d correct (%.0f%%), %s", courseCode, topic, correct, attempts,
                getAccuracy(), getStatus());
        if (hasProgress()) line += String.format(", before %.0f%% -> now %.0f%%", getEarlyAccuracy(), getRecentAccuracy());
        if (guesses > 0) line += ", " + guesses + " lucky guess(es)";
        if (misconceptions > 0) line += ", " + misconceptions + " confident mistake(s)";
        return line;
    }
}
