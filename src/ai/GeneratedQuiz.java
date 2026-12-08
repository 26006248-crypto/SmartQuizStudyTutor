package ai;

import model.LectureNote;
import model.Question;

/**
 * Result of the AI Quiz Generator: a short topic summary, the draft questions (not yet saved)
 * and the lecture sections they were based on. Drafts are kept in a plain array with a counter
 * so the user can preview, edit or remove them before saving.
 * The Lecture Coverage Indicator shows which sections the remaining drafts cover.
 */
public class GeneratedQuiz {
    public static final String DISCLAIMER =
            "AI practice questions - not an official Universiti Malaya exam paper. Check answers with your notes.";

    private final String coverageSummary;
    private final Question[] drafts;
    private int count;
    private final String[] sections;
    private String noteId = "";

    public GeneratedQuiz(String coverageSummary, Question[] drafts, int count) {
        this(coverageSummary, drafts, count, new String[0]);
    }

    public GeneratedQuiz(String coverageSummary, Question[] drafts, int count, String[] sections) {
        this.coverageSummary = coverageSummary == null ? "" : coverageSummary;
        this.drafts = drafts;
        this.count = count;
        this.sections = sections == null ? new String[0] : sections;
    }

    /** AI's short summary of the topic / what the questions cover. */
    public String getCoverageSummary() { return coverageSummary; }

    public int getCount() { return count; }

    /** Lecture note the quiz was generated from (blank for a topic or pasted notes). */
    public String getNoteId() { return noteId; }

    void setNoteId(String noteId) { this.noteId = noteId == null ? "" : noteId; }

    /** Links every draft to the note it came from. */
    public void linkToNote(String noteId) {
        setNoteId(noteId);
        for (int i = 0; i < count; i++) drafts[i].setNoteId(noteId);
    }

    public Question getDraft(int index) {
        if (index < 0 || index >= count) throw new IllegalArgumentException("No draft number " + (index + 1) + ".");
        return drafts[index];
    }

    public void setDraft(int index, Question question) {
        if (index < 0 || index >= count) throw new IllegalArgumentException("No draft number " + (index + 1) + ".");
        drafts[index] = question;
    }

    /** Removes one draft by shifting the rest left. */
    public void removeDraft(int index) {
        if (index < 0 || index >= count) throw new IllegalArgumentException("No draft number " + (index + 1) + ".");
        for (int i = index; i < count - 1; i++) drafts[i] = drafts[i + 1];
        drafts[--count] = null;
    }

    /** The remaining drafts as an exactly sized array. */
    public Question[] getDrafts() {
        Question[] result = new Question[count];
        for (int i = 0; i < count; i++) result[i] = drafts[i];
        return result;
    }

    // ------------------------------------------------- lecture coverage indicator

    public int getSectionCount() { return sections.length; }

    public String getSectionHeadline(int index) { return LectureNote.sectionHeadline(sections[index]); }

    /** Whether at least one remaining draft was generated from section index (0-based, i.e. S1 = 0). */
    public boolean isSectionCovered(int index) {
        String ref = "S" + (index + 1);
        for (int i = 0; i < count; i++) if (drafts[i].getSourceRef().equalsIgnoreCase(ref)) return true;
        return false;
    }

    public int getCoveredSectionCount() {
        int covered = 0;
        for (int i = 0; i < sections.length; i++) if (isSectionCovered(i)) covered++;
        return covered;
    }

    public double getCoveragePercent() {
        return sections.length == 0 ? 0 : getCoveredSectionCount() * 100.0 / sections.length;
    }
}
