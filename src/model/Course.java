package model;

/**
 * A course in a student's "My Courses" list. Courses are entered by the student, so
 * any UM course from any faculty works without hard-coding.
 */
public class Course {
    private String studentId;
    private String courseCode;
    private String courseName;
    private int semester;
    private String examDate = "";

    public Course(String studentId, String courseCode, String courseName, int semester) {
        if (studentId == null || studentId.trim().isEmpty()) {
            throw new IllegalArgumentException("Student ID cannot be blank.");
        }
        this.studentId = studentId.trim().toUpperCase();
        setCourseCode(courseCode);
        setCourseName(courseName);
        setSemester(semester);
    }

    public String getStudentId() { return studentId; }

    public String getCourseCode() { return courseCode; }

    public void setCourseCode(String courseCode) {
        if (courseCode == null || courseCode.trim().isEmpty()) {
            throw new IllegalArgumentException("Course code cannot be blank.");
        }
        this.courseCode = courseCode.trim().toUpperCase();
    }

    public String getCourseName() { return courseName; }

    public void setCourseName(String courseName) {
        this.courseName = courseName == null || courseName.trim().isEmpty() ? courseCode : courseName.trim();
    }

    public int getSemester() { return semester; }

    public void setSemester(int semester) {
        if (semester < 1 || semester > 3) throw new IllegalArgumentException("Semester must be 1, 2 or 3.");
        this.semester = semester;
    }

    /** Optional exam date in yyyy-MM-dd format, used for the exam countdown. */
    public String getExamDate() { return examDate; }

    public void setExamDate(String examDate) {
        if (examDate == null || examDate.trim().isEmpty()) {
            this.examDate = "";
            return;
        }
        try {
            java.time.LocalDate.parse(examDate.trim());
        } catch (java.time.format.DateTimeParseException failure) {
            throw new IllegalArgumentException("Exam date must look like 2027-01-20.");
        }
        this.examDate = examDate.trim();
    }

    @Override
    public String toString() {
        return courseCode + " - " + courseName + " (Sem " + semester + ")"
                + (examDate.isEmpty() ? "" : " exam " + examDate);
    }
}
