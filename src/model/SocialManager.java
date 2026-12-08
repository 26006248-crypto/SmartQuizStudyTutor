package model;

/**
 * Stores social-learning records (friend links for Study Sparks, forum threads and replies)
 * in plain arrays, each with its own int counter. Search, add and delete use loops.
 */
public class SocialManager {
    public static final int MAX_FRIENDSHIPS = 5000;
    public static final int MAX_THREADS = 2000;
    public static final int MAX_REPLIES = 10000;

    private Friendship[] friendships = new Friendship[MAX_FRIENDSHIPS];
    private int friendshipCount = 0;

    private ForumThread[] threads = new ForumThread[MAX_THREADS];
    private int threadCount = 0;

    private ForumReply[] replies = new ForumReply[MAX_REPLIES];
    private int replyCount = 0;

    // ---------------------------------------------------------- friendships

    public void addFriendship(Friendship link) throws DuplicateRecordException, StorageFullException {
        if (findLink(link.getRequesterId(), link.getAddresseeId()) != null) {
            throw new DuplicateRecordException("A friend request between these students already exists.");
        }
        if (friendshipCount == friendships.length) throw new StorageFullException("Friend storage is full.");
        friendships[friendshipCount++] = link;
    }

    /** The link between two students in either direction, or null. */
    public Friendship findLink(String a, String b) {
        for (int i = 0; i < friendshipCount; i++) if (friendships[i].connects(a, b)) return friendships[i];
        return null;
    }

    public Friendship findRequest(String requestId) throws RecordNotFoundException {
        for (int i = 0; i < friendshipCount; i++) {
            if (friendships[i].getRequestId().equalsIgnoreCase(requestId)) return friendships[i];
        }
        throw new RecordNotFoundException("Friend request " + requestId + " was not found.");
    }

    public boolean removeLink(String a, String b) {
        for (int i = 0; i < friendshipCount; i++) {
            if (friendships[i].connects(a, b)) {
                for (int j = i; j < friendshipCount - 1; j++) friendships[j] = friendships[j + 1];
                friendships[--friendshipCount] = null;
                return true;
            }
        }
        return false;
    }

