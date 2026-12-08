package service;

import java.io.IOException;
import java.time.LocalDate;
import model.Course;
import model.DuplicateRecordException;
import model.ForumPost;
import model.ForumReply;
import model.ForumThread;
import model.Friendship;
import model.InvalidInputException;
import model.PermissionDeniedException;
import model.QuizAttempt;
import model.QuizManager;
import model.RecordNotFoundException;
import model.SocialManager;
import model.StorageFullException;
import model.Student;
import model.StudyLog;
import model.User;
import storage.DataStore;

/**
 * Social learning: Study Sparks (friends and shared streaks), the course discussion forum with
 * Question Bounty, and study buddy matching. Personal daily streaks are a separate feature
 * (Analytics.streak); a shared streak only grows on days when BOTH friends were active.
 * All methods lock on the LearningHub so the API can call them safely from several threads.
 */
public class SocialService {
    private final Object lock;
    private final QuizManager manager;
    private final SocialManager social;
    private final DataStore store;

    SocialService(Object lock, QuizManager manager, SocialManager social, DataStore store) {
        this.lock = lock;
        this.manager = manager;
        this.social = social;
        this.store = store;
    }

    // ================================================================ Study Sparks

    /**
     * Sends a friend request to a student found by user ID or matric number. If that student had
     * already sent you a request, it is accepted instead.
     */
    public Friendship sendFriendRequest(String studentId, String friend)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            DuplicateRecordException, StorageFullException, IOException {
        synchronized (lock) {
            Student me = requireStudent(studentId);
            if (friend == null || friend.trim().isEmpty()) throw new InvalidInputException("Enter your friend's user ID or matric number.");
            Student other = findStudentByIdOrMatric(friend.trim());
            if (other.getUserId().equals(me.getUserId())) throw new InvalidInputException("You cannot add yourself as a friend.");
            Friendship existing = social.findLink(me.getUserId(), other.getUserId());
            if (existing != null) {
                if (!existing.isAccepted() && existing.getAddresseeId().equals(me.getUserId())) {
                    existing.accept(LocalDate.now().toString());
                    store.saveFriends(social);
                    return existing;
                }
                throw new DuplicateRecordException(existing.isAccepted() ? "You are already friends with " + other.getName() + "."
                        : "A friend request to " + other.getName() + " is already pending.");
            }
            Friendship link;
            try {
                link = new Friendship(social.nextRequestId(), me.getUserId(), other.getUserId(), Friendship.PENDING,
                        LocalDate.now().toString());
            } catch (IllegalArgumentException invalid) {
                throw new InvalidInputException(invalid.getMessage());
            }
            social.addFriendship(link);
            store.saveFriends(social);
            return link;
        }
    }

    /** Accepts or declines a request sent to this student. Declining removes the request. */
    public Friendship respondToRequest(String studentId, String requestId, boolean accept)
            throws RecordNotFoundException, PermissionDeniedException, InvalidInputException, IOException {
        synchronized (lock) {
            requireStudent(studentId);
            Friendship link = social.findRequest(requestId);
            if (!link.getAddresseeId().equalsIgnoreCase(studentId.trim())) {
                throw new PermissionDeniedException("Only the student who received this request can answer it.");
            }
            if (link.isAccepted()) throw new InvalidInputException("This request was already accepted.");
            if (accept) link.accept(LocalDate.now().toString());
            else social.removeLink(link.getRequesterId(), link.getAddresseeId());
            store.saveFriends(social);
            return link;
        }
    }

