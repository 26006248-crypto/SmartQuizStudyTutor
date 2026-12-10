package service;

/**
 * A learning milestone / badge. Achievements are calculated from saved progress each time,
 * so they can never get out of step with the data files.
 */
public class Achievement {
    private final String id;
    private final String title;
    private final String description;
    private final int progress;
    private final int target;

    public Achievement(String id, String title, String description, int progress, int target) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.progress = Math.min(progress, target);
        this.target = target;
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public int getProgress() { return progress; }
    public int getTarget() { return target; }
    public boolean isUnlocked() { return progress >= target; }

    @Override
    public String toString() {
        return (isUnlocked() ? "[UNLOCKED] " : "[" + progress + "/" + target + "] ") + title + " - " + description;
    }
}
