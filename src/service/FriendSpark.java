package service;

/** Study Sparks view of one friend: the shared streak and today's progress for both students. */
public class FriendSpark {
    /** Shared-streak milestones (days) and their badge names. */
    public static final int[] MILESTONE_DAYS = {3, 7, 14, 30, 50, 100};
    public static final String[] MILESTONE_NAMES = {"Spark", "Flame", "Blaze", "Bonfire", "Wildfire", "Eternal Flame"};

    private final String friendId;
    private final String friendName;
    private final String since;
    private final int sharedStreak;
    private final int longestSharedStreak;
    private final boolean youActiveToday;
    private final boolean friendActiveToday;

    public FriendSpark(String friendId, String friendName, String since, int sharedStreak, int longestSharedStreak,
                       boolean youActiveToday, boolean friendActiveToday) {
        this.friendId = friendId;
        this.friendName = friendName;
        this.since = since;
        this.sharedStreak = sharedStreak;
        this.longestSharedStreak = longestSharedStreak;
        this.youActiveToday = youActiveToday;
        this.friendActiveToday = friendActiveToday;
    }

    public String getFriendId() { return friendId; }
    public String getFriendName() { return friendName; }
    /** Date the friendship was accepted. */
    public String getSince() { return since; }
    public int getSharedStreak() { return sharedStreak; }
    public int getLongestSharedStreak() { return longestSharedStreak; }
    public boolean isYouActiveToday() { return youActiveToday; }
    public boolean isFriendActiveToday() { return friendActiveToday; }

    /** Both students completed a learning activity today, so today's spark is kept. */
    public boolean isSparkKeptToday() { return youActiveToday && friendActiveToday; }

    /** Milestones reached together (based on the longest shared streak, so they are never lost). */
    public String[] getMilestones() {
        int count = 0;
        for (int days : MILESTONE_DAYS) if (longestSharedStreak >= days) count++;
        String[] result = new String[count];
        for (int i = 0; i < count; i++) result[i] = MILESTONE_NAMES[i] + " (" + MILESTONE_DAYS[i] + " days)";
        return result;
    }

    /** Days still needed for the next milestone (0 when all are reached). */
    public int getDaysToNextMilestone() {
        for (int days : MILESTONE_DAYS) if (sharedStreak < days) return days - sharedStreak;
        return 0;
    }

    /** Encouraging status line, e.g. "Keep the spark alive! Your friend still needs to study today." */
    public String getStatusMessage() {
        if (isSparkKeptToday()) return "Spark kept for today - see you tomorrow!";
        if (youActiveToday) return "You're done - waiting for " + friendName + " to study today.";
        if (friendActiveToday) return friendName + " studied today - your turn to keep the spark alive!";
        return "Keep the spark alive! Both of you need to complete a learning activity today.";
    }
}
