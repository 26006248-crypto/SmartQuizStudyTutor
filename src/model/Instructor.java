package model;

/**
 * Instructor account. Instructors manage the shared course question banks and
 * can view class-wide reports.
 *
 * @author loo chia hui (original), upgraded for SmartQuiz - UM Learning Hub
 */
public class Instructor extends User {
    private String department = "";

    public Instructor(String userId, String name) {
        super(userId, name);
    }

    public Instructor(String userId, String name, String department) {
        super(userId, name);
        setDepartment(department);
    }

    public String getDepartment() { return department; }

    public void setDepartment(String department) { this.department = department == null ? "" : department.trim(); }

    @Override
    public String getRole() { return "INSTRUCTOR"; }

    @Override
    public String getRoleSummary() {
        return "Instructor (" + getUserId() + "): " + getName()
                + (department.isEmpty() ? "" : " - " + department);
    }

    @Override
    public boolean canManageQuestions() { return true; }
}
