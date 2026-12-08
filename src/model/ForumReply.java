package model;

/** A reply inside a forum thread. */
public class ForumReply extends ForumPost {
    private final String threadId;

    public ForumReply(String postId, String threadId, String authorId, String date, String body) {
        super(postId, authorId, date, body);
        if (threadId == null || threadId.trim().isEmpty()) throw new IllegalArgumentException("Thread ID is required.");
        this.threadId = threadId.trim().toUpperCase();
    }

    public String getThreadId() { return threadId; }

    @Override
    public String getPostType() { return "REPLY"; }

    @Override
    public String getHeadline() {
        String text = getBody().replace('\n', ' ');
        return text.length() <= 60 ? text : text.substring(0, 57) + "...";
    }
}