    /** Every link (pending or accepted) that involves the student. */
    public Friendship[] linksFor(String studentId) {
        Friendship[] matches = new Friendship[friendshipCount];
        int found = 0;
        for (int i = 0; i < friendshipCount; i++) if (friendships[i].involves(studentId)) matches[found++] = friendships[i];
        Friendship[] result = new Friendship[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    public String nextRequestId() {
        int highest = 0;
        for (int i = 0; i < friendshipCount; i++) highest = Math.max(highest, number(friendships[i].getRequestId()));
        return String.format("FR%05d", highest + 1);
    }

    // ---------------------------------------------------------------- forum

    public void addThread(ForumThread thread) throws DuplicateRecordException, StorageFullException {
        if (findThreadIndex(thread.getPostId()) >= 0) throw new DuplicateRecordException("Thread " + thread.getPostId() + " already exists.");
        if (threadCount == threads.length) throw new StorageFullException("Forum storage is full.");
        threads[threadCount++] = thread;
    }

    public void addReply(ForumReply reply) throws DuplicateRecordException, StorageFullException {
        for (int i = 0; i < replyCount; i++) {
            if (replies[i].getPostId().equalsIgnoreCase(reply.getPostId())) {
                throw new DuplicateRecordException("Reply " + reply.getPostId() + " already exists.");
            }
        }
        if (replyCount == replies.length) throw new StorageFullException("Forum reply storage is full.");
        replies[replyCount++] = reply;
    }

    public ForumThread findThread(String threadId) throws RecordNotFoundException {
        int index = findThreadIndex(threadId);
        if (index < 0) throw new RecordNotFoundException("Thread " + threadId + " was not found.");
        return threads[index];
    }

    public ForumReply findReply(String replyId) throws RecordNotFoundException {
        for (int i = 0; i < replyCount; i++) if (replies[i].getPostId().equalsIgnoreCase(replyId)) return replies[i];
        throw new RecordNotFoundException("Reply " + replyId + " was not found.");
    }

    private int findThreadIndex(String threadId) {
        if (threadId == null) return -1;
        for (int i = 0; i < threadCount; i++) if (threads[i].getPostId().equalsIgnoreCase(threadId.trim())) return i;
        return -1;
    }

    /** Threads for a course (or all courses when blank), newest first. */
    public ForumThread[] threadsForCourse(String courseCode) {
        ForumThread[] matches = new ForumThread[threadCount];
        int found = 0;
        for (int i = threadCount - 1; i >= 0; i--) {
            if (courseCode == null || courseCode.trim().isEmpty() || threads[i].getCourseCode().equalsIgnoreCase(courseCode.trim())) {
                matches[found++] = threads[i];
            }
        }
        ForumThread[] result = new ForumThread[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    /** Replies of one thread, oldest first. */
    public ForumReply[] repliesFor(String threadId) {
        ForumReply[] matches = new ForumReply[replyCount];
        int found = 0;
        for (int i = 0; i < replyCount; i++) if (replies[i].getThreadId().equalsIgnoreCase(threadId)) matches[found++] = replies[i];
        ForumReply[] result = new ForumReply[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    /** Deletes a thread together with all of its replies. */
    public boolean deleteThread(String threadId) {
        int index = findThreadIndex(threadId);
        if (index < 0) return false;
        for (int i = index; i < threadCount - 1; i++) threads[i] = threads[i + 1];
        threads[--threadCount] = null;
        int kept = 0;
        for (int i = 0; i < replyCount; i++) {
            if (!replies[i].getThreadId().equalsIgnoreCase(threadId)) replies[kept++] = replies[i];
        }
        for (int i = kept; i < replyCount; i++) replies[i] = null;
        replyCount = kept;
        return true;
    }

    public boolean deleteReply(String replyId) {
        for (int i = 0; i < replyCount; i++) {
            if (replies[i].getPostId().equalsIgnoreCase(replyId)) {
                for (int j = i; j < replyCount - 1; j++) replies[j] = replies[j + 1];
                replies[--replyCount] = null;
                return true;
            }
        }
        return false;
    }

    /** Question Bounty points a user earned from replies marked helpful. */
    public int helpfulPoints(String userId) {
        int points = 0;
        for (int i = 0; i < threadCount; i++) {
            String helpful = threads[i].getHelpfulReplyId();
            if (helpful.isEmpty()) continue;
            for (int j = 0; j < replyCount; j++) {
                if (replies[j].getPostId().equalsIgnoreCase(helpful) && replies[j].getAuthorId().equalsIgnoreCase(userId)) {
                    points += threads[i].getRewardPoints();
                }
            }
        }
        return points;
    }

    /** Number of a user's replies that were marked helpful. */
    public int helpfulAnswers(String userId) {
        int count = 0;
        for (int i = 0; i < threadCount; i++) {
            String helpful = threads[i].getHelpfulReplyId();
            if (helpful.isEmpty()) continue;
            for (int j = 0; j < replyCount; j++) {
                if (replies[j].getPostId().equalsIgnoreCase(helpful) && replies[j].getAuthorId().equalsIgnoreCase(userId)) count++;
            }
        }
        return count;
    }

    public String nextThreadId() {
        int highest = 0;
        for (int i = 0; i < threadCount; i++) highest = Math.max(highest, number(threads[i].getPostId()));
        return String.format("T%05d", highest + 1);
    }

    public String nextReplyId() {
        int highest = 0;
        for (int i = 0; i < replyCount; i++) highest = Math.max(highest, number(replies[i].getPostId()));
        return String.format("R%05d", highest + 1);
    }

    private static int number(String id) {
        int end = id.length();
        int start = end;
        while (start > 0 && Character.isDigit(id.charAt(start - 1))) start--;
        if (start == end || end - start > 9) return 0;
        return Integer.parseInt(id.substring(start, end));
    }

    // Getters for file handling.
    public Friendship[] getFriendships() { return friendships; }
    public int getFriendshipCount() { return friendshipCount; }
    public ForumThread[] getThreads() { return threads; }
    public int getThreadCount() { return threadCount; }
    public ForumReply[] getReplies() { return replies; }
    public int getReplyCount() { return replyCount; }
}
