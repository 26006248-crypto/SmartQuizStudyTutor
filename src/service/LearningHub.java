package service;

import ai.AIServiceException;
import ai.AITutor;
import ai.GeneratedQuiz;
import java.io.IOException;
import model.AuthenticationException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import model.Course;
import model.DuplicateRecordException;
import model.Instructor;
import model.InvalidInputException;
import model.JournalEntry;
import model.LectureNote;
import model.QuizSession;
import model.SocialManager;
import model.MCQQuestion;
import model.PermissionDeniedException;
import model.Question;
import model.QuizAttempt;
import model.QuizManager;
import model.RecordNotFoundException;
import model.ShortAnswerQuestion;
import model.StorageFullException;
import model.Student;
import model.StudyJournal;
import model.StudyLog;
import model.TrueFalseQuestion;
import model.User;
import storage.DataStore;

/**
 * The business layer shared by the text menu and the HTTP API. It applies the rules for
 * each role, keeps the arrays in QuizManager up to date and saves the affected .txt file
 * after every change. Methods are synchronized so the API can safely serve requests.
 */
public class LearningHub {
    private final QuizManager manager = new QuizManager();
    private final SocialManager socialRecords = new SocialManager();
    private final DataStore store;
    private final AITutor tutor;
    private final SocialService social;
    private final StudyJournal journal = new StudyJournal();

    public LearningHub(DataStore store, AITutor tutor) throws IOException {
        this.store = store;
        this.tutor = tutor;
        store.loadAll(manager, socialRecords);
        store.loadJournal(journal);
        this.social = new SocialService(this, manager, socialRecords, store);
    }

    public DataStore getStore() { return store; }

    /** Study Sparks, forum, Question Bounty and study buddies. */
    public SocialService social() { return social; }

    public boolean isAiConfigured() { return tutor.isConfigured(); }

    /** Startup message about the AI key (never contains the key). */
    public String aiStatusLine() { return tutor.statusLine(); }

    // ============================================================ accounts

    /** Signs in with a user ID (e.g. S001 or I001). */
    public synchronized User login(String userId) throws InvalidInputException, RecordNotFoundException {
        requireText(userId, "User ID");
        return manager.findUser(userId);
    }

    /** The user with this ID, or null (no exception). Used to decide whether a request needs a login token. */
    public synchronized User findUserOrNull(String userId) {
        if (isBlank(userId)) return null;
        try {
            return manager.findUser(userId);
        } catch (RecordNotFoundException missing) {
            return null;
        }
    }

    /**
     * Password login with a user ID or email. Accounts with a password need the right one; accounts
     * linked to Google must use Google; older demo accounts without either open with the ID alone.
     */
    public synchronized User authenticate(String idOrEmail, String password)
            throws InvalidInputException, RecordNotFoundException, AuthenticationException {
        requireText(idOrEmail, "User ID or email");
        User user;
        if (idOrEmail.indexOf('@') > 0) {
            user = manager.findUserByEmail(idOrEmail);
            if (user == null) throw new RecordNotFoundException("No account uses the email " + idOrEmail.trim() + ".");
        } else {
            user = manager.findUser(idOrEmail);
        }
        if (user.hasPassword()) {
            if (isBlank(password)) throw new AuthenticationException("Enter your password.");
            if (!PasswordHasher.verify(password, user.getPasswordHash())) {
                throw new AuthenticationException("Wrong user ID / email or password.");
            }
        } else if (!user.getGoogleId().isEmpty()) {
            throw new AuthenticationException("This account signs in with Google. Use the \"Sign in with Google\" button.");
        }
        return user;
    }

    /** Creates a new student account with a full profile (no password: an open demo-style account). */
    public synchronized Student registerStudent(String userId, String name, String matric, String faculty,
                                                String programme, int year, int semester)
            throws InvalidInputException, DuplicateRecordException, StorageFullException, IOException {
        return registerStudent(userId, name, matric, faculty, programme, year, semester, "", "");
    }

