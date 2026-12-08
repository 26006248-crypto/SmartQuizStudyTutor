package model;

/**
 * Abstract parent for every account. Student and Instructor override the abstract
 * methods to describe their own role and permissions.
 *
 * @author loo chia hui (original), upgraded for SmartQuiz - UM Learning Hub
 */
public abstract class User {
    private String userId;
    private String name;

    public User(String userId, String name) {
        setUserId(userId);
        setName(name);
    }

    public String getUserId() { return userId; }

    public void setUserId(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            throw new IllegalArgumentException("User ID cannot be blank.");
        }
        if (userId.indexOf('|') >= 0) {
            throw new IllegalArgumentException("User ID cannot contain '|'.");
        }
        this.userId = userId.trim().toUpperCase();
    }

    public String getName() { return name; }

    public void setName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Name cannot be blank.");
        }
        this.name = name.trim();
    }

    /** "STUDENT" or "INSTRUCTOR"; stored as the first field in users.txt. */
    public abstract String getRole();

    /** One-line description of the account for menus and reports. */
    public abstract String getRoleSummary();

    /** Whether the user may add, edit and delete questions in course banks. */
    public abstract boolean canManageQuestions();

    @Override
    public String toString() { return getRoleSummary(); }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof User)) return false;
        return userId.equals(((User) obj).userId);
    }

    @Override
    public int hashCode() { return userId.hashCode(); }
}
