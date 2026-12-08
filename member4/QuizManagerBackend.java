/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package member4;

import java.nio.file.Path;

import model.User;
import model.Student;
import model.Instructor;
import model.MCQQuestion;
import model.ShortAnswerQuestion;
import model.QuizAttempt;
import model.StudyLog;

import service.QuizManager;
import storage.FileStorageManager;
import storage.ReportGenerator;

/**
 *
 * @author chong siew fang
 */
public class QuizManagerBackend implements StudyBackend {

    private final QuizManager manager;
    private final FileStorageManager storage;
    private final ReportGenerator reportGenerator;

    public QuizManagerBackend() {
        manager = new QuizManager();
        storage = new FileStorageManager();
        reportGenerator = new ReportGenerator();

        // Create data files if they do not exist.
        storage.createAllFiles();

        // Load existing data.
        storage.loadUsers(manager);
        storage.loadQuestions(manager);
        storage.loadAttempts(manager);
        storage.loadStudyLogs(manager);

        // Add test accounts if the user file is empty.
        if (manager.getUserCount() == 0) {
            try {
                manager.addUser(new Student("S001", "Demo Student"));
                manager.addUser(new Instructor("I001", "Demo Instructor"));
                storage.saveAllData(manager);
            } catch (Exception e) {
                throw new IllegalStateException("Unable to create demo accounts.", e);
            }
        }
    }

    @Override
    public Session signIn(String userId, Role role) {
        if (userId == null || userId.isBlank() || role == null) {
            throw new IllegalArgumentException("Enter a valid User ID and role.");
        }

        User[] users = manager.getUsers();

        for (int i = 0; i < manager.getUserCount(); i++) {
            User user = users[i];

            if (user.getUserId().equalsIgnoreCase(userId.trim())) {

                if (role == Role.STUDENT && user instanceof Student) {
                    return new Session(
                            user.getUserId(),
                            user.getName(),
                            Role.STUDENT
                    );
                }

                if (role == Role.INSTRUCTOR && user instanceof Instructor) {
                    return new Session(
                            user.getUserId(),
                            user.getName(),
                            Role.INSTRUCTOR
                    );
                }

                throw new IllegalArgumentException("Incorrect user role.");
            }
        }

        throw new IllegalArgumentException("User ID not found.");
    }

    @Override
    public StudyBackend.Question[] questions() {
        model.Question[] source = manager.getActiveQuestions();

        StudyBackend.Question[] result
                = new StudyBackend.Question[source.length];

        for (int i = 0; i < source.length; i++) {
            model.Question question = source[i];

            if (question instanceof MCQQuestion mcq) {
                String[] originalOptions = mcq.getOptions();
                String[] displayOptions = new String[originalOptions.length];

                for (int j = 0; j < originalOptions.length; j++) {
                    displayOptions[j]
                            = (char) ('A' + j) + ": " + cleanOption(originalOptions[j]);
                }

                int correctIndex = findCorrectIndex(
                        originalOptions,
                        mcq.getCorrectOption()
                );

                String correctLetter
                        = Character.toString((char) ('A' + correctIndex));

                result[i] = new StudyBackend.Question(
                        question.getQuestionId(),
                        question.getCourseCode(),
                        question.getTopic(),
                        question.getPoints(),
                        question.getPrompt(),
                        displayOptions,
                        correctLetter
                );

            } else if (question instanceof ShortAnswerQuestion shortAnswer) {

                result[i] = new StudyBackend.Question(
                        question.getQuestionId(),
                        question.getCourseCode(),
                        question.getTopic(),
                        question.getPoints(),
                        question.getPrompt(),
                        new String[0],
                        shortAnswer.getExpectedAnswer()
                );
            }
        }

        return result;
    }

    @Override
    public Result submit(Session student, String questionId, String answer) throws Exception {
        requireRole(student, Role.STUDENT);

        if (answer == null || answer.isBlank()) {
            throw new IllegalArgumentException("Enter an answer.");
        }

        model.Question question = findQuestion(questionId);

        boolean correct;
        String correctAnswer;

        if (question instanceof MCQQuestion mcq) {

            String[] options = mcq.getOptions();

            String submitted = answer.trim().toUpperCase();

            if (submitted.length() != 1) {
                throw new IllegalArgumentException("Invalid MCQ answer.");
            }

            int selectedIndex = submitted.charAt(0) - 'A';

            if (selectedIndex < 0 || selectedIndex >= options.length) {
                throw new IllegalArgumentException("Invalid MCQ option.");
            }

            correct = mcq.evaluateAnswer(options[selectedIndex]);

            int correctIndex = findCorrectIndex(
                    options,
                    mcq.getCorrectOption()
            );

            correctAnswer
                    = Character.toString((char) ('A' + correctIndex));

        } else if (question instanceof ShortAnswerQuestion shortAnswer) {

            correct = shortAnswer.evaluateAnswer(answer);
            correctAnswer = shortAnswer.getExpectedAnswer();

        } else {
            throw new IllegalArgumentException("Unsupported question type.");
        }

        double earnedScore = correct ? question.getPoints() : 0;

        QuizAttempt attempt = new QuizAttempt(
                "ATT" + System.currentTimeMillis(),
                student.userId(),
                question.getQuestionId(),
                answer.trim(),
                correct,
                earnedScore,
                question.getPoints()
        );

        manager.recordAttempt(attempt);
        storage.saveAllData(manager);

        return new Result(
                correct,
                (int) earnedScore,
                question.getPoints(),
                correctAnswer
        );
    }

