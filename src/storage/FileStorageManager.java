/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package storage;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.IOException;
import java.io.FileReader;
import java.io.BufferedReader;
import service.QuizManager;
import model.User;
import model.Student;
import model.Instructor;
import model.Question;
import model.MCQQuestion;
import model.ShortAnswerQuestion;
import model.QuizAttempt;
import model.StudyLog;

/**
 *
 * @author chong siew fang
 */
public class FileStorageManager {

    public void createFile(String fileName) {
        try {
            File file = new File(fileName);
            if (file.createNewFile()) {
                System.out.println("File created: " + file.getName());
            } else {
                System.out.println("File already exists.");
            }
        } catch (IOException e) {
            System.out.println("An error occurred.");
            e.printStackTrace();
        }
    }

    public void createAllFiles() {
        createFile("users.txt");
        createFile("questions.txt");
        createFile("attempts.txt");
        createFile("study_logs.txt");
    }

    public void saveUser(String userId, String name, String role) {
        try {
            PrintWriter writer = new PrintWriter(
                    new FileWriter("users.txt", true)
            );

            writer.println(userId + "|" + name + "|" + role);

            writer.close();

            System.out.println("User saved successfully!");

        } catch (IOException e) {
            System.out.println("Error saving user.");
            e.printStackTrace();
        }
    }

    public void saveQuestions(QuizManager manager) {
        try (PrintWriter writer = new PrintWriter(
                new FileWriter("questions.txt", false))) {

            Question[] questions = manager.getQuestions();
            int count = manager.getQuestionCount();

            for (int i = 0; i < count; i++) {
                Question question = questions[i];

                if (question == null) {
                    continue;
                }

                if (question instanceof MCQQuestion) {
                    MCQQuestion mcq = (MCQQuestion) question;

                    String[] options = mcq.getOptions();

                    String optionText = String.join(";", options);

                    writer.println(
                            "MCQ|"
                            + mcq.getQuestionId() + "|"
                            + mcq.getCourseCode() + "|"
                            + mcq.getTopic() + "|"
                            + mcq.getPrompt() + "|"
                            + mcq.getPoints() + "|"
                            + optionText + "|"
                            + mcq.getCorrectOption()
                    );

                } else if (question instanceof ShortAnswerQuestion) {
                    ShortAnswerQuestion shortQ
                            = (ShortAnswerQuestion) question;

                    writer.println(
                            "SHORT|"
                            + shortQ.getQuestionId() + "|"
                            + shortQ.getCourseCode() + "|"
                            + shortQ.getTopic() + "|"
                            + shortQ.getPrompt() + "|"
                            + shortQ.getPoints() + "|"
                            + shortQ.getExpectedAnswer()
                    );
                }
            }

            System.out.println("Questions saved successfully!");

        } catch (IOException e) {
            System.out.println("Error saving questions.");
            e.printStackTrace();
        }
    }

    public void saveAttempts(QuizManager manager) {

        try (PrintWriter writer = new PrintWriter(
                new FileWriter("attempts.txt", false))) {

            QuizAttempt[] attempts = manager.getAttempts();
            int count = manager.getAttemptCount();

            for (int i = 0; i < count; i++) {

                QuizAttempt attempt = attempts[i];

                if (attempt == null) {
                    continue;
                }

                writer.println(
                        attempt.getAttemptId() + "|"
                        + attempt.getStudentId() + "|"
                        + attempt.getQuestionId() + "|"
                        + attempt.getSubmittedAnswer() + "|"
                        + attempt.isCorrect() + "|"
                        + attempt.getEarnedScore() + "|"
                        + attempt.getMaxScore()
                );
            }

            System.out.println("Attempts saved successfully!");

        } catch (IOException e) {
            System.out.println("Error saving attempts.");
            e.printStackTrace();
        }
    }

