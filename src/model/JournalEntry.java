package model;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * One day of a student's learning journal: what they wrote, their study mood and their daily goals.
 * Goals are kept in two plain arrays (text and done) with a counter.
 */
public class JournalEntry {
    public static final int MAX_TEXT_LENGTH = 3000;
    public static final int MAX_GOALS = 20;
    public static final int MAX_GOAL_LENGTH = 120;
    /** Allowed moods; "" means no mood chosen. */
    public static final String[] MOODS = {"productive", "relaxed", "overwhelmed", "motivated"};

    private final String studentId;
    private final String date;
    private String mood = "";
    private String text = "";
    private final String[] goals = new String[MAX_GOALS];
    private final boolean[] done = new boolean[MAX_GOALS];
    private int goalCount;

    public JournalEntry(String studentId, String date) {
        if (studentId == null || studentId.trim().isEmpty()) throw new IllegalArgumentException("Student ID is required.");
        this.studentId = studentId.trim().toUpperCase();
        this.date = checkDate(date);
    }

    /** Checks a yyyy-MM-dd date and returns it in that form. */
    public static String checkDate(String date) {
        try {
            return LocalDate.parse(date == null ? "" : date.trim()).toString();
        } catch (DateTimeParseException bad) {
            throw new IllegalArgumentException("Date must look like 2026-12-08.");
        }
    }

    public String getStudentId() { return studentId; }
    public String getDate() { return date; }
    public String getMood() { return mood; }
    public String getText() { return text; }
    public int getGoalCount() { return goalCount; }
    public String getGoal(int index) { return goals[checkIndex(index)]; }
    public boolean isGoalDone(int index) { return done[checkIndex(index)]; }

    public int getGoalsDone() {
        int count = 0;
        for (int i = 0; i < goalCount; i++) if (done[i]) count++;
        return count;
    }

    public void setMood(String mood) {
        String value = mood == null ? "" : mood.trim().toLowerCase();
        if (!value.isEmpty()) {
            boolean known = false;
            for (String m : MOODS) if (m.equals(value)) known = true;
            if (!known) throw new IllegalArgumentException("Mood must be productive, relaxed, overwhelmed or motivated.");
        }
        this.mood = value;
    }

    public void setText(String text) {
        String value = text == null ? "" : text.trim();
        if (value.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("A journal entry can be up to " + MAX_TEXT_LENGTH + " characters.");
        }
        this.text = value;
    }

    public void addGoal(String goal, boolean isDone) {
        String value = goal == null ? "" : goal.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("Write the goal first.");
        if (value.length() > MAX_GOAL_LENGTH) {
            throw new IllegalArgumentException("A goal can be up to " + MAX_GOAL_LENGTH + " characters.");
        }
        if (goalCount == MAX_GOALS) throw new IllegalArgumentException("You can set up to " + MAX_GOALS + " goals a day.");
        goals[goalCount] = value;
        done[goalCount++] = isDone;
    }

    public void setGoalDone(int index, boolean isDone) { done[checkIndex(index)] = isDone; }

    /** Removes a goal and shifts the later ones down. */
    public void removeGoal(int index) {
        checkIndex(index);
        for (int i = index; i < goalCount - 1; i++) {
            goals[i] = goals[i + 1];
            done[i] = done[i + 1];
        }
        goalCount--;
        goals[goalCount] = null;
        done[goalCount] = false;
    }

    /** True when nothing is written, no mood is chosen and there are no goals. */
    public boolean isEmpty() { return text.isEmpty() && mood.isEmpty() && goalCount == 0; }

    private int checkIndex(int index) {
        if (index < 0 || index >= goalCount) throw new IllegalArgumentException("There is no goal number " + (index + 1) + ".");
        return index;
    }
}