    /** Creates a new student account; with a password the account can only be opened with it. */
    public synchronized Student registerStudent(String userId, String name, String matric, String faculty,
                                                String programme, int year, int semester, String email, String password)
            throws InvalidInputException, DuplicateRecordException, StorageFullException, IOException {
        if (!isBlank(password)) PasswordHasher.checkRules(password);
        Student student;
        try {
            student = new Student(userId, name, matric, faculty, programme, year, semester);
            student.setEmail(email);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        if (!student.getEmail().isEmpty() && manager.findUserByEmail(student.getEmail()) != null) {
            throw new DuplicateRecordException("The email " + student.getEmail() + " is already used by another account.");
        }
        if (!isBlank(password)) student.setPasswordHash(PasswordHasher.hash(password));
        manager.addUser(student);
        store.saveUsers(manager);
        return student;
    }

    /** True when this Google account already has a SmartQuiz account. */
    public synchronized boolean hasGoogleAccount(String googleId) {
        return manager.findUserByGoogleId(googleId) != null;
    }

    /**
     * Google sign-in (the ID token was already checked with Google by the API layer). Returns the
     * linked account, or creates a new student account (ID G00001, G00002, ...) on the first visit.
     * An email that already belongs to another account is not linked automatically, so nobody can
     * take over an account by registering someone else's email first.
     */
    public synchronized User googleSignIn(String googleId, String email, String name)
            throws InvalidInputException, AuthenticationException, DuplicateRecordException,
            StorageFullException, IOException {
        requireText(googleId, "Google account");
        User linked = manager.findUserByGoogleId(googleId);
        if (linked != null) return linked;
        if (manager.findUserByEmail(email) != null) {
            throw new AuthenticationException("An account with " + email
                    + " already exists. Log in with your user ID and password instead.");
        }
        String userId = null;
        for (int n = 1; n <= 99999 && userId == null; n++) {
            String candidate = String.format("G%05d", n);
            if (manager.isUserIdFree(candidate)) userId = candidate;
        }
        if (userId == null) throw new StorageFullException("No free user IDs left for Google accounts.");
        String displayName = isBlank(name) ? email.substring(0, Math.max(1, email.indexOf('@'))) : name;
        Student student;
        try {
            student = new Student(userId, displayName);
            student.setEmail(email);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        student.setGoogleId(googleId);
        manager.addUser(student);
        store.saveUsers(manager);
        return student;
    }

    /**
     * Sets or changes a password. Needs the current password when one is set. Open demo accounts
     * (no password, no Google) cannot get one, so nobody can lock the shared demo accounts.
     */
    public synchronized User setPassword(String userId, String currentPassword, String newPassword)
            throws InvalidInputException, RecordNotFoundException, AuthenticationException, IOException {
        requireText(userId, "User ID");
        User user = manager.findUser(userId);
        if (!user.hasCredentials()) {
            throw new InvalidInputException("Shared demo accounts cannot have a password. Create your own account instead.");
        }
        if (user.hasPassword() && !PasswordHasher.verify(currentPassword == null ? "" : currentPassword, user.getPasswordHash())) {
            throw new AuthenticationException("Your current password is wrong.");
        }
        PasswordHasher.checkRules(newPassword);
        user.setPasswordHash(PasswordHasher.hash(newPassword));
        store.saveUsers(manager);
        return user;
    }

    /** Updates a student's profile; blank text fields keep their old value. */
    public synchronized Student updateProfile(String studentId, String name, String matric, String faculty,
                                              String programme, int year, int semester)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException, IOException {
        Student student = requireStudent(studentId);
        try {
            if (!isBlank(name)) student.setName(name);
            if (!isBlank(matric)) student.setMatricNumber(matric);
            if (!isBlank(faculty)) student.setFaculty(faculty);
            if (!isBlank(programme)) student.setProgramme(programme);
            if (year > 0) student.setYear(year);
            if (semester > 0) student.setSemester(semester);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        store.saveUsers(manager);
        return student;
    }

    /** Saves the personal bio / learning motto shown on the Dashboard (students and instructors). */
    public synchronized User setBio(String userId, String bio)
            throws InvalidInputException, RecordNotFoundException, IOException {
        requireText(userId, "User ID");
        User user = manager.findUser(userId);
        try {
            user.setBio(bio);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        store.saveUsers(manager);
        return user;
    }

    // ============================================================ learning journal

    /** Every journal day of a student, newest first. */
    public synchronized JournalEntry[] journal(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        return journal.forStudent(studentId);
    }

    /** Updates the journal text and/or mood for one day; a null value keeps what is there. */
    public synchronized JournalEntry updateJournalDay(String studentId, String date, String text, String mood)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            StorageFullException, IOException {
        JournalEntry entry = journalDay(studentId, date);
        try {
            if (text != null) entry.setText(text);
            if (mood != null) entry.setMood(mood);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        return saveJournalDay(entry);
    }

    public synchronized JournalEntry addGoal(String studentId, String date, String goal)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            StorageFullException, IOException {
        JournalEntry entry = journalDay(studentId, date);
        try {
            entry.addGoal(goal, false);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        return saveJournalDay(entry);
    }

    /** Ticks or unticks a goal (index starts at 0), or removes it when remove is true. */
    public synchronized JournalEntry updateGoal(String studentId, String date, int index, boolean done, boolean remove)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            StorageFullException, IOException {
        JournalEntry entry = journalDay(studentId, date);
        try {
            if (remove) entry.removeGoal(index);
            else entry.setGoalDone(index, done);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        return saveJournalDay(entry);
    }

    /** The stored day, or a new unsaved one. */
    private JournalEntry journalDay(String studentId, String date)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        String day;
        try {
            day = JournalEntry.checkDate(date);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        JournalEntry entry = journal.find(studentId, day);
        return entry != null ? entry : new JournalEntry(studentId, day);
    }

    /** Stores a changed day; an empty day is removed so the file only keeps real entries. */
    private JournalEntry saveJournalDay(JournalEntry entry) throws StorageFullException, IOException {
        boolean stored = journal.find(entry.getStudentId(), entry.getDate()) != null;
        if (entry.isEmpty()) {
            if (stored) journal.remove(entry);
        } else if (!stored) {
            try {
                journal.add(entry);
            } catch (DuplicateRecordException impossible) {
                // find() above showed it is not stored yet
            }
        }
        store.saveJournal(journal);
        return entry;
    }

    // ============================================================ My Courses

    public synchronized Course addCourse(String studentId, String code, String name, int semester, String examDate)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            DuplicateRecordException, StorageFullException, IOException {
        requireStudent(studentId);
        Course course;
        try {
            course = new Course(studentId, code, name, semester);
            course.setExamDate(examDate);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        manager.addCourse(course);
        store.saveCourses(manager);
        return course;
    }

    /** Changes the name, semester or exam date of a course in My Courses. */
    public synchronized Course updateCourse(String studentId, String code, String name, int semester, String examDate)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException, IOException {
        requireStudent(studentId);
        Course course = manager.findCourse(studentId, code);
        try {
            if (!isBlank(name)) course.setCourseName(name);
            if (semester > 0) course.setSemester(semester);
            if (examDate != null) course.setExamDate(examDate);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        store.saveCourses(manager);
        return course;
    }

    public synchronized void removeCourse(String studentId, String code)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        requireStudent(studentId);
        if (!manager.removeCourse(studentId, code)) {
            throw new RecordNotFoundException(code + " is not in My Courses.");
        }
        store.saveCourses(manager);
    }

    public synchronized Course[] myCourses(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        return manager.coursesForStudent(studentId);
    }

    // ============================================================ question banks

    /** Questions visible to the user, optionally filtered by course and topic. */
    public synchronized Question[] questionsFor(String userId, String courseCode, String topic)
            throws RecordNotFoundException {
        manager.findUser(userId);
        Question[] visible = manager.questionsVisibleTo(userId, courseCode);
        if (isBlank(topic)) return visible;
        Question[] matches = new Question[visible.length];
        int found = 0;
        for (Question q : visible) {
            if (q.getTopic().equalsIgnoreCase(topic.trim())) matches[found++] = q;
        }
        Question[] result = new Question[found];
        for (int i = 0; i < found; i++) result[i] = matches[i];
        return result;
    }

    public synchronized Question findQuestion(String questionId) throws RecordNotFoundException {
        return manager.findQuestion(questionId);
    }

    /**
     * Builds an MCQ (when options are given) or short-answer question from raw fields.
     * Converts validation problems into InvalidInputException.
     */
    public static Question buildQuestion(String id, String courseCode, String topic, String prompt, int points,
                                         String difficulty, String[] options, String answer, String explanation)
            throws InvalidInputException {
        return buildQuestion(id, courseCode, topic, prompt, points, difficulty, "", options, answer, explanation);
    }

    /** Same as above, but type "TF" builds a true/false question (answer true/false/A/B). */
    public static Question buildQuestion(String id, String courseCode, String topic, String prompt, int points,
                                         String difficulty, String type, String[] options, String answer, String explanation)
            throws InvalidInputException {
        try {
            Question q;
            if (type != null && (type.trim().equalsIgnoreCase("TF") || type.trim().equalsIgnoreCase("TRUE_FALSE"))) {
                q = new TrueFalseQuestion(id, courseCode, topic, prompt, points, TrueFalseQuestion.parseValue(answer));
            } else if (options != null && options.length > 0) {
                q = new MCQQuestion(id, courseCode, topic, prompt, points, options, answer);
            } else {
                q = new ShortAnswerQuestion(id, courseCode, topic, prompt, points, answer);
            }
            q.setDifficulty(difficulty);
            q.setExplanation(explanation);
            return q;
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
    }

    /**
     * Saves a new question with a fresh ID. Instructors save into the shared course bank;
     * students save into their own personal bank.
     */
    public synchronized Question addQuestion(String userId, Question question)
            throws RecordNotFoundException, InvalidInputException, DuplicateRecordException,
            StorageFullException, IOException {
        User user = manager.findUser(userId);
        question.setQuestionId(manager.nextQuestionId());
        if (user.canManageQuestions()) {
            question.setSource(question.isAiGenerated() ? Question.SOURCE_AI_SHARED : Question.SOURCE_INSTRUCTOR);
        } else {
            question.setSource(Question.SOURCE_PERSONAL);
        }
        question.setOwnerId(user.getUserId());
        if (!question.getNoteId().isEmpty()) {
            // Only keep a note link to the user's own note, so nobody can change another user's coverage.
            LectureNote note = null;
            try {
                note = manager.findNote(question.getNoteId());
            } catch (RecordNotFoundException noSuchNote) {
                // fall through: link is dropped
            }
            if (note == null || !note.getOwnerId().equalsIgnoreCase(user.getUserId())) {
                question.setNoteId("");
                question.setSourceRef("");
            }
        }
        manager.addQuestion(question);
        store.saveQuestions(manager);
        return question;
    }

    /** Replaces a question's content. Ownership, source and AI label are kept. */
    public synchronized Question updateQuestion(String userId, Question updated)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        User user = manager.findUser(userId);
        Question existing = manager.findQuestion(updated.getQuestionId());
        requireCanEdit(user, existing);
        updated.setSource(existing.getSource());
        updated.setOwnerId(existing.getOwnerId());
        updated.setAiGenerated(existing.isAiGenerated());
        if (updated.getSourceRef().isEmpty()) updated.setSourceRef(existing.getSourceRef());
        if (updated.getNoteId().isEmpty()) updated.setNoteId(existing.getNoteId());
        manager.updateQuestion(updated);
        store.saveQuestions(manager);
        return updated;
    }

    public synchronized void deleteQuestion(String userId, String questionId)
            throws RecordNotFoundException, PermissionDeniedException, InvalidInputException, IOException {
        User user = manager.findUser(userId);
        Question existing = manager.findQuestion(questionId);
        requireCanEdit(user, existing);
        manager.deleteQuestion(questionId);
        store.saveQuestions(manager);
    }

    /** Instructors edit the shared banks; students edit only their own personal questions. */
    private static void requireCanEdit(User user, Question question) throws PermissionDeniedException {
        boolean allowed = user.canManageQuestions()
                ? !question.isPersonal()
                : question.isPersonal() && question.getOwnerId().equalsIgnoreCase(user.getUserId());
        if (!allowed) throw new PermissionDeniedException("You cannot change question " + question.getQuestionId() + ".");
    }

    // ============================================================ quiz

    /**
     * Picks the next adaptive question.
     *
     * @param excludeIds  questions already asked in this quiz
     * @param lastQuestionId previous question in this quiz (blank at the start)
     * @param lastCorrect whether that previous answer was correct
     */
    public synchronized Question nextQuestion(String studentId, String courseCode, String topic,
                                              String[] excludeIds, String lastQuestionId, boolean lastCorrect)
            throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        Question[] pool = questionsFor(studentId, courseCode, topic);
        String lastTopic = null;
        int lastLevel = AdaptiveQuizEngine.NO_PREVIOUS;
        if (!isBlank(lastQuestionId)) {
            try {
                Question last = manager.findQuestion(lastQuestionId);
                lastTopic = last.getTopic();
                lastLevel = last.getDifficultyLevel();
            } catch (RecordNotFoundException deleted) {
                // The previous question was deleted meanwhile; just start fresh.
            }
        }
        return AdaptiveQuizEngine.pickNext(pool, manager.attemptsForStudent(studentId), excludeIds,
                lastTopic, lastLevel, lastCorrect);
    }

    /** Marks an answer given outside a quiz session (kept for API compatibility). */
    public synchronized AnswerResult submitAnswer(String studentId, String questionId, String answer, int confidence)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            DuplicateRecordException, StorageFullException, IOException {
        return submitAnswer(studentId, questionId, answer, confidence, "");
    }

    /**
     * Marks an answer, records the attempt with its confidence and, when sessionId is given,
     * adds it to that quiz session (quiz history / exam simulator).
     */
    public synchronized AnswerResult submitAnswer(String studentId, String questionId, String answer, int confidence,
                                                  String sessionId)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            DuplicateRecordException, StorageFullException, IOException {
        requireStudent(studentId);
        requireText(answer, "Answer");
        if (confidence < QuizAttempt.CONFIDENCE_NOT_SURE || confidence > QuizAttempt.CONFIDENCE_VERY) {
            throw new InvalidInputException("Confidence must be 1 (not sure), 2 (somewhat) or 3 (very).");
        }
        Question q = manager.findQuestion(questionId);
        if (q.isPersonal() && !q.getOwnerId().equalsIgnoreCase(studentId)) {
            throw new PermissionDeniedException("That question belongs to another student's personal bank.");
        }
        QuizSession session = null;
        if (!isBlank(sessionId)) {
            session = requireOwnSession(studentId, sessionId);
            if (session.isFinished()) throw new InvalidInputException("Quiz " + session.getSessionId() + " is already finished.");
            if (session.isExam() && isPastDeadline(session)) {
                session.finish(LocalDateTime.now().withNano(0).toString());
                store.saveSessions(manager);
                throw new InvalidInputException("Time is up - the exam has been submitted automatically.");
            }
            if (alreadyAnswered(session, q.getQuestionId())) {
                throw new InvalidInputException("You already answered " + q.getQuestionId() + " in this quiz.");
            }
            if (session.isExam() && !session.containsQuestion(q.getQuestionId())) {
                throw new InvalidInputException(q.getQuestionId() + " is not part of this exam.");
            }
            if (!session.isExam() && !session.containsQuestion(q.getQuestionId())) session.addQuestionId(q.getQuestionId());
        }
        boolean correct = q.evaluateAnswer(answer);   // polymorphism: MCQ, true/false and short answer mark differently
        double earned = correct ? q.getPoints() : 0;
        QuizAttempt attempt = new QuizAttempt(manager.nextAttemptId(), studentId.trim().toUpperCase(),
                q.getQuestionId(), answer.trim(), correct, earned, q.getPoints(), q.getCourseCode(), q.getTopic(),
                q.getDifficulty(), confidence, LocalDate.now().toString());
        if (session != null) attempt.setSessionId(session.getSessionId());
        manager.recordAttempt(attempt);
        store.saveAttempts(manager);
        if (session != null) {
            session.recordAnswer(correct, earned, q.getPoints());
            if (session.getAnswered() >= session.getPlannedCount()) session.finish(LocalDateTime.now().withNano(0).toString());
            store.saveSessions(manager);
        }
        return new AnswerResult(attempt.getAttemptId(), correct, earned, q.getPoints(),
                q.getCorrectAnswerDisplay(), attempt.getInsight(), q.getExplanation());
    }

    // ============================================================ quiz sessions & exam simulator

    /**
     * Starts a quiz. PRACTICE is adaptive (questions chosen one at a time). EXAM (AI Exam Simulator)
     * fixes a balanced set of questions up front and sets a time limit; results are shown at the end.
     */
    public synchronized QuizSession startQuiz(String studentId, String courseCode, String topic, int count,
                                              String mode, int minutes)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            DuplicateRecordException, StorageFullException, IOException {
        requireStudent(studentId);
        requireText(courseCode, "Course code");
        String kind = isBlank(mode) ? QuizSession.PRACTICE : mode.trim().toUpperCase();
        if (!kind.equals(QuizSession.PRACTICE) && !kind.equals(QuizSession.EXAM)) {
            throw new InvalidInputException("Mode must be PRACTICE or EXAM.");
        }
        if (count < 1 || count > QuizSession.MAX_QUESTIONS) {
            throw new InvalidInputException("Number of questions must be between 1 and " + QuizSession.MAX_QUESTIONS + ".");
        }
        Question[] pool = questionsFor(studentId, courseCode, topic);
        if (pool.length == 0) {
            throw new InvalidInputException("No questions found for " + courseCode.trim().toUpperCase()
                    + (isBlank(topic) ? "" : " / " + topic.trim()) + ". Add some or use the AI quiz generator.");
        }
        int planned = Math.min(count, pool.length);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        String deadline = "";
        if (kind.equals(QuizSession.EXAM)) {
            if (minutes < 1 || minutes > 300) throw new InvalidInputException("Exam time must be between 1 and 300 minutes.");
            deadline = now.plusMinutes(minutes).toString();
        }
        QuizSession session;
        try {
            session = new QuizSession(manager.nextSessionId(), studentId, kind, courseCode, topic, now.toString(), deadline, planned);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        if (session.isExam()) {
            Question[] chosen = examQuestions(pool, planned);
            for (Question q : chosen) session.addQuestionId(q.getQuestionId());
        }
        manager.addSession(session);
        store.saveSessions(manager);
        return session;
    }

    /** Mixes difficulties like a real paper: shuffles, then takes EASY, MEDIUM, HARD in turn. */
    private static Question[] examQuestions(Question[] pool, int planned) {
        Question[] shuffled = new Question[pool.length];
        for (int i = 0; i < pool.length; i++) shuffled[i] = pool[i];
        java.util.Random random = new java.util.Random();
        for (int i = shuffled.length - 1; i > 0; i--) {          // Fisher-Yates shuffle
            int j = random.nextInt(i + 1);
            Question temp = shuffled[i];
            shuffled[i] = shuffled[j];
            shuffled[j] = temp;
        }
        Question[] chosen = new Question[planned];
        boolean[] used = new boolean[shuffled.length];
        int count = 0;
        int level = 0;
        while (count < planned) {
            int pick = -1;
            for (int i = 0; i < shuffled.length && pick < 0; i++) {
                if (!used[i] && shuffled[i].getDifficultyLevel() == level) pick = i;
            }
            if (pick < 0) {
                for (int i = 0; i < shuffled.length && pick < 0; i++) if (!used[i]) pick = i;
            }
            used[pick] = true;
            chosen[count++] = shuffled[pick];
            level = (level + 1) % 3;
        }
        // Order the paper from easiest to hardest (insertion sort).
        for (int i = 1; i < chosen.length; i++) {
            Question key = chosen[i];
            int j = i - 1;
            while (j >= 0 && chosen[j].getDifficultyLevel() > key.getDifficultyLevel()) {
                chosen[j + 1] = chosen[j];
                j--;
            }
            chosen[j + 1] = key;
        }
        return chosen;
    }

    /**
     * Next question inside a quiz session: the next unanswered exam question, or an adaptive pick
     * for practice. Returns null when the quiz is finished.
     */
    public synchronized Question nextInSession(String studentId, String sessionId)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        QuizSession session = requireOwnSession(studentId, sessionId);
        if (session.isExam() && !session.isFinished() && isPastDeadline(session)) {
            session.finish(LocalDateTime.now().withNano(0).toString());
            store.saveSessions(manager);
        }
        if (session.isFinished() || session.getAnswered() >= session.getPlannedCount()) return null;
        if (session.isExam()) {
            for (String id : session.getQuestionIds()) {
                if (!alreadyAnswered(session, id)) {
                    try {
                        return manager.findQuestion(id);
                    } catch (RecordNotFoundException deleted) {
                        // skip a question that was deleted after the exam started
                    }
                }
            }
            return null;
        }
        QuizAttempt[] answered = manager.attemptsForSession(session.getSessionId());
        String lastId = answered.length == 0 ? "" : answered[answered.length - 1].getQuestionId();
        boolean lastCorrect = answered.length > 0 && answered[answered.length - 1].isCorrect();
        return nextQuestion(studentId, session.getCourseCode(), session.getTopic(), session.getQuestionIds(), lastId, lastCorrect);
    }

    /** Ends a quiz early (or confirms it is finished) and returns its final state. */
    public synchronized QuizSession finishQuiz(String studentId, String sessionId)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        QuizSession session = requireOwnSession(studentId, sessionId);
        if (!session.isFinished()) {
            session.finish(LocalDateTime.now().withNano(0).toString());
            store.saveSessions(manager);
        }
        return session;
    }

    /** Quiz history, newest first. */
    public synchronized QuizSession[] quizHistory(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        return manager.sessionsForStudent(studentId);
    }

    public synchronized QuizSession getSession(String studentId, String sessionId)
            throws RecordNotFoundException, PermissionDeniedException {
        return requireOwnSession(studentId, sessionId);
    }

    /** Answers given in one quiz (results are part of quiz history). */
    public synchronized QuizAttempt[] sessionAttempts(String studentId, String sessionId)
            throws RecordNotFoundException, PermissionDeniedException {
        QuizSession session = requireOwnSession(studentId, sessionId);
        return manager.attemptsForSession(session.getSessionId());
    }

    /** Seconds left in an exam (0 when over, -1 for practice). */
    public static long secondsLeft(QuizSession session) {
        if (!session.isExam()) return -1;
        if (session.isFinished()) return 0;
        long left = java.time.Duration.between(LocalDateTime.now(), LocalDateTime.parse(session.getDeadline())).getSeconds();
        return Math.max(0, left);
    }

    private QuizSession requireOwnSession(String studentId, String sessionId)
            throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        QuizSession session = manager.findSession(sessionId);
        if (!session.getStudentId().equalsIgnoreCase(studentId.trim())) {
            throw new PermissionDeniedException("That quiz belongs to another student.");
        }
        return session;
    }

    private boolean alreadyAnswered(QuizSession session, String questionId) {
        for (QuizAttempt a : manager.attemptsForSession(session.getSessionId())) {
            if (a.getQuestionId().equalsIgnoreCase(questionId)) return true;
        }
        return false;
    }

    private static boolean isPastDeadline(QuizSession session) {
        return !session.getDeadline().isEmpty() && LocalDateTime.now().isAfter(LocalDateTime.parse(session.getDeadline()));
    }

    // ============================================================ My Notes (lecture notes)

    public synchronized LectureNote addNote(String userId, String courseCode, String title, String content)
            throws RecordNotFoundException, InvalidInputException, DuplicateRecordException, StorageFullException, IOException {
        manager.findUser(userId);
        LectureNote note;
        try {
            note = new LectureNote(manager.nextNoteId(), userId, courseCode, title, LocalDate.now().toString(), content);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        manager.addNote(note);
        store.saveNotes(manager);
        return note;
    }

    public synchronized LectureNote[] myNotes(String userId) throws RecordNotFoundException {
        manager.findUser(userId);
        return manager.notesForOwner(userId);
    }

    public synchronized LectureNote getNote(String userId, String noteId) throws RecordNotFoundException, PermissionDeniedException {
        manager.findUser(userId);
        LectureNote note = manager.findNote(noteId);
        if (!note.getOwnerId().equalsIgnoreCase(userId.trim())) throw new PermissionDeniedException("That note belongs to another user.");
        return note;
    }

    /** Deletes a note. Questions generated from it are kept (they still work without the note). */
    public synchronized void deleteNote(String userId, String noteId)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        getNote(userId, noteId);
        manager.deleteNote(noteId);
        store.saveNotes(manager);
    }

    /** Generates practice questions from a saved note; each draft remembers its source section. */
    public GeneratedQuiz generateFromNote(String userId, String noteId, String topic, String difficulty, String type, int count)
            throws AIServiceException, RecordNotFoundException, PermissionDeniedException, InvalidInputException {
        LectureNote note = getNote(userId, noteId);
        try {
            GeneratedQuiz quiz = tutor.generateFromSections(note.getCourseCode(), isBlank(topic) ? note.getTitle() : topic,
                    note.getSections(), difficulty, type, count);
            quiz.linkToNote(note.getNoteId());
            return quiz;
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
    }

    /**
     * Lecture Coverage Indicator for a saved note: how many saved questions (visible to this user)
     * come from each section. Returns one count per section (S1 = index 0).
     */
    public synchronized int[] noteCoverage(String userId, String noteId) throws RecordNotFoundException, PermissionDeniedException {
        LectureNote note = getNote(userId, noteId);
        int[] perSection = new int[note.getSections().length];
        Question[] visible = manager.questionsVisibleTo(userId, "");
        for (Question q : visible) {
            if (!q.getNoteId().equalsIgnoreCase(note.getNoteId()) || q.getSourceRef().length() < 2) continue;
            try {
                int section = Integer.parseInt(q.getSourceRef().substring(1)) - 1;
                if (section >= 0 && section < perSection.length) perSection[section]++;
            } catch (NumberFormatException badRef) {
                // ignore questions without a valid section label
            }
        }
        return perSection;
    }

    // ============================================================ misconceptions, timeline, achievements

    public synchronized MistakePattern[] mistakePatterns(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        return Analytics.mistakePatterns(manager.attemptsForStudent(studentId));
    }

    /** Misconception Detector: AI analysis of mistake patterns, with a rule-based fallback. */
    public AIResult detectMisconceptions(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        MistakePattern[] patterns;
        StringBuilder summary = new StringBuilder();
        synchronized (this) {
            patterns = mistakePatterns(studentId);
            for (MistakePattern p : patterns) {
                String prompt;
                String correct;
                try {
                    Question q = manager.findQuestion(p.getQuestionId());
                    prompt = q.getPrompt();
                    correct = q.getCorrectAnswerDisplay();
                } catch (RecordNotFoundException deleted) {
                    prompt = "(deleted question)";
                    correct = "?";
                }
                summary.append("- [").append(p.getCourseCode()).append(" / ").append(p.getTopic()).append("] ").append(prompt)
                        .append(" | wrong ").append(p.getWrongCount()).append(" time(s), most common wrong answer '")
                        .append(p.getCommonWrongAnswer()).append("', correct: ").append(correct)
                        .append(p.getConfidentWrong() > 0 ? ", was very confident" : "")
                        .append(p.isFixed() ? ", now answered correctly" : "").append('\n');
            }
        }
        if (patterns.length == 0) {
            return new AIResult("No recurring or confident mistakes found yet. Keep practising!", false,
                    "Not enough mistakes to analyse.");
        }
        StringBuilder fallback = new StringBuilder("Mistake patterns (built-in analysis):\n");
        for (int i = 0; i < patterns.length && i < 5; i++) {
            MistakePattern p = patterns[i];
            fallback.append(i + 1).append(". ").append(p.getCourseCode()).append(" - ").append(p.getTopic())
                    .append(" (").append(p.getQuestionId()).append("): ").append(p.getDiagnosis())
                    .append(", wrong ").append(p.getWrongCount()).append("x")
                    .append(p.isFixed() ? " - fixed now, well done!" : " - review this concept, then retry the question.")
                    .append('\n');
        }
        try {
            return new AIResult(tutor.analyseMisconceptions(summary.toString()), true, "");
        } catch (AIServiceException offline) {
            return new AIResult(fallback.toString(), false, offline.getMessage());
        }
    }

    /** Learning timeline / performance trend, newest day first. */
    public synchronized TimelineDay[] timeline(String studentId, int days) throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        return Analytics.timeline(manager.attemptsForStudent(studentId), manager.logsForStudent(studentId),
                manager.sessionsForStudent(studentId), days);
    }

    /** Learning milestones, calculated from saved progress. */
    public synchronized Achievement[] achievements(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        QuizAttempt[] attempts = manager.attemptsForStudent(studentId);
        StudyLog[] logs = manager.logsForStudent(studentId);
        QuizSession[] sessions = manager.sessionsForStudent(studentId);
        TopicStat[] map = Analytics.knowledgeMap(attempts);
        int finished = 0;
        for (QuizSession s : sessions) if (s.isFinished()) finished++;
        int longest = Analytics.longestStreak(attempts, logs);
        int bestImprovement = 0;
        for (TopicStat t : map) bestImprovement = Math.max(bestImprovement, (int) Math.round(t.getImprovement()));
        return new Achievement[]{
            new Achievement("FIRST_STEP", "First Step", "Answer your first question", attempts.length, 1),
            new Achievement("PRACTICE_50", "Practice Makes Progress", "Answer 50 questions", attempts.length, 50),
            new Achievement("QUIZ_FINISHER", "Quiz Finisher", "Complete 5 quizzes", finished, 5),
            new Achievement("TOPIC_MASTER", "Topic Master", "Master a topic (85%+ over 3+ answers)", Analytics.masteredCount(map), 1),
            new Achievement("IMPROVER", "Big Improver", "Raise a topic's accuracy by 20 points (before vs now)", bestImprovement, 20),
            new Achievement("MISCONCEPTION_FIXED", "Misconception Fixed",
                    "Get right a question you once got wrong while very confident", Analytics.fixedAMisconception(attempts) ? 1 : 0, 1),
            new Achievement("STREAK_3", "On a Roll", "Study 3 days in a row", longest, 3),
            new Achievement("STREAK_7", "One-Week Habit", "Study 7 days in a row", longest, 7),
            new Achievement("STREAK_30", "Unstoppable", "Study 30 days in a row", longest, 30),
            new Achievement("FOCUSED_300", "Deep Focus", "Log 300 study minutes", Analytics.totalMinutes(logs), 300),
            new Achievement("SPARK_STARTER", "Spark Starter", "Add your first Study Sparks friend", social.friendCount(studentId), 1),
            new Achievement("SPARK_7", "Keep the Spark Alive", "Reach a 7-day shared streak with a friend",
                    social.bestSharedStreak(studentId), 7),
            new Achievement("HELPER", "Helpful Explainer", "Have a forum answer marked helpful", socialRecords.helpfulAnswers(studentId), 1)
        };
    }

    /** One clear action for the dashboard (AI Learning Coach "Recommended next step"). */
    private String[] nextStep(TopicStat[] map, MistakePattern[] patterns, QuizAttempt[] attempts, Course[] courses,
                              String[] examCountdowns) {
        if (attempts.length == 0) {
            String course = courses.length > 0 ? courses[0].getCourseCode() : "";
            return new String[]{course.isEmpty() ? "Add a course, then take your first adaptive quiz."
                    : "Take your first adaptive quiz in " + course + ".", course, ""};
        }
        TopicStat[] weak = Analytics.weakTopics(map);
        if (weak.length > 0) {
            return new String[]{"Practise 5 " + weak[0].getTopic() + " questions (" + weak[0].getCourseCode() + ") - "
                    + String.format("%.0f%%", weak[0].getAccuracy()) + " so far.", weak[0].getCourseCode(), weak[0].getTopic()};
        }
        for (MistakePattern p : patterns) {
            if (!p.isFixed()) {
                return new String[]{"Retry question " + p.getQuestionId() + " (" + p.getTopic() + ") - you keep missing it.",
                        p.getCourseCode(), p.getTopic()};
            }
        }
        if (examCountdowns.length > 0) {
            return new String[]{"Exam coming up: try the exam simulator. " + examCountdowns[0], "", ""};
        }
        TopicStat best = map[map.length - 1];
        return new String[]{"Challenge yourself with HARD questions in " + best.getTopic() + ".", best.getCourseCode(), best.getTopic()};
    }

    /** Recent wrong answers (newest first) - the student's mistake notebook. */
    public synchronized QuizAttempt[] mistakes(String studentId, int limit)
            throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        QuizAttempt[] all = manager.attemptsForStudent(studentId);
        QuizAttempt[] found = new QuizAttempt[Math.min(Math.max(limit, 0), all.length)];
        int count = 0;
        for (int i = all.length - 1; i >= 0 && count < found.length; i--) {
            if (!all[i].isCorrect()) found[count++] = all[i];
        }
        QuizAttempt[] result = new QuizAttempt[count];
        for (int i = 0; i < count; i++) result[i] = found[i];
        return result;
    }

    // ============================================================ study logs

    public synchronized StudyLog logStudy(String studentId, String courseCode, String topic, int minutes, int focus)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException,
            DuplicateRecordException, StorageFullException, IOException {
        requireStudent(studentId);
        requireText(courseCode, "Course code");
        requireText(topic, "Topic");
        StudyLog log;
        try {
            log = new StudyLog(manager.nextLogId(), studentId.trim().toUpperCase(), courseCode.trim().toUpperCase(),
                    topic.trim(), minutes, focus, LocalDate.now().toString());
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
        manager.addStudyLog(log);
        store.saveStudyLogs(manager);
        return log;
    }

    public synchronized StudyLog[] studyLogs(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        return manager.logsForStudent(studentId);
    }

    // ============================================================ analytics

    public synchronized TopicStat[] knowledgeMap(String studentId)
            throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        return Analytics.knowledgeMap(manager.attemptsForStudent(studentId));
    }

    public synchronized StudentDashboard dashboard(String studentId)
            throws RecordNotFoundException, PermissionDeniedException {
        requireStudent(studentId);
        QuizAttempt[] attempts = manager.attemptsForStudent(studentId);
        StudyLog[] logs = manager.logsForStudent(studentId);
        LocalDate today = LocalDate.now();
        StudentDashboard d = new StudentDashboard();
        d.attempts = attempts.length;
        for (QuizAttempt a : attempts) if (a.isCorrect()) d.correct++;
        try {
            d.averageScore = manager.calculateStudentAverage(studentId);
        } catch (InvalidInputException impossible) {
            d.averageScore = 0;
        }
        d.experience = Analytics.experience(attempts, logs);
        d.level = Analytics.level(d.experience);
        d.levelTitle = Analytics.levelTitle(d.experience);
        d.xpToNextLevel = Analytics.xpToNextLevel(d.experience);
        d.streakDays = Analytics.streak(attempts, logs, today);
        d.activeToday = Analytics.activeOn(attempts, logs, today.toString());
        d.studyMinutes = Analytics.totalMinutes(logs);
        d.averageFocus = Analytics.averageFocus(logs);
        d.strongUnderstanding = Analytics.countInsight(attempts, "Strong understanding");
        d.possibleGuessing = Analytics.countInsight(attempts, "Possible guessing");
        d.possibleMisconception = Analytics.countInsight(attempts, "Possible misconception");
        d.knowledgeGap = Analytics.countInsight(attempts, "Knowledge gap");
        d.knowledgeMap = Analytics.knowledgeMap(attempts);
        d.weakTopics = Analytics.weakTopics(d.knowledgeMap);
        Course[] courses = manager.coursesForStudent(studentId);
        int withExam = 0;
        for (Course c : courses) if (!c.getExamDate().isEmpty()) withExam++;
        d.examCountdowns = new String[withExam];
        int next = 0;
        for (Course c : courses) {
            if (c.getExamDate().isEmpty()) continue;
            long days = ChronoUnit.DAYS.between(today, LocalDate.parse(c.getExamDate()));
            String when = days > 1 ? "in " + days + " days" : days == 1 ? "TOMORROW" : days == 0 ? "TODAY" : "is over";
            d.examCountdowns[next++] = c.getCourseCode() + " exam " + when + " (" + c.getExamDate() + ")";
        }
        QuizSession[] sessions = manager.sessionsForStudent(studentId);
        for (QuizSession s : sessions) if (s.isFinished()) d.quizzesCompleted++;
        d.longestStreak = Analytics.longestStreak(attempts, logs);
        d.helpfulPoints = socialRecords.helpfulPoints(studentId);
        d.experience += d.helpfulPoints;   // Question Bounty points also count as XP
        d.level = Analytics.level(d.experience);
        d.levelTitle = Analytics.levelTitle(d.experience);
        d.xpToNextLevel = Analytics.xpToNextLevel(d.experience);
        MistakePattern[] patterns = Analytics.mistakePatterns(attempts);
        d.recurringMistakes = patterns.length;
        d.friendCount = social.friendCount(studentId);
        d.bestSharedStreak = social.bestSharedStreak(studentId);
        Achievement[] badges = achievements(studentId);
        d.achievementsTotal = badges.length;
        for (Achievement a : badges) if (a.isUnlocked()) d.achievementsUnlocked++;
        String[] step = nextStep(d.knowledgeMap, patterns, attempts, courses, d.examCountdowns);
        d.nextStep = step[0];
        d.nextStepCourse = step[1];
        d.nextStepTopic = step[2];
        return d;
    }

    // ============================================================ AI features

    /** AI explanation of a mistake; falls back to the stored explanation when the AI is offline. */
    public AIResult explainMistake(String studentId, String questionId, String answer, int confidence)
            throws RecordNotFoundException, PermissionDeniedException, InvalidInputException {
        Question q;
        synchronized (this) {
            requireStudent(studentId);
            requireText(answer, "Answer");
            q = manager.findQuestion(questionId);
        }
        try {
            return new AIResult(tutor.explainMistake(q, answer.trim(), confidence), true, "");
        } catch (AIServiceException offline) {
            String fallback = "Correct answer: " + q.getCorrectAnswerDisplay()
                    + (q.getExplanation().isEmpty() ? "" : "\nWhy: " + q.getExplanation())
                    + "\nTip: review the topic '" + q.getTopic() + "' in your lecture notes and try a similar question.";
            return new AIResult(fallback, false, offline.getMessage());
        }
    }

    /** AI study recommendations; falls back to rule-based advice from the knowledge map. */
    public AIResult recommendTopics(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        Student student;
        TopicStat[] map;
        Course[] courses;
        synchronized (this) {
            student = requireStudent(studentId);
            map = Analytics.knowledgeMap(manager.attemptsForStudent(studentId));
            courses = manager.coursesForStudent(studentId);
        }
        String fallback = ruleBasedRecommendation(map, courses);
        if (map.length == 0) {
            return new AIResult(fallback, false, "Answer a few quiz questions first so recommendations can be personalised.");
        }
        StringBuilder summary = new StringBuilder();
        for (TopicStat stat : map) summary.append("- ").append(stat.summary()).append('\n');
        try {
            String profile = student.getProgramme() + ", Year " + student.getYear() + " Semester " + student.getSemester();
            return new AIResult(tutor.recommendTopics(profile, summary.toString()), true, "");
        } catch (AIServiceException offline) {
            return new AIResult(fallback, false, offline.getMessage());
        }
    }

    public static final int MAX_COACH_QUESTION = 280;

    /**
     * Coach chat: answers a student's study question using their own results (weak topics and recent
     * mistakes). Falls back to rule-based advice from the same data when the AI is offline.
     */
    public AIResult askCoach(String studentId, String question)
            throws InvalidInputException, RecordNotFoundException, PermissionDeniedException {
        requireText(question, "Question");
        String asked = question.trim();
        if (asked.length() > MAX_COACH_QUESTION) {
            throw new InvalidInputException("Keep your question under " + MAX_COACH_QUESTION + " characters.");
        }
        TopicStat[] map;
        MistakePattern[] patterns;
        String[] step;
        StringBuilder mistakes = new StringBuilder();
        synchronized (this) {
            requireStudent(studentId);
            QuizAttempt[] attempts = manager.attemptsForStudent(studentId);
            map = Analytics.knowledgeMap(attempts);
            patterns = Analytics.mistakePatterns(attempts);
            Course[] courses = manager.coursesForStudent(studentId);
            step = nextStep(map, patterns, attempts, courses, new String[0]);
            int listed = 0;
            for (int i = attempts.length - 1; i >= 0 && listed < 5; i--) {
                if (attempts[i].isCorrect()) continue;
                try {
                    Question q = manager.findQuestion(attempts[i].getQuestionId());
                    mistakes.append("- ").append(q.getTopic()).append(": \"").append(shorten(q.getPrompt(), 120))
                            .append("\" answered ").append(attempts[i].getSubmittedAnswer())
                            .append(", correct ").append(q.getCorrectAnswerDisplay()).append('\n');
                    listed++;
                } catch (RecordNotFoundException deleted) {
                    // the question was removed from the bank; skip it
                }
            }
        }
        StringBuilder summary = new StringBuilder();
        for (TopicStat stat : map) summary.append("- ").append(stat.summary()).append('\n');
        String fallback = coachFallback(asked.toLowerCase(), map, patterns, step);
        try {
            return new AIResult(tutor.coachReply(asked, summary.toString(), mistakes.toString()), true, "");
        } catch (AIServiceException offline) {
            return new AIResult(fallback, false, offline.getMessage());
        }
    }

    /** Built-in coach answers, based on the student's own knowledge map and mistake patterns. */
    private static String coachFallback(String q, TopicStat[] map, MistakePattern[] patterns, String[] step) {
        if (map.length == 0) {
            return "Answer a few quiz questions first, then I can point to your own mistakes and weak topics. "
                    + "Start from Play and pick any topic.";
        }
        for (TopicStat stat : map) {
            if (!stat.getTopic().isEmpty() && q.contains(stat.getTopic().toLowerCase())) {
                return String.format("%s (%s): %.0f%% correct over %d answers - %s. ", stat.getTopic(), stat.getCourseCode(),
                        stat.getAccuracy(), stat.getAttempts(), stat.getStatus().toLowerCase())
                        + (stat.getAccuracy() < 70
                        ? "Practise 5 more " + stat.getTopic() + " questions and read the explanation after each miss."
                        : "Try HARD questions in " + stat.getTopic() + " to keep improving.");
            }
        }
        if (q.contains("mistak") || q.contains("wrong") || q.contains("miss") || q.contains("review")) {
            for (MistakePattern p : patterns) {
                if (p.isFixed()) continue;
                return p.getTopic() + ": " + p.getDiagnosis()
                        + (p.getCommonWrongAnswer().isEmpty() ? "" : " Your most common wrong answer is \""
                        + p.getCommonWrongAnswer().toUpperCase() + "\".")
                        + " Retry question " + p.getQuestionId() + " and explain the correct answer in your own words.";
            }
            return "You have no repeated mistakes right now. Review the explanation of your last wrong answer in My Progress.";
        }
        if (q.contains("plan") || q.contains("next") || q.contains("goal") || q.contains("study")) {
            return "Next step: " + step[0] + " Then write one rule you learned in your learning journal.";
        }
        TopicStat weakest = map[0];
        for (TopicStat stat : map) if (stat.getAccuracy() < weakest.getAccuracy()) weakest = stat;
        return "I can review a mistake, make a study plan, or explain a topic from your results. Your weakest topic is "
                + weakest.getTopic() + String.format(" (%.0f%% correct).", weakest.getAccuracy());
    }

    /** Asks the AI for draft practice questions. Throws AIServiceException so callers show the fallback. */
    public GeneratedQuiz generateQuiz(String userId, String courseCode, String topic, String notes,
                                      String difficulty, String type, int count)
            throws AIServiceException, RecordNotFoundException, InvalidInputException {
        synchronized (this) {
            manager.findUser(userId);
        }
        requireText(courseCode, "Course code");
        try {
            return tutor.generateQuiz(courseCode.trim().toUpperCase(), topic, notes, difficulty, type, count);
        } catch (IllegalArgumentException invalid) {
            throw new InvalidInputException(invalid.getMessage());
        }
    }

    /** Saves the remaining drafts of a generated quiz; returns how many were saved. */
    public synchronized int saveGeneratedQuiz(String userId, GeneratedQuiz quiz)
            throws RecordNotFoundException, InvalidInputException, DuplicateRecordException,
            StorageFullException, IOException {
        Question[] drafts = quiz.getDrafts();
        for (Question draft : drafts) {
            draft.setAiGenerated(true);
            addQuestion(userId, draft);
        }
        return drafts.length;
    }

    private static String ruleBasedRecommendation(TopicStat[] map, Course[] courses) {
        StringBuilder text = new StringBuilder("Suggested next steps (built-in advice):\n");
        int shown = 0;
        for (TopicStat stat : map) {   // map is sorted weakest first
            if (shown == 3 || stat.getStatus().equals(TopicStat.MASTERED)) break;
            shown++;
            text.append(shown).append(". ").append(stat.getCourseCode()).append(" - ").append(stat.getTopic())
                    .append(String.format(" (%.0f%%): ", stat.getAccuracy()));
            if (stat.getMisconceptions() > 0) text.append("you were confident but wrong - re-read the definition and redo the examples.\n");
            else if (stat.getGuesses() > 0) text.append("some correct answers were guesses - explain the idea aloud, then retry.\n");
            else text.append("do a 15-minute review, then an adaptive quiz on this topic.\n");
        }
        if (shown == 0) {
            if (map.length > 0) text.append("Great work - every topic you tried is mastered. Try HARD questions or a new topic.\n");
            else if (courses.length > 0) text.append("Start with an adaptive quiz for ").append(courses[0].getCourseCode()).append(".\n");
            else text.append("Add your courses under My Courses, then take your first quiz.\n");
        }
        return text.toString();
    }

    // ============================================================ reports

    /** Builds the Student Level & Performance Report and saves it to report.txt. */
    public synchronized String[] studentReport(String studentId)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        Student s = requireStudent(studentId);
        StudentDashboard d = dashboard(studentId);
        StringBuilder r = new StringBuilder();
        r.append("SmartQuiz - UM Learning Hub | Student Level & Performance Report\n");
        r.append("Generated: ").append(LocalDateTime.now().withNano(0)).append("\n\n");
        r.append("Student   : ").append(s.getName()).append(" (").append(s.getUserId()).append(")\n");
        r.append("Matric    : ").append(s.getMatricNumber()).append('\n');
        r.append("Faculty   : ").append(s.getFaculty()).append('\n');
        r.append("Programme : ").append(s.getProgramme()).append(", Year ").append(s.getYear())
                .append(" Semester ").append(s.getSemester()).append("\n\n");
        r.append(String.format("Level %d - %s (%d XP, %d XP to next level)\n", d.level, d.levelTitle,
                d.experience, d.xpToNextLevel));
        r.append(String.format("Daily streak: %d day(s)%s\n", d.streakDays, d.activeToday ? "" : " - study today to keep it!"));
        r.append(String.format("Questions answered: %d, correct: %d (%.1f%%), score: %.1f%%\n",
                d.attempts, d.correct, d.accuracy(), d.averageScore));
        r.append(String.format("Study time: %d minutes, average focus %.0f/100\n\n", d.studyMinutes, d.averageFocus));
        r.append("Confidence insights:\n");
        r.append("  Strong understanding  : ").append(d.strongUnderstanding).append('\n');
        r.append("  Possible guessing     : ").append(d.possibleGuessing).append('\n');
        r.append("  Possible misconception: ").append(d.possibleMisconception).append('\n');
        r.append("  Knowledge gap         : ").append(d.knowledgeGap).append("\n\n");
        r.append("Knowledge map (weakest first):\n");
        if (d.knowledgeMap.length == 0) r.append("  No quiz attempts yet.\n");
        for (TopicStat stat : d.knowledgeMap) r.append("  ").append(stat.summary()).append('\n');
        r.append("\nMy courses:\n");
        Course[] courses = manager.coursesForStudent(studentId);
        if (courses.length == 0) r.append("  None added yet.\n");
        for (Course c : courses) r.append("  ").append(c).append('\n');
        for (String line : d.examCountdowns) r.append("  * ").append(line).append('\n');

        r.append("\nQuiz history (latest 10):\n");
        QuizSession[] history = manager.sessionsForStudent(studentId);
        if (history.length == 0) r.append("  No quizzes yet.\n");
        for (int i = 0; i < history.length && i < 10; i++) {
            QuizSession q = history[i];
            r.append(String.format("  %s %-8s %s%s: %d/%d answered, %d correct, %.0f%% %s\n", q.getSessionId(), q.getMode(),
                    q.getCourseCode(), q.getTopic().isEmpty() ? "" : " / " + q.getTopic(), q.getAnswered(), q.getPlannedCount(),
                    q.getCorrect(), q.getScorePercent(), q.isFinished() ? "(finished " + q.getDate() + ")" : "(in progress)"));
        }
        r.append("\nRecurring mistakes / possible misconceptions:\n");
        MistakePattern[] patterns = Analytics.mistakePatterns(manager.attemptsForStudent(studentId));
        if (patterns.length == 0) r.append("  None detected.\n");
        for (int i = 0; i < patterns.length && i < 5; i++) {
            MistakePattern p = patterns[i];
            r.append(String.format("  %s %s/%s: wrong %dx, %s%s\n", p.getQuestionId(), p.getCourseCode(), p.getTopic(),
                    p.getWrongCount(), p.getDiagnosis(), p.isFixed() ? " (now fixed)" : ""));
        }
        r.append(String.format("\nLongest streak: %d day(s) | Quizzes completed: %d | Study Sparks friends: %d, best shared streak %d day(s)\n",
                d.longestStreak, d.quizzesCompleted, d.friendCount, d.bestSharedStreak));
        r.append(String.format("Forum helpful points: %d | Achievements: %d/%d unlocked\n", d.helpfulPoints,
                d.achievementsUnlocked, d.achievementsTotal));
        for (Achievement a : achievements(studentId)) if (a.isUnlocked()) r.append("  * ").append(a.getTitle()).append('\n');
        r.append("\nRecommended next step: ").append(d.nextStep).append('\n');
        r.append('\n').append(ruleBasedRecommendation(d.knowledgeMap, courses));
        Path path = store.writeReport("report.txt", r.toString());
        return new String[]{r.toString(), path.toString()};
    }

    /** Class report for instructors: hardest questions and students who may need help. Saved to class_report.txt. */
    public synchronized String[] instructorReport(String instructorId)
            throws RecordNotFoundException, PermissionDeniedException, IOException {
        User user = manager.findUser(instructorId);
        if (!(user instanceof Instructor)) throw new PermissionDeniedException("Only instructors can view the class report.");
        StringBuilder r = new StringBuilder();
        r.append("SmartQuiz - UM Learning Hub | Class Report\n");
        r.append("Generated: ").append(LocalDateTime.now().withNano(0)).append(" by ").append(user.getName()).append("\n\n");

        // Wrong-answer rate per shared question.
        Question[] questions = manager.questionsVisibleTo(instructorId, "");
        int[] tries = new int[questions.length];
        int[] wrong = new int[questions.length];
        QuizAttempt[] all = manager.getAttempts();
        for (int i = 0; i < manager.getAttemptCount(); i++) {
            for (int q = 0; q < questions.length; q++) {
                if (questions[q].getQuestionId().equalsIgnoreCase(all[i].getQuestionId())) {
                    tries[q]++;
                    if (!all[i].isCorrect()) wrong[q]++;
                    break;
                }
            }
        }
        r.append("Questions most often answered wrongly:\n");
        int listed = 0;
        boolean[] used = new boolean[questions.length];
        while (listed < 10) {   // repeatedly pick the highest wrong rate not yet listed
            int best = -1;
            for (int q = 0; q < questions.length; q++) {
                if (used[q] || tries[q] == 0) continue;
                if (best < 0 || wrong[q] * tries[best] > wrong[best] * tries[q]) best = q;
            }
            if (best < 0) break;
            used[best] = true;
            listed++;
            r.append(String.format("  %s %s/%s: %d of %d wrong (%.0f%%) - %s\n", questions[best].getQuestionId(),
                    questions[best].getCourseCode(), questions[best].getTopic(), wrong[best], tries[best],
                    wrong[best] * 100.0 / tries[best], shorten(questions[best].getPrompt(), 60)));
        }
        if (listed == 0) r.append("  No attempts yet.\n");

        r.append("\nStudents:\n");
        Student[] students = manager.getStudents();
        LocalDate today = LocalDate.now();
        int atRisk = 0;
        for (Student s : students) {
            QuizAttempt[] attempts = manager.attemptsForStudent(s.getUserId());
            StudyLog[] logs = manager.logsForStudent(s.getUserId());
            int correct = 0;
            for (QuizAttempt a : attempts) if (a.isCorrect()) correct++;
            double accuracy = attempts.length == 0 ? 0 : correct * 100.0 / attempts.length;
            boolean recent = false;
            for (int day = 0; day < 7 && !recent; day++) {
                recent = Analytics.activeOn(attempts, logs, today.minusDays(day).toString());
            }
            boolean risk = !recent || (attempts.length >= 5 && accuracy < 50);
            if (risk) atRisk++;
            r.append(String.format("  %-9s %-22s answered %3d, accuracy %5.1f%%, streak %d%s\n", s.getUserId(),
                    shorten(s.getName(), 22), attempts.length, accuracy, Analytics.streak(attempts, logs, today),
                    risk ? "  <- may need help" : ""));
        }
        r.append("\nStudents who may need help (inactive 7 days or accuracy under 50%): ").append(atRisk).append('\n');
        Path path = store.writeReport("class_report.txt", r.toString());
        return new String[]{r.toString(), path.toString()};
    }

    // ============================================================ helpers

    private Student requireStudent(String studentId) throws RecordNotFoundException, PermissionDeniedException {
        User user = manager.findUser(studentId);
        if (!(user instanceof Student)) throw new PermissionDeniedException("This action is for student accounts only.");
        return (Student) user;
    }

    private static void requireText(String value, String label) throws InvalidInputException {
        if (isBlank(value)) throw new InvalidInputException(label + " cannot be blank.");
    }

    private static boolean isBlank(String value) { return value == null || value.trim().isEmpty(); }

    private static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 3) + "...";
    }
}
