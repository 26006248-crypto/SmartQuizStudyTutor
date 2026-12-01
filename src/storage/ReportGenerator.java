/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package storage;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.IOException;
import java.io.File;

import service.QuizManager;
import model.QuizAttempt;
import model.StudyLog;

/**
 *
 * @author chong siew fang
 */
public class ReportGenerator {
    
    public void generateReport(QuizManager manager) {

        int totalAttempts = manager.getAttemptCount();

        QuizAttempt[] attempts = manager.getAttempts();

        int correctCount = 0;
        int incorrectCount = 0;

        double totalEarnedScore = 0;
        double totalMaxScore = 0;

        for (int i = 0; i < totalAttempts; i++) {

            QuizAttempt attempt = attempts[i];

            totalEarnedScore += attempt.getEarnedScore();
            totalMaxScore += attempt.getMaxScore();

            if (attempt.isCorrect()) {
                correctCount++;
            } else {
                incorrectCount++;
            }
        }

        double classAverage = 0;

        if (totalMaxScore > 0) {
            classAverage =
                    (totalEarnedScore / totalMaxScore) * 100;
        }

        StudyLog[] logs = manager.getLogs();

        int totalStudyMinutes = 0;

        for (int i = 0; i < manager.getLogCount(); i++) {
            totalStudyMinutes += logs[i].getMinutesSpent();
        }

        int hours = totalStudyMinutes / 60;
        int minutes = totalStudyMinutes % 60;

        try {
            File file = new File("report.txt");

            try (PrintWriter writer = new PrintWriter(
                    new FileWriter(file))) {

                writer.println("========================================");
                writer.println("       SMART QUIZ & STUDY TUTOR");
                writer.println("        STUDENT PERFORMANCE REPORT");
                writer.println("========================================");

                writer.println();

                writer.println("QUIZ PERFORMANCE");
                writer.println("----------------------------------------");
                writer.println("Total Answer Attempts: " + totalAttempts);
                writer.printf("Class Average: %.2f%%%n", classAverage);
                writer.println("Correct Answers: " + correctCount);
                writer.println("Incorrect Answers: " + incorrectCount);

                writer.println();

                writer.println("STUDY SUMMARY");
                writer.println("----------------------------------------");
                writer.println("Total Study Time: "
                        + hours + " hours " + minutes + " minutes");

                writer.println();
                writer.println("========================================");
                writer.println("             END OF REPORT");
                writer.println("========================================");
            }

            System.out.println("Report generated successfully!");

        } catch (IOException e) {
            System.out.println("Error generating report.");
            e.printStackTrace();
        }
    }
}