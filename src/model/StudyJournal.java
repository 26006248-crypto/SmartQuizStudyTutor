package model;

/**
 * Stores every learning-journal day in a plain array with a counter (no collections),
 * like QuizManager and SocialManager.
 */
public class StudyJournal {
    public static final int MAX_ENTRIES = 20000;

    private final JournalEntry[] entries = new JournalEntry[MAX_ENTRIES];
    private int count;

    /** Adds a loaded or new entry. A second entry for the same student and day is refused. */
    public void add(JournalEntry entry) throws DuplicateRecordException, StorageFullException {
        if (find(entry.getStudentId(), entry.getDate()) != null) {
            throw new DuplicateRecordException("There is already a journal entry for " + entry.getDate() + ".");
        }
        if (count == entries.length) throw new StorageFullException("Journal storage is full.");
        entries[count++] = entry;
    }

    /** Linear search; null when the student has nothing for that day. */
    public JournalEntry find(String studentId, String date) {
        for (int i = 0; i < count; i++) {
            if (entries[i].getStudentId().equalsIgnoreCase(studentId) && entries[i].getDate().equals(date)) return entries[i];
        }
        return null;
    }

    public void remove(JournalEntry entry) {
        for (int i = 0; i < count; i++) {
            if (entries[i] == entry) {
                for (int k = i; k < count - 1; k++) entries[k] = entries[k + 1];
                entries[--count] = null;
                return;
            }
        }
    }

    /** One student's days, newest first (insertion sort on the yyyy-MM-dd date). */
    public JournalEntry[] forStudent(String studentId) {
        JournalEntry[] found = new JournalEntry[count];
        int n = 0;
        for (int i = 0; i < count; i++) if (entries[i].getStudentId().equalsIgnoreCase(studentId)) found[n++] = entries[i];
        JournalEntry[] result = new JournalEntry[n];
        for (int i = 0; i < n; i++) {
            JournalEntry next = found[i];
            int j = i - 1;
            while (j >= 0 && result[j].getDate().compareTo(next.getDate()) < 0) {
                result[j + 1] = result[j];
                j--;
            }
            result[j + 1] = next;
        }
        return result;
    }

    public JournalEntry[] getEntries() { return entries; }
    public int getCount() { return count; }
}
