package model;

/**
 * Student account with a personalised UM profile. Faculty and programme are free text,
 * so any faculty or programme can be used without changing the code.
 *
 * @author loo chia hui (original), upgraded for SmartQuiz - UM Learning Hub
 */
public class Student extends User {
    private String matricNumber = "";
    private String faculty = "";
    private String programme = "";
    private int year = 1;
    private int semester = 1;

    public Student(String userId, String name) {
        super(userId, name);
    }

    public Student(String userId, String name, String matricNumber, String faculty,
                   String programme, int year, int semester) {
        super(userId, name);
        setMatricNumber(matricNumber);
        setFaculty(faculty);
        setProgramme(programme);
        setYear(year);
        setSemester(semester);
    }

    public String getMatricNumber() { return matricNumber; }

    public void setMatricNumber(String matricNumber) {
        this.matricNumber = matricNumber == null ? "" : matricNumber.trim().toUpperCase();
    }

    public String getFaculty() { return faculty; }

    public void setFaculty(String faculty) { this.faculty = faculty == null ? "" : faculty.trim(); }

    public String getProgramme() { return programme; }

    public void setProgramme(String programme) { this.programme = programme == null ? "" : programme.trim(); }

    public int getYear() { return year; }

    public void setYear(int year) {
        if (year < 1 || year > 7) throw new IllegalArgumentException("Year must be between 1 and 7.");
        this.year = year;
    }

    public int getSemester() { return semester; }

    public void setSemester(int semester) {
        if (semester < 1 || semester > 3) throw new IllegalArgumentException("Semester must be 1, 2 or 3.");
        this.semester = semester;
    }

    @Override
    public String getRole() { return "STUDENT"; }

    @Override
    public String getRoleSummary() {
        String profile = faculty.isEmpty() ? "" : " - " + faculty
                + (programme.isEmpty() ? "" : ", " + programme) + ", Year " + year + " Sem " + semester;
        return "Student (" + getUserId() + "): " + getName() + profile;
    }

    @Override
    public boolean canManageQuestions() { return false; }
}