    public void saveStudyLogs(QuizManager manager) {

        try (PrintWriter writer = new PrintWriter(
                new FileWriter("study_logs.txt", false))) {

            StudyLog[] logs = manager.getLogs();
            int count = manager.getLogCount();

            for (int i = 0; i < count; i++) {

                StudyLog log = logs[i];

                if (log == null) {
                    continue;
                }

                writer.println(
                        log.getLogId() + "|"
                        + log.getStudentId() + "|"
                        + log.getCourseCode() + "|"
                        + log.getTopic() + "|"
                        + log.getMinutesSpent() + "|"
                        + log.getFocusScore()
                );
            }

            System.out.println("Study logs saved successfully!");

        } catch (IOException e) {
            System.out.println("Error saving study logs.");
            e.printStackTrace();
        }
    }

    public void saveUsers(QuizManager manager) {
        try (PrintWriter writer = new PrintWriter(
                new FileWriter("users.txt", false))) {

            User[] users = manager.getUsers();
            int count = manager.getUserCount();

            for (int i = 0; i < count; i++) {
                User user = users[i];

                if (user == null) {
                    continue;
                }

                String role;

                if (user instanceof Student) {
                    role = "STUDENT";
                } else if (user instanceof Instructor) {
                    role = "INSTRUCTOR";
                } else {
                    continue;
                }

                writer.println(
                        user.getUserId() + "|"
                        + user.getName() + "|"
                        + role
                );
            }

            System.out.println("Users saved successfully!");

        } catch (IOException e) {
            System.out.println("Error saving users.");
            e.printStackTrace();
        }
    }

    public void readUsers() {
        try (BufferedReader br = new BufferedReader(
                new FileReader("users.txt"))) {

            String line;

            while ((line = br.readLine()) != null) {
                System.out.println(line);
            }

        } catch (IOException e) {
            System.out.println("Error reading users.");
            e.printStackTrace();
        }
    }

    public void loadUsers(QuizManager manager) {

        try (BufferedReader br = new BufferedReader(
                new FileReader("users.txt"))) {

            String line;

            while ((line = br.readLine()) != null) {

                String[] data = line.split("\\|", -1);

                if (data.length != 3) {
                    continue;
                }

                String userId = data[0];
                String name = data[1];
                String role = data[2];

                try {
                    if (role.equals("STUDENT")) {
                        manager.loadUser(new Student(userId, name));

                    } else if (role.equals("INSTRUCTOR")) {
                        manager.loadUser(new Instructor(userId, name));
                    }

                } catch (Exception e) {
                    System.out.println("Error loading user: " + userId);
                    System.out.println(e.getMessage());
                }
            }

            System.out.println("Users loaded successfully!");

        } catch (IOException e) {
            System.out.println("Error reading users file.");
            e.printStackTrace();
        }
    }

    public void readAttempts() {

        try (BufferedReader br = new BufferedReader(
                new FileReader("attempts.txt"))) {

            String line;

            while ((line = br.readLine()) != null) {
                System.out.println(line);
            }

        } catch (IOException e) {
            System.out.println("Error reading attempts.");
            e.printStackTrace();
        }
    }

    public void readStudyLogs() {

        try (BufferedReader br = new BufferedReader(
                new FileReader("study_logs.txt"))) {

            String line;

            while ((line = br.readLine()) != null) {
                System.out.println(line);
            }

        } catch (IOException e) {
            System.out.println("Error reading study logs.");
            e.printStackTrace();
        }
    }

    public void readQuestions() {

        try (BufferedReader br = new BufferedReader(
                new FileReader("questions.txt"))) {

            String line;

            while ((line = br.readLine()) != null) {
                System.out.println(line);
            }

        } catch (IOException e) {
            System.out.println("Error reading questions.");
            e.printStackTrace();
        }
    }

    public static void main(String[] args) {
        FileStorageManager manager = new FileStorageManager();

        manager.createAllFiles();
        manager.readUsers();
    }

}
