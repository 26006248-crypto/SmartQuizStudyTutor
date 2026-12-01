package model;

/**
 * Member 2 Phase 1 design skeleton.
 * User and Question classes are provided by Member 1 in package model.
 * Proposed method signatures should be confirmed with teammates before Phase 2.
 */
public class QuizManager {
    private User[] users = new User[50];
    private int userCount = 0;

    private Question[] questions = new Question[100];
    private int questionCount = 0;

    private QuizAttempt[] attempts = new QuizAttempt[200];
    private int attemptCount = 0;

    private StudyLog[] logs = new StudyLog[200];
    private int logCount = 0;

    public QuizManager() { }

    public void addQuestion(Question question)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        // Phase 2: validate input, check duplicate ID/capacity, insert into array.
    }

    public boolean deleteQuestion(String questionId) throws InvalidInputException {
        // Phase 2: linear search, shift elements, reduce questionCount.
        return false;
    }

    public Question[] searchQuestionsByTopic(String topic) throws InvalidInputException {
        // Phase 2: linear search; return matching questions.
        return new Question[0];
    }

    public void sortQuestionsByPoints() {
        // Phase 2: implement a basic array sorting algorithm.
    }

    public void recordAttempt(QuizAttempt attempt)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        // Phase 2: validate, check duplicate ID/capacity, insert.
    }

    public void addStudyLog(StudyLog log)
            throws InvalidInputException, DuplicateRecordException, StorageFullException {
        // Phase 2: validate, check duplicate ID/capacity, insert.
    }

    public double calculateStudentAverage(String studentId) throws InvalidInputException {
        // Phase 2: calculate average using attempts; guard against division by zero.
        return 0.0;
    }

    // Getters for integration/file handling; return the arrays and active counts.
    public User[] getUsers() { return users; }
    public int getUserCount() { return userCount; }
    public Question[] getQuestions() { return questions; }
    public int getQuestionCount() { return questionCount; }
    public QuizAttempt[] getAttempts() { return attempts; }
    public int getAttemptCount() { return attemptCount; }
    public StudyLog[] getLogs() { return logs; }
    public int getLogCount() { return logCount; }
}

