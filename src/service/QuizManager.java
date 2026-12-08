package service;

import model.User;
import model.Student;
import model.Instructor;
import model.Question;
import model.MCQQuestion;
import model.ShortAnswerQuestion;
import model.QuizAttempt;
import model.StudyLog;

import exception.InvalidInputException;
import exception.DuplicateRecordException;
import exception.StorageFullException;

/**
 * Fixed-capacity in-memory data manager.
 * All active records occupy indexes [0, count); unused slots are null.
 */
public class QuizManager {
    private static final int USER_CAPACITY = 50;
    private static final int QUESTION_CAPACITY = 100;
    private static final int ATTEMPT_CAPACITY = 200;
    private static final int LOG_CAPACITY = 200;

    private final User[] users = new User[USER_CAPACITY];
    private int userCount;
    private final Question[] questions = new Question[QUESTION_CAPACITY];
    private int questionCount;
    private final QuizAttempt[] attempts = new QuizAttempt[ATTEMPT_CAPACITY];
    private int attemptCount;
    private final StudyLog[] logs = new StudyLog[LOG_CAPACITY];
    private int logCount;

    public QuizManager() { }

    public void addUser(User user)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        validateUser(user);
        if (findUserIndex(user.getUserId()) >= 0)
            throw new DuplicateRecordException("Duplicate user ID: " + user.getUserId());
        if (userCount >= users.length)
            throw new StorageFullException("User storage is full.");
        users[userCount++] = user;
    }

    public void addQuestion(Question question)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        validateQuestion(question);
        if (findQuestionIndex(question.getQuestionId()) >= 0)
            throw new DuplicateRecordException("Duplicate question ID: " + question.getQuestionId());
        if (questionCount >= questions.length)
            throw new StorageFullException("Question storage is full.");
        questions[questionCount++] = question;
    }

    public boolean updateQuestion(String questionId, Question updatedQuestion)
            throws InvalidInputException, DuplicateRecordException {
        requireText(questionId, "Question ID");
        int index = findQuestionIndex(questionId.trim());
        if (index < 0)
            throw new InvalidInputException("Question not found: " + questionId);
        validateQuestion(updatedQuestion);
        if (!questionId.trim().equals(updatedQuestion.getQuestionId()))
            throw new InvalidInputException("Updated question must retain ID " + questionId.trim() + ".");
        Question current = questions[index];
        if (!current.getClass().equals(updatedQuestion.getClass()))
            throw new InvalidInputException("Question type cannot be changed during an update.");
        copyQuestionFields(current, updatedQuestion);
        return true;
    }

    private void copyQuestionFields(Question target, Question source) throws InvalidInputException {
        try {
            target.setCourseCode(source.getCourseCode());
            target.setTopic(source.getTopic());
            target.setPrompt(source.getPrompt());
            target.setPoints(source.getPoints());
            if (target instanceof MCQQuestion) {
                MCQQuestion t = (MCQQuestion) target;
                MCQQuestion s = (MCQQuestion) source;
                t.setOptions(s.getOptions());
                t.setCorrectOption(s.getCorrectOption());
            } else if (target instanceof ShortAnswerQuestion) {
                ((ShortAnswerQuestion) target).setExpectedAnswer(
                    ((ShortAnswerQuestion) source).getExpectedAnswer());
            }
        } catch (IllegalArgumentException ex) {
            throw new InvalidInputException("Invalid updated question: " + ex.getMessage());
        }
    }

    public boolean deleteQuestion(String questionId) throws InvalidInputException {
        requireText(questionId, "Question ID");
        String id = questionId.trim();
        int index = findQuestionIndex(id);
        if (index < 0) return false;
        for (int i = 0; i < attemptCount; i++) {
            if (id.equals(attempts[i].getQuestionId()))
                throw new InvalidInputException("Cannot delete question " + id
                    + " because historical attempts reference it.");
        }
        for (int i = index; i < questionCount - 1; i++)
            questions[i] = questions[i + 1];
        questions[--questionCount] = null;
        return true;
    }

    public Question[] searchQuestionsByTopic(String topic) throws InvalidInputException {
        requireText(topic, "Topic");
        String target = topic.trim();
        int matches = 0;
        for (int i = 0; i < questionCount; i++)
            if (questions[i].getTopic().equalsIgnoreCase(target)) matches++;
        Question[] result = new Question[matches];
        int j = 0;
        for (int i = 0; i < questionCount; i++)
            if (questions[i].getTopic().equalsIgnoreCase(target)) result[j++] = questions[i];
        return result;
    }

    public void sortQuestionsByPoints() {
        // Selection sort, ascending by points; equal-point order is not guaranteed stable.
        for (int i = 0; i < questionCount - 1; i++) {
            int min = i;
            for (int j = i + 1; j < questionCount; j++)
                if (questions[j].getPoints() < questions[min].getPoints()) min = j;
            if (min != i) {
                Question temp = questions[i];
                questions[i] = questions[min];
                questions[min] = temp;
            }
        }
    }

    public void recordAttempt(QuizAttempt attempt)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        validateAttempt(attempt);
        if (findAttemptIndex(attempt.getAttemptId()) >= 0)
            throw new DuplicateRecordException("Duplicate attempt ID: " + attempt.getAttemptId());
        if (findUserIndex(attempt.getStudentId()) < 0
                || !(users[findUserIndex(attempt.getStudentId())] instanceof Student))
            throw new InvalidInputException("Attempt student does not exist: " + attempt.getStudentId());
        if (findQuestionIndex(attempt.getQuestionId()) < 0)
            throw new InvalidInputException("Attempt question does not exist: " + attempt.getQuestionId());
        if (attemptCount >= attempts.length)
            throw new StorageFullException("Attempt storage is full.");
        attempts[attemptCount++] = attempt;
    }

    public void addStudyLog(StudyLog log)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        validateStudyLog(log);
        if (findLogIndex(log.getLogId()) >= 0)
            throw new DuplicateRecordException("Duplicate study log ID: " + log.getLogId());
        int userIndex = findUserIndex(log.getStudentId());
        if (userIndex < 0 || !(users[userIndex] instanceof Student))
            throw new InvalidInputException("Study log student does not exist: " + log.getStudentId());
        if (logCount >= logs.length)
            throw new StorageFullException("Study log storage is full.");
        logs[logCount++] = log;
    }

    /** Mean percentage across this student's attempts, on a 0–100 scale. */
    public double calculateStudentAverage(String studentId) throws InvalidInputException {
        requireText(studentId, "Student ID");
        double totalPercentage = 0.0;
        int count = 0;
        for (int i = 0; i < attemptCount; i++) {
            QuizAttempt a = attempts[i];
            if (a.getStudentId().equals(studentId.trim())) {
                if (a.getMaxScore() <= 0)
                    throw new InvalidInputException("Attempt has a non-positive maximum score: " + a.getAttemptId());
                totalPercentage += (a.getEarnedScore() / a.getMaxScore()) * 100.0;
                count++;
            }
        }
        if (count == 0) return 0.0;
        return totalPercentage / count;
    }

    // Loading methods: restore records without invoking GUI, saving, or workflow logic.
    public void loadUser(User user)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        addUser(user);
    }

    public void loadQuestion(Question question)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        addQuestion(question);
    }

    public void loadAttempt(QuizAttempt attempt)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        validateAttempt(attempt);
        if (findAttemptIndex(attempt.getAttemptId()) >= 0)
            throw new DuplicateRecordException("Duplicate attempt ID: " + attempt.getAttemptId());
        if (attemptCount >= attempts.length)
            throw new StorageFullException("Attempt storage is full.");
        // Historical references may point to questions/users loaded later or omitted from a file.
        attempts[attemptCount++] = attempt;
    }

    public void loadStudyLog(StudyLog log)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        validateStudyLog(log);
        if (findLogIndex(log.getLogId()) >= 0)
            throw new DuplicateRecordException("Duplicate study log ID: " + log.getLogId());
        if (logCount >= logs.length)
            throw new StorageFullException("Study log storage is full.");
        logs[logCount++] = log;
    }

    private void validateUser(User user) throws InvalidInputException {
        if (user == null) throw new InvalidInputException("User cannot be null.");
        requireText(user.getUserId(), "User ID");
        requireText(user.getName(), "User name");
    }

    private void validateQuestion(Question q) throws InvalidInputException {
        if (q == null) throw new InvalidInputException("Question cannot be null.");
        requireText(q.getQuestionId(), "Question ID");
        requireText(q.getCourseCode(), "Course code");
        requireText(q.getTopic(), "Topic");
        requireText(q.getPrompt(), "Prompt");
        if (q.getPoints() <= 0) throw new InvalidInputException("Question points must be positive.");
        if (q instanceof MCQQuestion) {
            MCQQuestion m = (MCQQuestion) q;
            String[] options = m.getOptions();
            if (options == null || options.length < 2)
                throw new InvalidInputException("MCQ must contain at least two options.");
            for (int i = 0; i < options.length; i++) requireText(options[i], "MCQ option");
            requireText(m.getCorrectOption(), "Correct option");
            boolean found = false;
            for (int i = 0; i < options.length; i++)
                if (options[i].equalsIgnoreCase(m.getCorrectOption())) found = true;
            if (!found) throw new InvalidInputException("Correct option must match one of the MCQ options.");
        } else if (q instanceof ShortAnswerQuestion) {
            requireText(((ShortAnswerQuestion) q).getExpectedAnswer(), "Expected answer");
        } else {
            throw new InvalidInputException("Unsupported question subtype.");
        }
    }

    private void validateAttempt(QuizAttempt a) throws InvalidInputException {
        if (a == null) throw new InvalidInputException("Attempt cannot be null.");
        requireText(a.getAttemptId(), "Attempt ID");
        requireText(a.getStudentId(), "Student ID");
        requireText(a.getQuestionId(), "Question ID");
        requireText(a.getSubmittedAnswer(), "Submitted answer");
        if (a.getMaxScore() <= 0 || a.getEarnedScore() < 0
                || a.getEarnedScore() > a.getMaxScore())
            throw new InvalidInputException("Attempt score must satisfy 0 <= earnedScore <= maxScore and maxScore > 0.");
    }

    private void validateStudyLog(StudyLog log) throws InvalidInputException {
        if (log == null) throw new InvalidInputException("Study log cannot be null.");
        requireText(log.getLogId(), "Log ID");
        requireText(log.getStudentId(), "Student ID");
        requireText(log.getCourseCode(), "Course code");
        requireText(log.getTopic(), "Topic");
        if (log.getMinutesSpent() <= 0) throw new InvalidInputException("Minutes spent must be positive.");
        if (log.getFocusScore() < 0 || log.getFocusScore() > 100)
            throw new InvalidInputException("Focus score must be between 0 and 100.");
    }

    private void requireText(String value, String label) throws InvalidInputException {
        if (value == null || value.trim().isEmpty())
            throw new InvalidInputException(label + " cannot be blank.");
    }

    private int findUserIndex(String id) {
        for (int i = 0; i < userCount; i++) if (users[i].getUserId().equals(id)) return i;
        return -1;
    }
    private int findQuestionIndex(String id) {
        for (int i = 0; i < questionCount; i++) if (questions[i].getQuestionId().equals(id)) return i;
        return -1;
    }
    private int findAttemptIndex(String id) {
        for (int i = 0; i < attemptCount; i++) if (attempts[i].getAttemptId().equals(id)) return i;
        return -1;
    }
    private int findLogIndex(String id) {
        for (int i = 0; i < logCount; i++) if (logs[i].getLogId().equals(id)) return i;
        return -1;
    }

    // FileStorageManager contract: backing arrays plus active counters.
    public User[] getUsers() { return users; }
    public int getUserCount() { return userCount; }
    public Question[] getQuestions() { return questions; }
    public int getQuestionCount() { return questionCount; }
    public QuizAttempt[] getAttempts() { return attempts; }
    public int getAttemptCount() { return attemptCount; }
    public StudyLog[] getLogs() { return logs; }
    public int getLogCount() { return logCount; }

    /** Compact copy for GUI-facing questions() contract; unused slots are omitted. */
    public Question[] getActiveQuestions() {
        Question[] active = new Question[questionCount];
        for (int i = 0; i < questionCount; i++) active[i] = questions[i];
        return active;
    }
}