    @Override
    public void logStudy(
            Session student,
            String course,
            String topic,
            int minutes,
            int focus) throws Exception {

        requireRole(student, Role.STUDENT);

        if (course == null || course.isBlank()
                || topic == null || topic.isBlank()
                || minutes <= 0
                || focus < 0 || focus > 100) {

            throw new IllegalArgumentException(
                    "Enter a valid course, topic, minutes and focus score."
            );
        }

        StudyLog log = new StudyLog(
                "LOG" + System.currentTimeMillis(),
                student.userId(),
                course.trim(),
                topic.trim(),
                minutes,
                focus
        );

        manager.addStudyLog(log);
        storage.saveAllData(manager);
    }

    @Override
    public void saveQuestion(
            Session instructor,
            String existingId,
            StudyBackend.Question question) throws Exception {

        requireRole(instructor, Role.INSTRUCTOR);

        if (question == null) {
            throw new IllegalArgumentException("Question cannot be empty.");
        }

        model.Question newQuestion;

        if (question.multipleChoice()) {

            String[] displayOptions = question.options();
            String[] cleanOptions = new String[displayOptions.length];

            for (int i = 0; i < displayOptions.length; i++) {
                cleanOptions[i] = cleanOption(displayOptions[i]);
            }

            String correct = question.correctAnswer().trim().toUpperCase();

            if (correct.length() != 1) {
                throw new IllegalArgumentException("Enter a valid correct option letter.");
            }

            int correctIndex = correct.charAt(0) - 'A';

            if (correctIndex < 0 || correctIndex >= cleanOptions.length) {
                throw new IllegalArgumentException("Correct option does not exist.");
            }

            newQuestion = new MCQQuestion(
                    question.id(),
                    question.course(),
                    question.topic(),
                    question.prompt(),
                    question.points(),
                    cleanOptions,
                    cleanOptions[correctIndex]
            );

        } else {

            newQuestion = new ShortAnswerQuestion(
                    question.id(),
                    question.course(),
                    question.topic(),
                    question.prompt(),
                    question.points(),
                    question.correctAnswer()
            );
        }

        if (existingId == null) {
            manager.addQuestion(newQuestion);
        } else {
            boolean updated = manager.updateQuestion(existingId, newQuestion);

            if (!updated) {
                throw new IllegalArgumentException("Question could not be updated.");
            }
        }

        storage.saveAllData(manager);
    }

    @Override
    public void removeQuestion(Session instructor, String questionId) throws Exception {
        requireRole(instructor, Role.INSTRUCTOR);

        boolean deleted = manager.deleteQuestion(questionId);

        if (!deleted) {
            throw new IllegalArgumentException(
                    "Question could not be deleted. It may have existing attempts."
            );
        }

        storage.saveAllData(manager);
    }

    @Override
    public Path exportReport(Session instructor) {
        requireRole(instructor, Role.INSTRUCTOR);

        reportGenerator.generateReport(manager);

        return Path.of("report.txt").toAbsolutePath().normalize();
    }

    private model.Question findQuestion(String questionId) {
        model.Question[] questions = manager.getActiveQuestions();

        for (model.Question question : questions) {
            if (question.getQuestionId().equalsIgnoreCase(questionId)) {
                return question;
            }
        }

        throw new IllegalArgumentException("Question ID not found.");
    }

    private void requireRole(Session session, Role requiredRole) {
        if (session == null || session.role() != requiredRole) {
            throw new IllegalArgumentException(
                    "Switch to the appropriate role first."
            );
        }
    }

    private int findCorrectIndex(String[] options, String correctOption) {
        for (int i = 0; i < options.length; i++) {
            if (cleanOption(options[i]).equalsIgnoreCase(
                    cleanOption(correctOption))) {
                return i;
            }
        }

        throw new IllegalArgumentException(
                "Correct answer does not match any option."
        );
    }

    private String cleanOption(String option) {
        return option.trim().replaceFirst("^[A-Za-z]:\\s*", "");
    }
}
