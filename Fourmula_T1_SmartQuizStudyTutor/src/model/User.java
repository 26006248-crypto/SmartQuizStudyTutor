package model;

/**
 * Abstract parent for every account. Student and Instructor override the abstract
 * methods to describe their own role and permissions.
 *
 * @author loo chia hui (original), upgraded for SmartQuiz - UM Learning Hub
 */
public abstract class User {
    public static final int MAX_BIO_LENGTH = 320;

    private String userId;
    private String name;
    private String bio = "";
    private String email = "";
    private String passwordHash = "";   // PBKDF2 hash, never the password itself
    private String googleId = "";       // Google account ID ("sub") when the user signs in with Google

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

    /** Personal bio or learning motto shown on the Dashboard (may be empty). */
    public String getBio() { return bio; }

    public void setBio(String bio) {
        String text = bio == null ? "" : bio.trim();
        if (text.length() > MAX_BIO_LENGTH) {
            throw new IllegalArgumentException("Bio must be " + MAX_BIO_LENGTH + " characters or fewer.");
        }
        this.bio = text;
    }

    public String getEmail() { return email; }

    /** Optional login email; stored in lower case. */
    public void setEmail(String email) {
        String text = email == null ? "" : email.trim().toLowerCase();
        if (!text.isEmpty() && (text.length() > 120 || text.indexOf('@') <= 0 || text.indexOf('|') >= 0
                || text.indexOf(' ') >= 0 || text.lastIndexOf('.') < text.indexOf('@'))) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        this.email = text;
    }

    public String getPasswordHash() { return passwordHash; }

    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash == null ? "" : passwordHash.trim(); }

    public String getGoogleId() { return googleId; }

    public void setGoogleId(String googleId) { this.googleId = googleId == null ? "" : googleId.trim(); }

    public boolean hasPassword() { return !passwordHash.isEmpty(); }

    /**
     * True when the account is protected by a password or a Google sign-in. Older demo accounts
     * without either can still be opened with the user ID alone.
     */
    public boolean hasCredentials() { return hasPassword() || !googleId.isEmpty(); }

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
