package model;

/**
 * Abstract parent for course forum posts. ForumThread (a new question/topic) and ForumReply
 * (an answer inside a thread) override the abstract methods to describe themselves.
 */
public abstract class ForumPost {
    public static final int MAX_BODY_LENGTH = 2000;

    private final String postId;
    private final String authorId;
    private final String date;
    private String body;

    public ForumPost(String postId, String authorId, String date, String body) {
        if (authorId == null || authorId.trim().isEmpty()) throw new IllegalArgumentException("Author is required.");
        this.postId = postId;
        this.authorId = authorId.trim().toUpperCase();
        this.date = date == null ? "" : date;
        setBody(body);
    }

    public String getPostId() { return postId; }
    public String getAuthorId() { return authorId; }
    public String getDate() { return date; }
    public String getBody() { return body; }

    public void setBody(String body) {
        if (body == null || body.trim().isEmpty()) throw new IllegalArgumentException("Message cannot be blank.");
        if (body.trim().length() > MAX_BODY_LENGTH) {
            throw new IllegalArgumentException("Message must be at most " + MAX_BODY_LENGTH + " characters.");
        }
        this.body = body.trim();
    }

    /** "THREAD" or "REPLY"; stored as the first field in forum.txt. */
    public abstract String getPostType();

    /** One-line preview for lists. */
    public abstract String getHeadline();

    @Override
    public String toString() { return "[" + getPostType() + " " + postId + " by " + authorId + ", " + date + "] " + getHeadline(); }
}
