package storage;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import model.Course;
import model.ForumReply;
import model.ForumThread;
import model.Friendship;
import model.Instructor;
import model.JournalEntry;
import model.LectureNote;
import model.MCQQuestion;
import model.Question;
import model.QuizAttempt;
import model.QuizManager;
import model.QuizSession;
import model.ShortAnswerQuestion;
import model.SocialManager;
import model.Student;
import model.StudyJournal;
import model.StudyLog;
import model.TrueFalseQuestion;
import model.User;

/**
 * Saves every record to .txt files in the data folder and loads them again when the
 * program restarts. File formats are documented in the header of each file and in
 * DATA_FORMATS.md. A malformed line is skipped (and counted) instead of crashing.
 */
public class DataStore {
    public static final String USERS = "users.txt";
    public static final String COURSES = "courses.txt";
    public static final String QUESTIONS = "questions.txt";
    public static final String ATTEMPTS = "attempts.txt";
    public static final String STUDY_LOGS = "study_logs.txt";
    public static final String NOTES = "notes.txt";
    public static final String SESSIONS = "quiz_sessions.txt";
    public static final String FRIENDS = "friends.txt";
    public static final String FORUM = "forum.txt";
    public static final String JOURNAL = "journal.txt";
    /** Every data file (the ones the GitHub backup keeps). */
    public static final String[] DATA_FILES = {USERS, COURSES, QUESTIONS, ATTEMPTS, STUDY_LOGS, NOTES, SESSIONS,
            FRIENDS, FORUM, JOURNAL};

    private final Path folder;
    private int skippedLines;
    private GitHubBackup backup;

    public DataStore(Path folder) {
        this.folder = folder;
    }

    /** Optional: every file written from now on is also queued for the GitHub backup. */
    public void setBackup(GitHubBackup backup) { this.backup = backup; }

    private void changed(String fileName) {
        if (backup != null) backup.markDirty(fileName);
    }

    public Path getFolder() { return folder; }

    /** Number of malformed lines ignored during the last load. */
    public int getSkippedLines() { return skippedLines; }

    // ------------------------------------------------------------------ load

    /** Loads all files into the manager. Creates demo data on the very first run. */
    public void loadAll(QuizManager manager) throws IOException {
        Files.createDirectories(folder);
        skippedLines = 0;
        if (!Files.exists(folder.resolve(USERS))) {
            DemoData.seed(manager);
            saveAll(manager);
            return;
        }
        loadCore(manager);
    }

