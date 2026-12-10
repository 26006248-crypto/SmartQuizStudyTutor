package model;

/**
 * Stores every record in plain Java arrays, each with its own int counter.
 * Provides add / search / update / delete operations implemented with loops.
 * No Java collections (ArrayList, HashMap, ...) are used.
 *
 * Originally designed by Member 2; completed for SmartQuiz - UM Learning Hub.
 */
public class QuizManager {
    public static final int MAX_USERS = 500;
    public static final int MAX_QUESTIONS = 2000;
    public static final int MAX_ATTEMPTS = 20000;
    public static final int MAX_LOGS = 10000;
    public static final int MAX_COURSES = 2000;

    private User[] users = new User[MAX_USERS];
    private int userCount = 0;

    private Question[] questions = new Question[MAX_QUESTIONS];
    private int questionCount = 0;

    private QuizAttempt[] attempts = new QuizAttempt[MAX_ATTEMPTS];
    private int attemptCount = 0;

    private StudyLog[] logs = new StudyLog[MAX_LOGS];
    private int logCount = 0;

    private Course[] courses = new Course[MAX_COURSES];
    private int courseCount = 0;

    public static final int MAX_NOTES = 1000;
    public static final int MAX_SESSIONS = 5000;

    private LectureNote[] notes = new LectureNote[MAX_NOTES];
    private int noteCount = 0;

    private QuizSession[] sessions = new QuizSession[MAX_SESSIONS];
    private int sessionCount = 0;

    public QuizManager() { }

    // ------------------------------------------------------------------ users

    /** Adds a user after checking for a duplicate ID and free space. */
    public void addUser(User user) throws InvalidInputException, DuplicateRecordException, StorageFullException {
        if (user == null) throw new InvalidInputException("User cannot be empty.");
        if (findUserIndex(user.getUserId()) >= 0) {
            throw new DuplicateRecordException("User ID " + user.getUserId() + " already exists.");
        }
        if (userCount == users.length) throw new StorageFullException("User storage is full.");
        users[userCount++] = user;
    }

    /** Linear search for a user by ID (case-insensitive). */
    public User findUser(String userId) throws RecordNotFoundException {
        int index = findUserIndex(userId);
        if (index < 0) throw new RecordNotFoundException("User " + userId + " was not found.");
        return users[index];
    }

    /** Linear search by login email (case-insensitive); null when nobody uses it. */
    public User findUserByEmail(String email) {
        if (email == null || email.trim().isEmpty()) return null;
        for (int i = 0; i < userCount; i++) {
            if (users[i].getEmail().equalsIgnoreCase(email.trim())) return users[i];
        }
        return null;
    }

    /** Linear search by Google account ID; null when no account is linked to it. */
    public User findUserByGoogleId(String googleId) {
        if (googleId == null || googleId.trim().isEmpty()) return null;
        for (int i = 0; i < userCount; i++) {
            if (users[i].getGoogleId().equals(googleId.trim())) return users[i];
        }
        return null;
    }

    /** True when the ID is free (used to create IDs for Google sign-ups). */
    public boolean isUserIdFree(String userId) { return findUserIndex(userId) < 0; }

