package service;

/** Snapshot of a student's progress shown on the dashboard and in the report. */
public class StudentDashboard {
    public int attempts;
    public int correct;
    public double averageScore;
    public int experience;
    public int level;
    public String levelTitle;
    public int xpToNextLevel;
    public int streakDays;
    public boolean activeToday;
    public int studyMinutes;
    public double averageFocus;
    public int strongUnderstanding;
    public int possibleGuessing;
    public int possibleMisconception;
    public int knowledgeGap;
    public TopicStat[] knowledgeMap;
    public TopicStat[] weakTopics;
    /** Lines such as "WIX1002 exam in 12 days (2027-01-20)". */
    public String[] examCountdowns;
    public int quizzesCompleted;
    public int longestStreak;
    /** Question Bounty points earned from forum answers marked helpful. */
    public int helpfulPoints;
    public int recurringMistakes;
    public int friendCount;
    public int bestSharedStreak;
    public int achievementsUnlocked;
    public int achievementsTotal;
    /** Recommended next step: one clear action, plus the course/topic it is about (may be blank). */
    public String nextStep = "";
    public String nextStepCourse = "";
    public String nextStepTopic = "";

    public double accuracy() { return attempts == 0 ? 0 : correct * 100.0 / attempts; }
}
