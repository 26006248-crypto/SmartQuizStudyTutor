package model;

/** Represents a student's study session (course, topic, minutes, focus 0-100 and date). */
public class StudyLog {
    private String logId;
    private String studentId;
    private String courseCode;
    private String topic;
    private int minutesSpent;
    private int focusScore;
    private String date = "";

    public StudyLog(String logId, String studentId, String courseCode,
                    String topic, int minutesSpent, int focusScore) {
        if (minutesSpent <= 0 || minutesSpent > 1440) {
            throw new IllegalArgumentException("Minutes must be between 1 and 1440.");
        }
        if (focusScore < 0 || focusScore > 100) {
            throw new IllegalArgumentException("Focus score must be between 0 and 100.");
        }
        this.logId = logId;
        this.studentId = studentId;
        this.courseCode = courseCode;
        this.topic = topic;
        this.minutesSpent = minutesSpent;
        this.focusScore = focusScore;
    }

    public StudyLog(String logId, String studentId, String courseCode, String topic,
                    int minutesSpent, int focusScore, String date) {
        this(logId, studentId, courseCode, topic, minutesSpent, focusScore);
        this.date = date;
    }

    public String getLogId() { return logId; }
    public String getStudentId() { return studentId; }
    public String getCourseCode() { return courseCode; }
    public String getTopic() { return topic; }
    public int getMinutesSpent() { return minutesSpent; }
    public int getFocusScore() { return focusScore; }
    public String getDate() { return date; }

    public static double calculateAverageFocusScore(int sum, int count) {
        return count <= 0 ? 0.0 : (double) sum / count;
    }

    public String getFormattedDuration() {
        int hours = minutesSpent / 60;
        int minutes = minutesSpent % 60;
        return hours + " hours " + minutes + " minutes";
    }
}