    private int findUserIndex(String userId) {
        if (userId == null) return -1;
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUserId().equalsIgnoreCase(userId.trim())) return i;
        }
        return -1;
    }

    /** Returns all students in a new array sized to the number found. */
    public Student[] getStudents() {
        int found = 0;
        for (int i = 0; i < userCount; i++) if (users[i] instanceof Student) found++;
        Student[] result = new Student[found];
        int next = 0;
        for (int i = 0; i < userCount; i++) {
            if (users[i] instanceof Student) result[next++] = (Student) users[i];
        }
        return result;
    }

    // -------------------------------------------------------------- questions

    /** Validates and inserts a question at the end of the array. */
    public void addQuestion(Question question)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        if (question == null) throw new InvalidInputException("Question cannot be empty.");
        if (findQuestionIndex(question.getQuestionId()) >= 0) {
            throw new DuplicateRecordException("Question ID " + question.getQuestionId() + " already exists.");
        }
        if (questionCount == questions.length) throw new StorageFullException("Question bank is full.");
        questions[questionCount++] = question;
    }

    /** Replaces the question that has the same ID. */
    public void updateQuestion(Question question) throws RecordNotFoundException {
        int index = findQuestionIndex(question.getQuestionId());
        if (index < 0) throw new RecordNotFoundException("Question " + question.getQuestionId() + " was not found.");
        questions[index] = question;
    }

    /** Deletes by shifting the following elements left; returns false if the ID is unknown. */
    public boolean deleteQuestion(String questionId) throws InvalidInputException {
        if (questionId == null || questionId.trim().isEmpty()) {
            throw new InvalidInputException("Question ID cannot be blank.");
        }
        int index = findQuestionIndex(questionId);
        if (index < 0) return false;
        for (int i = index; i < questionCount - 1; i++) questions[i] = questions[i + 1];
        questions[--questionCount] = null;
        return true;
    }

    public Question findQuestion(String questionId) throws RecordNotFoundException {
        int index = findQuestionIndex(questionId);
        if (index < 0) throw new RecordNotFoundException("Question " + questionId + " was not found.");
        return questions[index];
    }

    private int findQuestionIndex(String questionId) {
        if (questionId == null) return -1;
        for (int i = 0; i < questionCount; i++) {
            if (questions[i].getQuestionId().equalsIgnoreCase(questionId.trim())) return i;
        }
        return -1;
    }

    /** Linear search: questions whose topic contains the given text. */
    public Question[] searchQuestionsByTopic(String topic) throws InvalidInputException {
        if (topic == null || topic.trim().isEmpty()) throw new InvalidInputException("Topic cannot be blank.");
        String wanted = topic.trim().toLowerCase();
        Question[] matches = new Question[questionCount];
        int found = 0;
        for (int i = 0; i < questionCount; i++) {
            if (questions[i].getTopic().toLowerCase().contains(wanted)) matches[found++] = questions[i];
        }
        return trim(matches, found);
    }

    /**
     * Questions a user may see. A student sees the shared course banks plus their own personal
     * bank; an instructor sees only the shared course banks. Empty courseCode means all courses.
     */
    public Question[] questionsVisibleTo(String userId, String courseCode) {
        Question[] matches = new Question[questionCount];
        int found = 0;
        for (int i = 0; i < questionCount; i++) {
            Question q = questions[i];
            boolean courseOk = courseCode == null || courseCode.trim().isEmpty()
                    || q.getCourseCode().equalsIgnoreCase(courseCode.trim());
            boolean ownerOk = !q.isPersonal() || q.getOwnerId().equalsIgnoreCase(userId);
            if (courseOk && ownerOk) matches[found++] = q;
        }
        return trim(matches, found);
    }

    /** Bubble sort of the active questions by points, highest first. */
    public void sortQuestionsByPoints() {
        for (int pass = 0; pass < questionCount - 1; pass++) {
            for (int i = 0; i < questionCount - 1 - pass; i++) {
                if (questions[i].getPoints() < questions[i + 1].getPoints()) {
                    Question temp = questions[i];
                    questions[i] = questions[i + 1];
                    questions[i + 1] = temp;
                }
            }
        }
    }

    /** Next free ID such as Q013, found by scanning the highest number used so far. */
    public String nextQuestionId() {
        int highest = 0;
        for (int i = 0; i < questionCount; i++) highest = Math.max(highest, number(questions[i].getQuestionId()));
        return String.format("Q%03d", highest + 1);
    }

    // --------------------------------------------------------------- attempts

    public void recordAttempt(QuizAttempt attempt)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        if (attempt == null) throw new InvalidInputException("Attempt cannot be empty.");
        for (int i = 0; i < attemptCount; i++) {
            if (attempts[i].getAttemptId().equals(attempt.getAttemptId())) {
                throw new DuplicateRecordException("Attempt " + attempt.getAttemptId() + " already exists.");
            }
        }
        if (attemptCount == attempts.length) throw new StorageFullException("Attempt storage is full.");
        attempts[attemptCount++] = attempt;
    }

    /** All attempts by one student, oldest first. */
    public QuizAttempt[] attemptsForStudent(String studentId) {
        QuizAttempt[] matches = new QuizAttempt[attemptCount];
        int found = 0;
        for (int i = 0; i < attemptCount; i++) {
            if (attempts[i].getStudentId().equalsIgnoreCase(studentId)) matches[found++] = attempts[i];
        }
        QuizAttempt[] result = new QuizAttempt[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    public String nextAttemptId() {
        int highest = 0;
        for (int i = 0; i < attemptCount; i++) highest = Math.max(highest, number(attempts[i].getAttemptId()));
        return String.format("A%05d", highest + 1);
    }

    // ------------------------------------------------------------- study logs

    public void addStudyLog(StudyLog log)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        if (log == null) throw new InvalidInputException("Study log cannot be empty.");
        if (log.getCourseCode() == null || log.getCourseCode().trim().isEmpty()
                || log.getTopic() == null || log.getTopic().trim().isEmpty()) {
            throw new InvalidInputException("Course and topic are required for a study log.");
        }
        for (int i = 0; i < logCount; i++) {
            if (logs[i].getLogId().equals(log.getLogId())) {
                throw new DuplicateRecordException("Study log " + log.getLogId() + " already exists.");
            }
        }
        if (logCount == logs.length) throw new StorageFullException("Study log storage is full.");
        logs[logCount++] = log;
    }

    public StudyLog[] logsForStudent(String studentId) {
        StudyLog[] matches = new StudyLog[logCount];
        int found = 0;
        for (int i = 0; i < logCount; i++) {
            if (logs[i].getStudentId().equalsIgnoreCase(studentId)) matches[found++] = logs[i];
        }
        StudyLog[] result = new StudyLog[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    public String nextLogId() {
        int highest = 0;
        for (int i = 0; i < logCount; i++) highest = Math.max(highest, number(logs[i].getLogId()));
        return String.format("L%05d", highest + 1);
    }

    // ---------------------------------------------------------------- courses

    public void addCourse(Course course)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        if (course == null) throw new InvalidInputException("Course cannot be empty.");
        if (findCourseIndex(course.getStudentId(), course.getCourseCode()) >= 0) {
            throw new DuplicateRecordException(course.getCourseCode() + " is already in My Courses.");
        }
        if (courseCount == courses.length) throw new StorageFullException("Course storage is full.");
        courses[courseCount++] = course;
    }

    public Course findCourse(String studentId, String courseCode) throws RecordNotFoundException {
        int index = findCourseIndex(studentId, courseCode);
        if (index < 0) throw new RecordNotFoundException(courseCode + " is not in My Courses.");
        return courses[index];
    }

    public boolean removeCourse(String studentId, String courseCode) {
        int index = findCourseIndex(studentId, courseCode);
        if (index < 0) return false;
        for (int i = index; i < courseCount - 1; i++) courses[i] = courses[i + 1];
        courses[--courseCount] = null;
        return true;
    }

    public Course[] coursesForStudent(String studentId) {
        Course[] matches = new Course[courseCount];
        int found = 0;
        for (int i = 0; i < courseCount; i++) {
            if (courses[i].getStudentId().equalsIgnoreCase(studentId)) matches[found++] = courses[i];
        }
        Course[] result = new Course[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    private int findCourseIndex(String studentId, String courseCode) {
        if (studentId == null || courseCode == null) return -1;
        for (int i = 0; i < courseCount; i++) {
            if (courses[i].getStudentId().equalsIgnoreCase(studentId.trim())
                    && courses[i].getCourseCode().equalsIgnoreCase(courseCode.trim())) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------ lecture notes

    public void addNote(LectureNote note) throws InvalidInputException, DuplicateRecordException, StorageFullException {
        if (note == null) throw new InvalidInputException("Note cannot be empty.");
        if (findNoteIndex(note.getNoteId()) >= 0) throw new DuplicateRecordException("Note " + note.getNoteId() + " already exists.");
        if (noteCount == notes.length) throw new StorageFullException("Note storage is full.");
        notes[noteCount++] = note;
    }

    public LectureNote findNote(String noteId) throws RecordNotFoundException {
        int index = findNoteIndex(noteId);
        if (index < 0) throw new RecordNotFoundException("Note " + noteId + " was not found.");
        return notes[index];
    }

    public boolean deleteNote(String noteId) {
        int index = findNoteIndex(noteId);
        if (index < 0) return false;
        for (int i = index; i < noteCount - 1; i++) notes[i] = notes[i + 1];
        notes[--noteCount] = null;
        return true;
    }

    public LectureNote[] notesForOwner(String ownerId) {
        LectureNote[] matches = new LectureNote[noteCount];
        int found = 0;
        for (int i = 0; i < noteCount; i++) if (notes[i].getOwnerId().equalsIgnoreCase(ownerId)) matches[found++] = notes[i];
        LectureNote[] result = new LectureNote[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    private int findNoteIndex(String noteId) {
        if (noteId == null) return -1;
        for (int i = 0; i < noteCount; i++) if (notes[i].getNoteId().equalsIgnoreCase(noteId.trim())) return i;
        return -1;
    }

    public String nextNoteId() {
        int highest = 0;
        for (int i = 0; i < noteCount; i++) highest = Math.max(highest, number(notes[i].getNoteId()));
        return String.format("N%04d", highest + 1);
    }

    // ------------------------------------------------------------ quiz sessions

    public void addSession(QuizSession session) throws InvalidInputException, DuplicateRecordException, StorageFullException {
        if (session == null) throw new InvalidInputException("Quiz session cannot be empty.");
        if (findSessionIndex(session.getSessionId()) >= 0) {
            throw new DuplicateRecordException("Quiz " + session.getSessionId() + " already exists.");
        }
        if (sessionCount == sessions.length) throw new StorageFullException("Quiz history storage is full.");
        sessions[sessionCount++] = session;
    }

    public QuizSession findSession(String sessionId) throws RecordNotFoundException {
        int index = findSessionIndex(sessionId);
        if (index < 0) throw new RecordNotFoundException("Quiz " + sessionId + " was not found.");
        return sessions[index];
    }

    private int findSessionIndex(String sessionId) {
        if (sessionId == null) return -1;
        for (int i = 0; i < sessionCount; i++) if (sessions[i].getSessionId().equalsIgnoreCase(sessionId.trim())) return i;
        return -1;
    }

    /** A student's quizzes, newest first. */
    public QuizSession[] sessionsForStudent(String studentId) {
        QuizSession[] matches = new QuizSession[sessionCount];
        int found = 0;
        for (int i = sessionCount - 1; i >= 0; i--) {
            if (sessions[i].getStudentId().equalsIgnoreCase(studentId)) matches[found++] = sessions[i];
        }
        QuizSession[] result = new QuizSession[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    /** Answers that belong to one quiz session, in the order they were given. */
    public QuizAttempt[] attemptsForSession(String sessionId) {
        QuizAttempt[] matches = new QuizAttempt[attemptCount];
        int found = 0;
        for (int i = 0; i < attemptCount; i++) {
            if (attempts[i].getSessionId().equalsIgnoreCase(sessionId)) matches[found++] = attempts[i];
        }
        QuizAttempt[] result = new QuizAttempt[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    public String nextSessionId() {
        int highest = 0;
        for (int i = 0; i < sessionCount; i++) highest = Math.max(highest, number(sessions[i].getSessionId()));
        return String.format("QZ%05d", highest + 1);
    }

    /** All questions in the course banks plus every personal bank (used to count note coverage). */
    public Question[] questionsForNote(String noteId) {
        Question[] matches = new Question[questionCount];
        int found = 0;
        for (int i = 0; i < questionCount; i++) {
            if (questions[i].getNoteId().equalsIgnoreCase(noteId)) matches[found++] = questions[i];
        }
        return trim(matches, found);
    }

    // -------------------------------------------------------------- analytics

    /** Average percentage score of a student's attempts; 0 when there are none. */
    public double calculateStudentAverage(String studentId) throws InvalidInputException {
        if (studentId == null || studentId.trim().isEmpty()) {
            throw new InvalidInputException("Student ID cannot be blank.");
        }
        double earned = 0;
        double maximum = 0;
        for (int i = 0; i < attemptCount; i++) {
            if (attempts[i].getStudentId().equalsIgnoreCase(studentId.trim())) {
                earned += attempts[i].getEarnedScore();
                maximum += attempts[i].getMaxScore();
            }
        }
        return maximum == 0 ? 0.0 : earned * 100.0 / maximum;
    }

    // ---------------------------------------------------------------- helpers

    /** Reads the digits at the end of an ID such as Q012; returns 0 if there are none. */
    private static int number(String id) {
        int end = id.length();
        int start = end;
        while (start > 0 && Character.isDigit(id.charAt(start - 1))) start--;
        if (start == end || end - start > 9) return 0;
        return Integer.parseInt(id.substring(start, end));
    }

    private static Question[] trim(Question[] source, int count) {
        Question[] result = new Question[count];
        for (int i = 0; i < count; i++) result[i] = source[i];
        return result;
    }

    // Getters for file handling; they return the arrays and their active counts.
    public User[] getUsers() { return users; }
    public int getUserCount() { return userCount; }
    public Question[] getQuestions() { return questions; }
    public int getQuestionCount() { return questionCount; }
    public QuizAttempt[] getAttempts() { return attempts; }
    public int getAttemptCount() { return attemptCount; }
    public StudyLog[] getLogs() { return logs; }
    public int getLogCount() { return logCount; }
    public Course[] getCourses() { return courses; }
    public int getCourseCount() { return courseCount; }
    public LectureNote[] getNotes() { return notes; }
    public int getNoteCount() { return noteCount; }
    public QuizSession[] getSessions() { return sessions; }
    public int getSessionCount() { return sessionCount; }
}