    /** Loads the core files plus notes, quiz history, friends and forum. */
    public void loadAll(QuizManager manager, SocialManager social) throws IOException {
        loadAll(manager);
        for (String[] f : read(NOTES)) {
            try {
                manager.addNote(new LectureNote(f[0], f[1], f[2], f[3], f[4], f[5]));
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        for (String[] f : read(SESSIONS)) {
            try {
                QuizSession s = new QuizSession(f[0], f[1], f[2], f[3], f[4], f[5], f[6], Integer.parseInt(f[7]));
                s.restoreTotals(Integer.parseInt(f[8]), Integer.parseInt(f[9]), Double.parseDouble(f[10]),
                        Double.parseDouble(f[11]), Boolean.parseBoolean(f[12]), f[13]);
                int ids = Integer.parseInt(f[14]);
                for (int i = 0; i < ids; i++) s.addQuestionId(f[15 + i]);
                manager.addSession(s);
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        for (String[] f : read(FRIENDS)) {
            try {
                social.addFriendship(new Friendship(f[0], f[1], f[2], f[3], f[4], f.length > 5 ? f[5] : ""));
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        for (String[] f : read(FORUM)) {
            try {
                if (f[0].equals("THREAD")) {
                    ForumThread t = new ForumThread(f[1], f[2], f[3], f[4], f[7], f[8]);
                    t.setBountyPoints(Integer.parseInt(f[5]));
                    t.setHelpfulReplyId(f[6]);
                    social.addThread(t);
                } else if (f[0].equals("REPLY")) {
                    social.addReply(new ForumReply(f[1], f[2], f[3], f[4], f[5]));
                } else {
                    skippedLines++;
                }
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        // Create any missing data file (with its format header) so every file is visible from the first run.
        if (!Files.exists(folder.resolve(COURSES))) saveCourses(manager);
        if (!Files.exists(folder.resolve(QUESTIONS))) saveQuestions(manager);
        if (!Files.exists(folder.resolve(ATTEMPTS))) saveAttempts(manager);
        if (!Files.exists(folder.resolve(STUDY_LOGS))) saveStudyLogs(manager);
        if (!Files.exists(folder.resolve(NOTES))) saveNotes(manager);
        if (!Files.exists(folder.resolve(SESSIONS))) saveSessions(manager);
        if (!Files.exists(folder.resolve(FRIENDS))) saveFriends(social);
        if (!Files.exists(folder.resolve(FORUM))) saveForum(social);
    }

    private void loadCore(QuizManager manager) throws IOException {
        for (String[] f : read(USERS)) {
            try {
                // v3 adds an optional bio as the last field; older lines have none.
                // v4 adds email, password hash and Google ID after the bio; older lines have none.
                if (f[0].equals("STUDENT")) {
                    Student s = new Student(f[1], f[2], f[3], f[4], f[5], Integer.parseInt(f[6]), Integer.parseInt(f[7]));
                    if (f.length > 8) s.setBio(f[8]);
                    readAccount(s, f, 9);
                    manager.addUser(s);
                } else if (f[0].equals("INSTRUCTOR")) {
                    Instructor t = new Instructor(f[1], f[2], f.length > 3 ? f[3] : "");
                    if (f.length > 4) t.setBio(f[4]);
                    readAccount(t, f, 5);
                    manager.addUser(t);
                } else {
                    skippedLines++;
                }
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        for (String[] f : read(COURSES)) {
            try {
                Course course = new Course(f[0], f[1], f[2], Integer.parseInt(f[3]));
                course.setExamDate(f.length > 4 ? f[4] : "");
                manager.addCourse(course);
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        for (String[] f : read(QUESTIONS)) {
            try {
                manager.addQuestion(parseQuestion(f));
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        for (String[] f : read(ATTEMPTS)) {
            try {
                QuizAttempt attempt = new QuizAttempt(f[0], f[1], f[2], f[3], Boolean.parseBoolean(f[4]),
                        Double.parseDouble(f[5]), Double.parseDouble(f[6]), f[7], f[8], f[9],
                        Integer.parseInt(f[10]), f[11]);
                if (f.length > 12) attempt.setSessionId(f[12]);   // added in v2; older lines have no session
                manager.recordAttempt(attempt);
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        for (String[] f : read(STUDY_LOGS)) {
            try {
                manager.addStudyLog(new StudyLog(f[0], f[1], f[2], f[3],
                        Integer.parseInt(f[4]), Integer.parseInt(f[5]), f[6]));
            } catch (Exception bad) {
                skippedLines++;
            }
        }
    }

    private static Question parseQuestion(String[] f) {
        // type|id|course|topic|points|difficulty|source|ownerId|aiGenerated|prompt|answerKey|explanation|optionCount|options...
        // v2 adds two optional fields after the options: sourceRef|noteId
        Question question;
        int optionCount = Integer.parseInt(f[12]);
        if (f[0].equals("MCQ")) {
            String[] options = new String[optionCount];
            for (int i = 0; i < optionCount; i++) options[i] = f[13 + i];
            question = new MCQQuestion(f[1], f[2], f[3], f[9], Integer.parseInt(f[4]), options, f[10]);
        } else if (f[0].equals("TF")) {
            question = new TrueFalseQuestion(f[1], f[2], f[3], f[9], Integer.parseInt(f[4]), TrueFalseQuestion.parseValue(f[10]));
        } else if (f[0].equals("SHORT")) {
            question = new ShortAnswerQuestion(f[1], f[2], f[3], f[9], Integer.parseInt(f[4]), f[10]);
        } else {
            throw new IllegalArgumentException("Unknown question type " + f[0]);
        }
        question.setDifficulty(f[5]);
        question.setSource(f[6]);
        question.setOwnerId(f[7]);
        question.setAiGenerated(Boolean.parseBoolean(f[8]));
        question.setExplanation(f[11]);
        int extra = 13 + optionCount;
        if (f.length > extra) question.setSourceRef(f[extra]);
        if (f.length > extra + 1) question.setNoteId(f[extra + 1]);
        return question;
    }

    // ------------------------------------------------------------------ save

    public void saveAll(QuizManager manager) throws IOException {
        saveUsers(manager);
        saveCourses(manager);
        saveQuestions(manager);
        saveAttempts(manager);
        saveStudyLogs(manager);
    }

    public void saveUsers(QuizManager manager) throws IOException {
        User[] users = manager.getUsers();
        String[] lines = new String[manager.getUserCount()];
        for (int i = 0; i < lines.length; i++) {
            if (users[i] instanceof Student) {
                Student s = (Student) users[i];
                lines[i] = TextCodec.encode(new String[]{"STUDENT", s.getUserId(), s.getName(), s.getMatricNumber(),
                        s.getFaculty(), s.getProgramme(), String.valueOf(s.getYear()), String.valueOf(s.getSemester()),
                        s.getBio(), s.getEmail(), s.getPasswordHash(), s.getGoogleId()});
            } else {
                Instructor t = (Instructor) users[i];
                lines[i] = TextCodec.encode(new String[]{"INSTRUCTOR", t.getUserId(), t.getName(), t.getDepartment(),
                        t.getBio(), t.getEmail(), t.getPasswordHash(), t.getGoogleId()});
            }
        }
        write(USERS, "STUDENT|userId|name|matric|faculty|programme|year|semester|bio|email|passwordHash|googleId  or  "
                + "INSTRUCTOR|userId|name|department|bio|email|passwordHash|googleId", lines);
    }

    /** Reads the optional email, password hash and Google ID that start at field index {@code first}. */
    private static void readAccount(User user, String[] f, int first) {
        if (f.length > first) user.setEmail(f[first]);
        if (f.length > first + 1) user.setPasswordHash(f[first + 1]);
        if (f.length > first + 2) user.setGoogleId(f[first + 2]);
    }

    public void saveCourses(QuizManager manager) throws IOException {
        Course[] courses = manager.getCourses();
        String[] lines = new String[manager.getCourseCount()];
        for (int i = 0; i < lines.length; i++) {
            Course c = courses[i];
            lines[i] = TextCodec.encode(new String[]{c.getStudentId(), c.getCourseCode(), c.getCourseName(),
                    String.valueOf(c.getSemester()), c.getExamDate()});
        }
        write(COURSES, "studentId|courseCode|courseName|semester|examDate(yyyy-MM-dd or blank)", lines);
    }

    public void saveQuestions(QuizManager manager) throws IOException {
        Question[] questions = manager.getQuestions();
        String[] lines = new String[manager.getQuestionCount()];
        for (int i = 0; i < lines.length; i++) {
            Question q = questions[i];
            String[] options = q.getOptions();
            String[] fields = new String[15 + options.length];
            fields[0] = q.getQuestionType();
            fields[1] = q.getQuestionId();
            fields[2] = q.getCourseCode();
            fields[3] = q.getTopic();
            fields[4] = String.valueOf(q.getPoints());
            fields[5] = q.getDifficulty();
            fields[6] = q.getSource();
            fields[7] = q.getOwnerId();
            fields[8] = String.valueOf(q.isAiGenerated());
            fields[9] = q.getPrompt();
            fields[10] = q.getAnswerKey();
            fields[11] = q.getExplanation();
            fields[12] = String.valueOf(options.length);
            for (int j = 0; j < options.length; j++) fields[13 + j] = options[j];
            fields[13 + options.length] = q.getSourceRef();
            fields[14 + options.length] = q.getNoteId();
            lines[i] = TextCodec.encode(fields);
        }
        write(QUESTIONS, "type(MCQ/TF/SHORT)|id|course|topic|points|difficulty|source|ownerId|aiGenerated|prompt|answerKey"
                + "|explanation|optionCount|option1|...|optionN|sourceRef|noteId", lines);
    }

    public void saveAttempts(QuizManager manager) throws IOException {
        QuizAttempt[] attempts = manager.getAttempts();
        String[] lines = new String[manager.getAttemptCount()];
        for (int i = 0; i < lines.length; i++) {
            QuizAttempt a = attempts[i];
            lines[i] = TextCodec.encode(new String[]{a.getAttemptId(), a.getStudentId(), a.getQuestionId(),
                    a.getSubmittedAnswer(), String.valueOf(a.isCorrect()), String.valueOf(a.getEarnedScore()),
                    String.valueOf(a.getMaxScore()), a.getCourseCode(), a.getTopic(), a.getDifficulty(),
                    String.valueOf(a.getConfidence()), a.getDate(), a.getSessionId()});
        }
        write(ATTEMPTS, "attemptId|studentId|questionId|answer|correct|earned|max|course|topic|difficulty"
                + "|confidence(1-3)|date|sessionId", lines);
    }

    public void saveNotes(QuizManager manager) throws IOException {
        LectureNote[] notes = manager.getNotes();
        String[] lines = new String[manager.getNoteCount()];
        for (int i = 0; i < lines.length; i++) {
            LectureNote n = notes[i];
            lines[i] = TextCodec.encode(new String[]{n.getNoteId(), n.getOwnerId(), n.getCourseCode(), n.getTitle(),
                    n.getDate(), n.getContent()});
        }
        write(NOTES, "noteId|ownerId|course|title|date|content", lines);
    }

    public void saveSessions(QuizManager manager) throws IOException {
        QuizSession[] sessions = manager.getSessions();
        String[] lines = new String[manager.getSessionCount()];
        for (int i = 0; i < lines.length; i++) {
            QuizSession s = sessions[i];
            String[] ids = s.getQuestionIds();
            String[] fields = new String[15 + ids.length];
            fields[0] = s.getSessionId();
            fields[1] = s.getStudentId();
            fields[2] = s.getMode();
            fields[3] = s.getCourseCode();
            fields[4] = s.getTopic();
            fields[5] = s.getStartedAt();
            fields[6] = s.getDeadline();
            fields[7] = String.valueOf(s.getPlannedCount());
            fields[8] = String.valueOf(s.getAnswered());
            fields[9] = String.valueOf(s.getCorrect());
            fields[10] = String.valueOf(s.getEarned());
            fields[11] = String.valueOf(s.getMaximum());
            fields[12] = String.valueOf(s.isFinished());
            fields[13] = s.getFinishedAt();
            fields[14] = String.valueOf(ids.length);
            for (int j = 0; j < ids.length; j++) fields[15 + j] = ids[j];
            lines[i] = TextCodec.encode(fields);
        }
        write(SESSIONS, "sessionId|studentId|mode(PRACTICE/EXAM)|course|topic|startedAt|deadline|plannedCount|answered"
                + "|correct|earned|max|finished|finishedAt|questionCount|questionId1|...", lines);
    }

    public void saveFriends(SocialManager social) throws IOException {
        Friendship[] links = social.getFriendships();
        String[] lines = new String[social.getFriendshipCount()];
        for (int i = 0; i < lines.length; i++) {
            Friendship f = links[i];
            lines[i] = TextCodec.encode(new String[]{f.getRequestId(), f.getRequesterId(), f.getAddresseeId(),
                    f.getStatus(), f.getCreatedDate(), f.getAcceptedDate()});
        }
        write(FRIENDS, "requestId|requesterId|addresseeId|status(PENDING/ACCEPTED)|createdDate|acceptedDate", lines);
    }

    public void saveForum(SocialManager social) throws IOException {
        ForumThread[] threads = social.getThreads();
        ForumReply[] replies = social.getReplies();
        String[] lines = new String[social.getThreadCount() + social.getReplyCount()];
        int next = 0;
        for (int i = 0; i < social.getThreadCount(); i++) {
            ForumThread t = threads[i];
            lines[next++] = TextCodec.encode(new String[]{t.getPostType(), t.getPostId(), t.getCourseCode(), t.getAuthorId(),
                    t.getDate(), String.valueOf(t.getBountyPoints()), t.getHelpfulReplyId(), t.getTitle(), t.getBody()});
        }
        for (int i = 0; i < social.getReplyCount(); i++) {
            ForumReply r = replies[i];
            lines[next++] = TextCodec.encode(new String[]{r.getPostType(), r.getPostId(), r.getThreadId(), r.getAuthorId(),
                    r.getDate(), r.getBody()});
        }
        write(FORUM, "THREAD|threadId|course|authorId|date|bountyPoints|helpfulReplyId|title|body  or  "
                + "REPLY|replyId|threadId|authorId|date|body", lines);
    }

    public void saveStudyLogs(QuizManager manager) throws IOException {
        StudyLog[] logs = manager.getLogs();
        String[] lines = new String[manager.getLogCount()];
        for (int i = 0; i < lines.length; i++) {
            StudyLog l = logs[i];
            lines[i] = TextCodec.encode(new String[]{l.getLogId(), l.getStudentId(), l.getCourseCode(),
                    l.getTopic(), String.valueOf(l.getMinutesSpent()), String.valueOf(l.getFocusScore()), l.getDate()});
        }
        write(STUDY_LOGS, "logId|studentId|course|topic|minutes|focus(0-100)|date", lines);
    }

    /** Loads journal.txt (learning journal, moods and daily goals); creates the file if it is missing. */
    public void loadJournal(StudyJournal journal) throws IOException {
        for (String[] f : read(JOURNAL)) {
            try {
                JournalEntry entry = new JournalEntry(f[0], f[1]);
                entry.setMood(f[2]);
                entry.setText(f[3]);
                int goals = Integer.parseInt(f[4]);
                for (int i = 0; i < goals; i++) entry.addGoal(f[6 + i * 2], Boolean.parseBoolean(f[5 + i * 2]));
                journal.add(entry);
            } catch (Exception bad) {
                skippedLines++;
            }
        }
        if (!Files.exists(folder.resolve(JOURNAL))) saveJournal(journal);
    }

    public void saveJournal(StudyJournal journal) throws IOException {
        JournalEntry[] entries = journal.getEntries();
        String[] lines = new String[journal.getCount()];
        for (int i = 0; i < lines.length; i++) {
            JournalEntry e = entries[i];
            String[] fields = new String[5 + e.getGoalCount() * 2];
            fields[0] = e.getStudentId();
            fields[1] = e.getDate();
            fields[2] = e.getMood();
            fields[3] = e.getText();
            fields[4] = String.valueOf(e.getGoalCount());
            for (int g = 0; g < e.getGoalCount(); g++) {
                fields[5 + g * 2] = String.valueOf(e.isGoalDone(g));
                fields[6 + g * 2] = e.getGoal(g);
            }
            lines[i] = TextCodec.encode(fields);
        }
        write(JOURNAL, "studentId|date|mood|text|goalCount|done1|goal1|done2|goal2...", lines);
    }

    /** Writes a plain text report (e.g. report.txt) into the data folder and returns its path. */
    public Path writeReport(String fileName, String content) throws IOException {
        Files.createDirectories(folder);
        Path target = folder.resolve(fileName);
        Files.writeString(target, content.replace("\n", System.lineSeparator()), StandardCharsets.UTF_8);
        return target.toAbsolutePath().normalize();   // reports can be regenerated, so they are not backed up
    }

    // --------------------------------------------------------------- helpers

    /** Reads non-empty, non-comment lines and decodes them; returns an empty array if the file is missing. */
    private String[][] read(String fileName) throws IOException {
        Path path = folder.resolve(fileName);
        if (!Files.exists(path)) return new String[0][];
        int lineCount = 0;
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank() && !line.startsWith("#")) lineCount++;
            }
        }
        String[][] rows = new String[lineCount][];
        int next = 0;
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null && next < lineCount) {
                if (!line.isBlank() && !line.startsWith("#")) rows[next++] = TextCodec.decode(line);
            }
        }
        return rows;
    }

    /** Writes to a temporary file first, then replaces the real file, so a crash never leaves half a file. */
    private void write(String fileName, String format, String[] lines) throws IOException {
        Files.createDirectories(folder);
        Path target = folder.resolve(fileName);
        Path temp = folder.resolve(fileName + ".tmp");
        try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
            writer.write("# SmartQuiz data file. Format: " + format);
            writer.newLine();
            for (String line : lines) {
                writer.write(line);
                writer.newLine();
            }
        }
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicNotSupported) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
        changed(fileName);
    }
}
