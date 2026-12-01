/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package storage;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.IOException;
import java.io.File;

/**
 *
 * @author chong siew fang
 */
public class ReportGenerator {

    public void generateReport() {
            try {
                File file = new File("report.txt");

                System.out.println(file.getAbsolutePath());

                try (PrintWriter writer = new PrintWriter(
                        new FileWriter(file))) {

                    writer.println("========================================");
                    writer.println("       SMART QUIZ & STUDY TUTOR");
                    writer.println("        STUDENT PERFORMANCE REPORT");
                    writer.println("========================================");

                    writer.println();

                    writer.println("QUIZ PERFORMANCE");
                    writer.println("----------------------------------------");
                    writer.println("Total Quiz Attempts: ");
                    writer.println("Class Average: ");
                    writer.println("Pass Count: ");
                    writer.println("Fail Count: ");

                    writer.println();

                    writer.println("STUDY SUMMARY");
                    writer.println("----------------------------------------");
                    writer.println("Total Study Time: ");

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

        public static void main(String[] args) {

            ReportGenerator report = new ReportGenerator();

            report.generateReport();
        }
    }