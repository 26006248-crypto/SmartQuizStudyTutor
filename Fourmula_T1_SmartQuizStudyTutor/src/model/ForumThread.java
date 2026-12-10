package model;

/** A discussion thread started in a course forum. */
public class ForumThread extends ForumPost {
    public static final int MAX_TITLE_LENGTH = 120;

    public static final int MAX_BOUNTY = 50;
    /** Points earned for a helpful answer when the thread has no bounty. */
    public static final int DEFAULT_HELPFUL_POINTS = 10;

    private final String courseCode;
    private String title;
    private int bountyPoints;
    private String helpfulReplyId = "";

    public ForumThread(String postId, String courseCode, String authorId, String date, String title, String body) {
        super(postId, authorId, date, body);
        if (courseCode == null || courseCode.trim().isEmpty()) throw new IllegalArgumentException("Course code is required.");
        this.courseCode = courseCode.trim().toUpperCase();
        setTitle(title);
    }

    public String getCourseCode() { return courseCode; }
    public String getTitle() { return title; }

    /** Question Bounty: extra points promised for a helpful explanation (0 = ordinary thread). */
    public int getBountyPoints() { return bountyPoints; }

    public void setBountyPoints(int bountyPoints) {
        if (bountyPoints < 0 || bountyPoints > MAX_BOUNTY) {
            throw new IllegalArgumentException("Bounty must be between 0 and " + MAX_BOUNTY + " points.");
        }
        this.bountyPoints = bountyPoints;
    }

    /** The reply the thread author marked as helpful (blank if none yet). */
    public String getHelpfulReplyId() { return helpfulReplyId; }

    public void setHelpfulReplyId(String replyId) { this.helpfulReplyId = replyId == null ? "" : replyId.trim().toUpperCase(); }

    /** Points the author of the helpful reply receives. */
    public int getRewardPoints() { return bountyPoints > 0 ? bountyPoints : DEFAULT_HELPFUL_POINTS; }

    public void setTitle(String title) {
        if (title == null || title.trim().isEmpty()) throw new IllegalArgumentException("Title cannot be blank.");
        if (title.trim().length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("Title must be at most " + MAX_TITLE_LENGTH + " characters.");
        }
        this.title = title.trim();
    }

    @Override
    public String getPostType() { return "THREAD"; }

    @Override
    public String getHeadline() {
        return courseCode + ": " + title + (bountyPoints > 0 ? " [Bounty " + bountyPoints + " pts]" : "")
                + (helpfulReplyId.isEmpty() ? "" : " [Answered]");
    }
}
