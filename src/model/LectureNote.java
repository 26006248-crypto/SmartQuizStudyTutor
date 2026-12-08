package model;

/**
 * Lecture notes saved in "My Notes". The text is split into numbered sections (S1, S2, ...)
 * so generated questions can point to the part of the notes they came from, and the app can
 * show which sections the saved questions already cover.
 */
public class LectureNote {
    public static final int MAX_CONTENT = 20000;
    public static final int MAX_SECTIONS = 20;

    private final String noteId;
    private final String ownerId;
    private String courseCode;
    private String title;
    private final String date;
    private String content;

    public LectureNote(String noteId, String ownerId, String courseCode, String title, String date, String content) {
        if (ownerId == null || ownerId.trim().isEmpty()) throw new IllegalArgumentException("Owner is required.");
        this.noteId = noteId;
        this.ownerId = ownerId.trim().toUpperCase();
        this.date = date == null ? "" : date;
        setCourseCode(courseCode);
        setTitle(title);
        setContent(content);
    }

    public String getNoteId() { return noteId; }
    public String getOwnerId() { return ownerId; }
    public String getCourseCode() { return courseCode; }
    public String getTitle() { return title; }
    public String getDate() { return date; }
    public String getContent() { return content; }

    public void setCourseCode(String courseCode) {
        if (courseCode == null || courseCode.trim().isEmpty()) throw new IllegalArgumentException("Course code is required.");
        this.courseCode = courseCode.trim().toUpperCase();
    }

    public void setTitle(String title) {
        if (title == null || title.trim().isEmpty()) throw new IllegalArgumentException("Note title is required.");
        this.title = title.trim();
    }

    public void setContent(String content) {
        if (content == null || content.trim().isEmpty()) throw new IllegalArgumentException("Note text cannot be blank.");
        if (content.trim().length() > MAX_CONTENT) {
            throw new IllegalArgumentException("Notes can be at most " + MAX_CONTENT + " characters. Split them into parts.");
        }
        this.content = content.trim().replace("\r", "");
    }

    /**
     * Splits the notes into sections at blank lines. Very short paragraphs are joined to the
     * next one, and the last section collects the rest once MAX_SECTIONS is reached.
     */
    public String[] getSections() {
        String[] paragraphs = content.split("\\n\\s*\\n");
        String[] sections = new String[MAX_SECTIONS];
        int count = 0;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < paragraphs.length; i++) {
            String part = paragraphs[i].trim();
            if (part.isEmpty()) continue;
            if (current.length() > 0) current.append('\n');
            current.append(part);
            boolean lastSlot = count == MAX_SECTIONS - 1;
            if (current.length() >= 200 && !lastSlot) {
                sections[count++] = current.toString();
                current.setLength(0);
            }
        }
        if (current.length() > 0) {
            if (count < MAX_SECTIONS) sections[count++] = current.toString();
            else sections[count - 1] = sections[count - 1] + "\n" + current;
        }
        String[] result = new String[count];
        for (int i = 0; i < count; i++) result[i] = sections[i];
        return result;
    }

    /** First line of a section, shortened, for coverage lists. */
    public static String sectionHeadline(String section) {
        String first = section.split("\\n")[0].trim();
        return first.length() <= 70 ? first : first.substring(0, 67) + "...";
    }
}