    /** Removes a friend (or cancels a pending request) in either direction. */
    public void removeFriend(String studentId, String friendId)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        synchronized (lock) {
            requireStudent(studentId);
            if (!social.removeLink(studentId.trim(), friendId == null ? "" : friendId.trim())) {
                throw new RecordNotFoundException("No friend or request with " + friendId + ".");
            }
            store.saveFriends(social);
        }
    }

    /** Accepted friends with their shared streak and today's progress (longest current streak first). */
    public FriendSpark[] sparks(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        synchronized (lock) {
            Student me = requireStudent(studentId);
            Friendship[] links = social.linksFor(me.getUserId());
            int accepted = 0;
            for (Friendship f : links) if (f.isAccepted()) accepted++;
            FriendSpark[] result = new FriendSpark[accepted];
            int next = 0;
            LocalDate today = LocalDate.now();
            QuizAttempt[] myAttempts = manager.attemptsForStudent(me.getUserId());
            StudyLog[] myLogs = manager.logsForStudent(me.getUserId());
            for (Friendship f : links) {
                if (!f.isAccepted()) continue;
                String otherId = f.otherStudent(me.getUserId());
                QuizAttempt[] theirAttempts = manager.attemptsForStudent(otherId);
                StudyLog[] theirLogs = manager.logsForStudent(otherId);
                int current = Analytics.sharedStreak(myAttempts, myLogs, theirAttempts, theirLogs, today, f.getAcceptedDate());
                int longest = longestShared(myAttempts, myLogs, theirAttempts, theirLogs, f.getAcceptedDate(), today);
                result[next++] = new FriendSpark(otherId, nameOf(otherId), f.getAcceptedDate(), current, Math.max(current, longest),
                        Analytics.activeOn(myAttempts, myLogs, today.toString()),
                        Analytics.activeOn(theirAttempts, theirLogs, today.toString()));
            }
            for (int i = 1; i < result.length; i++) {   // insertion sort, highest streak first
                FriendSpark key = result[i];
                int j = i - 1;
                while (j >= 0 && result[j].getSharedStreak() < key.getSharedStreak()) {
                    result[j + 1] = result[j];
                    j--;
                }
                result[j + 1] = key;
            }
            return result;
        }
    }

    /** Longest run of days (from the acceptance date to today) when both students were active. */
    private static int longestShared(QuizAttempt[] a1, StudyLog[] l1, QuizAttempt[] a2, StudyLog[] l2, String since, LocalDate today) {
        LocalDate day;
        try {
            day = since == null || since.isEmpty() ? today : LocalDate.parse(since);
        } catch (RuntimeException badDate) {
            day = today;
        }
        int best = 0;
        int run = 0;
        while (!day.isAfter(today)) {
            String d = day.toString();
            run = Analytics.activeOn(a1, l1, d) && Analytics.activeOn(a2, l2, d) ? run + 1 : 0;
            best = Math.max(best, run);
            day = day.plusDays(1);
        }
        return best;
    }

    /** Pending requests sent TO this student. */
    public Friendship[] incomingRequests(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        return pending(studentId, true);
    }

    /** Pending requests sent BY this student. */
    public Friendship[] outgoingRequests(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        return pending(studentId, false);
    }

    private Friendship[] pending(String studentId, boolean incoming) throws RecordNotFoundException, PermissionDeniedException {
        synchronized (lock) {
            Student me = requireStudent(studentId);
            Friendship[] links = social.linksFor(me.getUserId());
            Friendship[] matches = new Friendship[links.length];
            int found = 0;
            for (Friendship f : links) {
                if (f.isAccepted()) continue;
                boolean toMe = f.getAddresseeId().equals(me.getUserId());
                if (toMe == incoming) matches[found++] = f;
            }
            Friendship[] result = new Friendship[found];
            for (int i = 0; i < found; i++) result[i] = matches[i];
            return result;
        }
    }

    public int friendCount(String studentId) {
        synchronized (lock) {
            int count = 0;
            for (Friendship f : social.linksFor(studentId)) if (f.isAccepted()) count++;
            return count;
        }
    }

    /** Highest current shared streak with any friend. */
    public int bestSharedStreak(String studentId) {
        try {
            int best = 0;
            for (FriendSpark s : sparks(studentId)) best = Math.max(best, s.getSharedStreak());
            return best;
        } catch (RecordNotFoundException | PermissionDeniedException notAStudent) {
            return 0;
        }
    }

    // ================================================================ discussion forum + Question Bounty

    public ForumThread createThread(String userId, String courseCode, String title, String body, int bountyPoints)
            throws RecordNotFoundException, InvalidInputException, DuplicateRecordException, StorageFullException, IOException {
        synchronized (lock) {
            User author = manager.findUser(userId);
            ForumThread thread;
            try {
                thread = new ForumThread(social.nextThreadId(), courseCode, author.getUserId(), LocalDate.now().toString(), title, body);
                thread.setBountyPoints(bountyPoints);
            } catch (IllegalArgumentException invalid) {
                throw new InvalidInputException(invalid.getMessage());
            }
            social.addThread(thread);
            store.saveForum(social);
            return thread;
        }
    }

    public ForumReply reply(String userId, String threadId, String body)
            throws RecordNotFoundException, InvalidInputException, DuplicateRecordException, StorageFullException, IOException {
        synchronized (lock) {
            User author = manager.findUser(userId);
            ForumThread thread = social.findThread(threadId);
            ForumReply reply;
            try {
                reply = new ForumReply(social.nextReplyId(), thread.getPostId(), author.getUserId(), LocalDate.now().toString(), body);
            } catch (IllegalArgumentException invalid) {
                throw new InvalidInputException(invalid.getMessage());
            }
            social.addReply(reply);
            store.saveForum(social);
            return reply;
        }
    }

    /** Threads for a course (blank = all courses), newest first. */
    public ForumThread[] threads(String userId, String courseCode) throws RecordNotFoundException {
        synchronized (lock) {
            manager.findUser(userId);
            return social.threadsForCourse(courseCode);
        }
    }

    public ForumThread thread(String userId, String threadId) throws RecordNotFoundException {
        synchronized (lock) {
            manager.findUser(userId);
            return social.findThread(threadId);
        }
    }

    public ForumReply[] replies(String userId, String threadId) throws RecordNotFoundException {
        synchronized (lock) {
            manager.findUser(userId);
            social.findThread(threadId);
            return social.repliesFor(threadId);
        }
    }

    public int replyCount(String threadId) {
        synchronized (lock) {
            return social.repliesFor(threadId).length;
        }
    }

    /**
     * Question Bounty: the thread author marks one reply as helpful; its author earns the bounty
     * (or 10 points if no bounty was set). You cannot reward your own reply, and the choice is final.
     */
    public ForumThread markHelpful(String userId, String threadId, String replyId)
            throws RecordNotFoundException, PermissionDeniedException, InvalidInputException, IOException {
        synchronized (lock) {
            manager.findUser(userId);
            ForumThread thread = social.findThread(threadId);
            if (!thread.getAuthorId().equalsIgnoreCase(userId.trim())) {
                throw new PermissionDeniedException("Only the person who asked can mark an answer as helpful.");
            }
            if (!thread.getHelpfulReplyId().isEmpty()) throw new InvalidInputException("A helpful answer was already chosen.");
            ForumReply reply = social.findReply(replyId);
            if (!reply.getThreadId().equalsIgnoreCase(thread.getPostId())) {
                throw new InvalidInputException("That reply is not in this thread.");
            }
            if (reply.getAuthorId().equalsIgnoreCase(thread.getAuthorId())) {
                throw new InvalidInputException("You cannot mark your own reply as helpful.");
            }
            thread.setHelpfulReplyId(reply.getPostId());
            store.saveForum(social);
            return thread;
        }
    }

    /**
     * Deletes a thread (with its replies) or a reply. Authors may delete their own posts and
     * instructors may delete any post (moderation).
     */
    public void deletePost(String userId, String postId)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        synchronized (lock) {
            User user = manager.findUser(userId);
            ForumPost post;
            try {
                post = social.findThread(postId);
            } catch (RecordNotFoundException notAThread) {
                post = social.findReply(postId);
            }
            if (!user.canManageQuestions() && !post.getAuthorId().equalsIgnoreCase(user.getUserId())) {
                throw new PermissionDeniedException("You can only delete your own posts.");
            }
            if (post instanceof ForumThread) {
                social.deleteThread(post.getPostId());
            } else {
                ForumReply reply = (ForumReply) post;
                ForumThread thread = social.findThread(reply.getThreadId());
                if (thread.getHelpfulReplyId().equalsIgnoreCase(reply.getPostId())) {
                    throw new PermissionDeniedException("This reply was marked helpful and can no longer be deleted.");
                }
                social.deleteReply(reply.getPostId());
            }
            store.saveForum(social);
        }
    }

    public int helpfulPoints(String userId) {
        synchronized (lock) {
            return social.helpfulPoints(userId);
        }
    }

    /** Display name of a user, or the ID if the account no longer exists. */
    public String nameOf(String userId) {
        synchronized (lock) {
            try {
                return manager.findUser(userId).getName();
            } catch (RecordNotFoundException gone) {
                return userId;
            }
        }
    }

    // ================================================================ study buddy matching

    /**
     * Suggests study partners: students who share at least one course in My Courses, ranked by shared
     * courses and complementary strengths (they are strong where you are weak, and the other way round).
     */
    public StudyBuddy[] studyBuddies(String studentId, int limit) throws RecordNotFoundException, PermissionDeniedException {
        synchronized (lock) {
            Student me = requireStudent(studentId);
            Course[] myCourses = manager.coursesForStudent(me.getUserId());
            TopicStat[] myMap = Analytics.knowledgeMap(manager.attemptsForStudent(me.getUserId()));
            Student[] students = manager.getStudents();
            StudyBuddy[] found = new StudyBuddy[students.length];
            int count = 0;
            for (Student other : students) {
                if (other.getUserId().equals(me.getUserId())) continue;
                Course[] theirCourses = manager.coursesForStudent(other.getUserId());
                String shared = "";
                int sharedCount = 0;
                for (Course mine : myCourses) {
                    for (Course theirs : theirCourses) {
                        if (mine.getCourseCode().equals(theirs.getCourseCode())) {
                            shared = shared.isEmpty() ? mine.getCourseCode() : shared + ", " + mine.getCourseCode();
                            sharedCount++;
                        }
                    }
                }
                if (sharedCount == 0) continue;
                TopicStat[] theirMap = Analytics.knowledgeMap(manager.attemptsForStudent(other.getUserId()));
                String theyHelp = complementary(theirMap, myMap);
                String iHelp = complementary(myMap, theirMap);
                int score = sharedCount * 2 + countItems(theyHelp) * 3 + countItems(iHelp);
                boolean friend = social.findLink(me.getUserId(), other.getUserId()) != null
                        && social.findLink(me.getUserId(), other.getUserId()).isAccepted();
                found[count++] = new StudyBuddy(other.getUserId(), other.getName(), shared, theyHelp, iHelp, score, friend);
            }
            for (int i = 1; i < count; i++) {   // insertion sort, best match first
                StudyBuddy key = found[i];
                int j = i - 1;
                while (j >= 0 && found[j].getScore() < key.getScore()) {
                    found[j + 1] = found[j];
                    j--;
                }
                found[j + 1] = key;
            }
            int size = Math.min(count, Math.max(limit, 0));
            StudyBuddy[] result = new StudyBuddy[size];
            for (int i = 0; i < size; i++) result[i] = found[i];
            return result;
        }
    }

    /** Topics where "strong" is Mastered/Almost Mastered and "weak" needs practice, as "COURSE/Topic, ...". */
    private static String complementary(TopicStat[] strong, TopicStat[] weak) {
        String topics = "";
        for (TopicStat s : strong) {
            boolean isStrong = s.getStatus().equals(TopicStat.MASTERED) || s.getStatus().equals(TopicStat.ALMOST_MASTERED);
            if (!isStrong) continue;
            for (TopicStat w : weak) {
                if (w.isWeak() && w.getCourseCode().equalsIgnoreCase(s.getCourseCode()) && w.getTopic().equalsIgnoreCase(s.getTopic())) {
                    String item = s.getCourseCode() + "/" + s.getTopic();
                    topics = topics.isEmpty() ? item : topics + ", " + item;
                }
            }
        }
        return topics;
    }

    private static int countItems(String list) { return list.isEmpty() ? 0 : list.split(", ").length; }

    // ================================================================ helpers

    private Student requireStudent(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        User user = manager.findUser(studentId);
        if (!(user instanceof Student)) throw new PermissionDeniedException("Study Sparks is for student accounts.");
        return (Student) user;
    }

    private Student findStudentByIdOrMatric(String value) throws RecordNotFoundException, PermissionDeniedException {
        try {
            return requireStudent(value);
        } catch (RecordNotFoundException notAnId) {
            for (Student s : manager.getStudents()) {
                if (!s.getMatricNumber().isEmpty() && s.getMatricNumber().equalsIgnoreCase(value)) return s;
            }
            throw new RecordNotFoundException("No student with user ID or matric number " + value + ".");
        }
    }
}
