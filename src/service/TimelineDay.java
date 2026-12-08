package service;

/** One day in the learning timeline / performance trend. */
public class TimelineDay {
    private final String date;
    private int answered;
    private int correct;
    private int studyMinutes;
    private int quizzesCompleted;
    private String topics = "";

    public TimelineDay(String date) {
        this.date = date;
    }

    void addAnswer(boolean isCorrect, String topic) {
        answered++;
        if (isCorrect) correct++;
        addTopic(topic);
    }

    void addStudy(int minutes, String topic) {
        studyMinutes += minutes;
        addTopic(topic);
    }

    void addQuiz() { quizzesCompleted++; }

    private void addTopic(String topic) {
        if (topic == null || topic.isEmpty()) return;
        String[] existing = topics.isEmpty() ? new String[0] : topics.split(", ");
        for (String t : existing) if (t.equalsIgnoreCase(topic)) return;
        topics = topics.isEmpty() ? topic : topics + ", " + topic;
    }

    public String getDate() { return date; }
    public int getAnswered() { return answered; }
    public int getCorrect() { return correct; }
    public int getStudyMinutes() { return studyMinutes; }
    public int getQuizzesCompleted() { return quizzesCompleted; }
    public String getTopics() { return topics; }

    /** Accuracy that day, or -1 if no questions were answered. */
    public double getAccuracy() { return answered == 0 ? -1 : correct * 100.0 / answered; }
}
