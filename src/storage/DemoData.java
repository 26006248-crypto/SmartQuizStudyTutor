package storage;

import model.Course;
import model.Instructor;
import model.MCQQuestion;
import model.Question;
import model.QuizManager;
import model.ShortAnswerQuestion;
import model.Student;

/**
 * Sample accounts and questions written to the data files on the very first run only,
 * so the app can be demonstrated immediately. After that, everything comes from the .txt files.
 */
final class DemoData {
    private DemoData() { }

    static void seed(QuizManager manager) {
        try {
            manager.addUser(new Student("S001", "Demo Student", "U2600001",
                    "Faculty of Computer Science and Information Technology", "Software Engineering", 1, 1));
            manager.addUser(new Instructor("I001", "Demo Instructor", "Department of Software Engineering"));
            manager.addCourse(new Course("S001", "WIX1002", "Fundamentals of Programming", 1));

            mcq(manager, "Q001", "Arrays", "EASY", 5, "What is the starting index of a Java array?",
                    new String[]{"0", "1", "-1"}, "A", "Java arrays are zero-indexed, so the first element is a[0].");
            mcq(manager, "Q002", "Arrays", "MEDIUM", 10,
                    "What is the last valid index in an array a of length greater than zero?",
                    new String[]{"0", "a.length - 1", "a.length"}, "B",
                    "Indexes run from 0 to a.length - 1; a[a.length] throws ArrayIndexOutOfBoundsException.");
            mcq(manager, "Q003", "Arrays", "HARD", 15,
                    "After int[] b = a; b[0] = 9; what is a[0]?",
                    new String[]{"Unchanged", "9", "Compile error"}, "B",
                    "b and a refer to the same array object, so changing b[0] also changes a[0].");
            shortAnswer(manager, "Q004", "Loops", "EASY", 5,
                    "Which Java loop checks its condition after executing the loop body?", "do-while;do while",
                    "A do-while loop always runs its body at least once before checking the condition.");
            mcq(manager, "Q005", "Loops", "MEDIUM", 10, "How many times does for (int i = 0; i < 5; i += 2) run?",
                    new String[]{"2", "3", "5"}, "B", "i takes the values 0, 2 and 4, so the body runs 3 times.");
            mcq(manager, "Q006", "Loops", "HARD", 15,
                    "Which keyword skips the rest of the current loop iteration?",
                    new String[]{"break", "return", "continue"}, "C",
                    "continue jumps to the next iteration; break leaves the loop completely.");
            mcq(manager, "Q007", "Selection", "EASY", 5, "Which operator compares two int values for equality?",
                    new String[]{"=", "==", "equals"}, "B", "= assigns a value; == compares primitive values.");
            shortAnswer(manager, "Q008", "Selection", "MEDIUM", 10,
                    "Which keyword stops a switch case from falling through to the next case?", "break",
                    "Without break, execution continues into the next case label.");
            mcq(manager, "Q009", "Classes", "MEDIUM", 10, "Which keyword creates a new object?",
                    new String[]{"class", "new", "this"}, "B", "new allocates an object and calls its constructor.");
            mcq(manager, "Q010", "Classes", "HARD", 15,
                    "A subclass method with the same signature as its parent's method is an example of...",
                    new String[]{"Overloading", "Overriding", "Encapsulation"}, "B",
                    "Overriding replaces inherited behaviour; overloading uses a different parameter list.");
            mcq(manager, "Q011", "Strings", "MEDIUM", 10, "Which method compares two Strings by their content?",
                    new String[]{"==", "equals", "compare"}, "B", "== compares references; equals compares characters.");
            shortAnswer(manager, "Q012", "Methods", "EASY", 5,
                    "Which return type is used by a method that returns nothing?", "void",
                    "void means the method does not return a value.");
        } catch (Exception failure) {
            throw new IllegalStateException("Demo data is invalid: " + failure.getMessage(), failure);
        }
    }

    private static void mcq(QuizManager manager, String id, String topic, String difficulty, int points,
                            String prompt, String[] options, String answer, String explanation) throws Exception {
        Question q = new MCQQuestion(id, "WIX1002", topic, prompt, points, options, answer);
        finish(manager, q, difficulty, explanation);
    }

    private static void shortAnswer(QuizManager manager, String id, String topic, String difficulty, int points,
                                    String prompt, String answer, String explanation) throws Exception {
        Question q = new ShortAnswerQuestion(id, "WIX1002", topic, prompt, points, answer);
        finish(manager, q, difficulty, explanation);
    }

    private static void finish(QuizManager manager, Question q, String difficulty, String explanation)
            throws Exception {
        q.setDifficulty(difficulty);
        q.setSource(Question.SOURCE_INSTRUCTOR);
        q.setOwnerId("I001");
        q.setExplanation(explanation);
        manager.addQuestion(q);
    }
}
