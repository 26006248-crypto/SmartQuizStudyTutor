package model;

/** One student's study session. Validation is enforced by QuizManager. */
public class StudyLog {
    private String logId;
    private String studentId;
    private String courseCode;
    private String topic;
    private int minutesSpent;
    private int focusScore;

    public StudyLog(String logId, String studentId, String courseCode,
                    String topic, int minutesSpent, int focusScore) {
        this.logId = logId;
        this.studentId = studentId;
        this.courseCode = courseCode;
        this.topic = topic;
        this.minutesSpent = minutesSpent;
        this.focusScore = focusScore;
    }

    public String getLogId() { return logId; }
    public String getStudentId() { return studentId; }
    public String getCourseCode() { return courseCode; }
    public String getTopic() { return topic; }
    public int getMinutesSpent() { return minutesSpent; }
    public int getFocusScore() { return focusScore; }

    public String getFormattedDuration() {
        int hours = minutesSpent / 60;
        int minutes = minutesSpent % 60;
        return hours + " hours " + minutes + " minutes";
    }

    /** Average focus score for a non-empty integer score total/count. */
    public static double calculateAverageFocusScore(int sum, int count) {
        if (count <= 0) return 0.0;
        return (double) sum / count;
    }
}
