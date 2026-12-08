package model;

public class Member2Demo {
    public static void main(String[] args) {

        StudyLog log1 = new StudyLog(
            "L001",
            "S001",
            "WIX1002",
            "Java Arrays",
            90,
            5
        );

        System.out.println("Study Log Created!");
        System.out.println("Student ID: " + log1.getStudentId());
        System.out.println("Topic: " + log1.getTopic());
        System.out.println("Minutes: " + log1.getMinutesSpent());
        System.out.println("Focus Score: " + log1.getFocusScore());
        System.out.println("Duration: " + log1.getFormattedDuration());
    }
}
