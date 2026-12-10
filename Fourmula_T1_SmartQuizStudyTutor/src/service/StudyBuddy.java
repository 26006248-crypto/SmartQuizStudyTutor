package service;

/** A suggested study partner: shares courses and has complementary strengths. */
public class StudyBuddy {
    private final String studentId;
    private final String name;
    private final String sharedCourses;
    private final String theyCanHelpWith;
    private final String youCanHelpWith;
    private final int score;
    private final boolean alreadyFriend;

    public StudyBuddy(String studentId, String name, String sharedCourses, String theyCanHelpWith,
                      String youCanHelpWith, int score, boolean alreadyFriend) {
        this.studentId = studentId;
        this.name = name;
        this.sharedCourses = sharedCourses;
        this.theyCanHelpWith = theyCanHelpWith;
        this.youCanHelpWith = youCanHelpWith;
        this.score = score;
        this.alreadyFriend = alreadyFriend;
    }

    public String getStudentId() { return studentId; }
    public String getName() { return name; }
    public String getSharedCourses() { return sharedCourses; }
    /** Topics this buddy is strong in where you are weak. */
    public String getTheyCanHelpWith() { return theyCanHelpWith; }
    /** Topics you are strong in where this buddy is weak. */
    public String getYouCanHelpWith() { return youCanHelpWith; }
    public int getScore() { return score; }
    public boolean isAlreadyFriend() { return alreadyFriend; }
}
