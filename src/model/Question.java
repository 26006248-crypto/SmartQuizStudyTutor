package model;

/**
 * Abstract parent for every quiz question (MCQ and short answer).
 * Subclasses override evaluateAnswer, getQuestionType, getAnswerKey and getOptions
 * to provide different behaviour (polymorphism).
 *
 * @author loo chia hui (original), upgraded for SmartQuiz - UM Learning Hub
 */
public abstract class Question {
    /** Question was written by an instructor for a course. */
    public static final String SOURCE_INSTRUCTOR = "INSTRUCTOR";
    /** AI practice question saved by an instructor into the shared course bank. */
    public static final String SOURCE_AI_SHARED = "AI_SHARED";
    /** Question in a student's personal bank (written by the student or AI-generated for them). */
    public static final String SOURCE_PERSONAL = "PERSONAL";

    /** Allowed difficulty values, from easiest to hardest. */
    public static final String[] DIFFICULTIES = {"EASY", "MEDIUM", "HARD"};

    private String questionId;
    private String courseCode;
    private String topic;
    private String prompt;
    private int points;
    private String difficulty = "MEDIUM";
    private String source = SOURCE_INSTRUCTOR;
    private String ownerId = "";
    private String explanation = "";
    private boolean aiGenerated;
    private String sourceRef = "";
    private String noteId = "";

    public Question(String questionId, String courseCode, String topic, String prompt, int points) {
        setQuestionId(questionId);
        setCourseCode(courseCode);
        setTopic(topic);
        setPrompt(prompt);
        setPoints(points);
    }

    public String getQuestionId() { return questionId; }

    public void setQuestionId(String questionId) {
        if (questionId == null || questionId.trim().isEmpty()) {
            throw new IllegalArgumentException("Question ID cannot be blank.");
        }
        this.questionId = questionId.trim();
    }

    public String getCourseCode() { return courseCode; }

    public void setCourseCode(String courseCode) {
        if (courseCode == null || courseCode.trim().isEmpty()) {
            throw new IllegalArgumentException("Course code cannot be blank.");
        }
        this.courseCode = courseCode.trim().toUpperCase();
    }

    public String getTopic() { return topic; }

    public void setTopic(String topic) {
        if (topic == null || topic.trim().isEmpty()) {
            throw new IllegalArgumentException("Topic cannot be blank.");
        }
        this.topic = topic.trim();
    }

    public String getPrompt() { return prompt; }

    public void setPrompt(String prompt) {
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new IllegalArgumentException("Question prompt cannot be blank.");
        }
        this.prompt = prompt.trim();
    }

    public int getPoints() { return points; }

    public void setPoints(int points) {
        if (points <= 0) {
            throw new IllegalArgumentException("Points must be greater than 0.");
        }
        this.points = points;
    }

    public String getDifficulty() { return difficulty; }

    /** Sets the difficulty; accepts EASY, MEDIUM or HARD in any letter case. */
    public void setDifficulty(String difficulty) {
        this.difficulty = normaliseDifficulty(difficulty);
    }

    public String getSource() { return source; }

    public void setSource(String source) {
        if (!SOURCE_INSTRUCTOR.equals(source) && !SOURCE_AI_SHARED.equals(source)
                && !SOURCE_PERSONAL.equals(source)) {
            throw new IllegalArgumentException("Unknown question source: " + source);
        }
        this.source = source;
    }

    public String getOwnerId() { return ownerId; }

    public void setOwnerId(String ownerId) { this.ownerId = ownerId == null ? "" : ownerId.trim(); }

    public String getExplanation() { return explanation; }

    public void setExplanation(String explanation) {
        this.explanation = explanation == null ? "" : explanation.trim();
    }

    public boolean isAiGenerated() { return aiGenerated; }

    public void setAiGenerated(boolean aiGenerated) { this.aiGenerated = aiGenerated; }

    /** Lecture-note section this question was generated from, e.g. "S3" (blank if none). */
    public String getSourceRef() { return sourceRef; }

    public void setSourceRef(String sourceRef) { this.sourceRef = sourceRef == null ? "" : sourceRef.trim().toUpperCase(); }

    /** ID of the lecture note this question was generated from (blank if none). */
    public String getNoteId() { return noteId; }

    public void setNoteId(String noteId) { this.noteId = noteId == null ? "" : noteId.trim().toUpperCase(); }

    /** True when the question lives in a student's personal bank rather than a course bank. */
    public boolean isPersonal() { return SOURCE_PERSONAL.equals(source); }

    /** Index of the difficulty in DIFFICULTIES (0 = EASY, 1 = MEDIUM, 2 = HARD). */
    public int getDifficultyLevel() {
        for (int i = 0; i < DIFFICULTIES.length; i++) {
            if (DIFFICULTIES[i].equals(difficulty)) return i;
        }
        return 1;
    }

    /** Converts user text to EASY, MEDIUM or HARD, or throws if it is not one of them. */
    public static String normaliseDifficulty(String value) {
        if (value == null || value.trim().isEmpty()) return "MEDIUM";
        String upper = value.trim().toUpperCase();
        for (String level : DIFFICULTIES) {
            if (level.equals(upper)) return level;
        }
        throw new IllegalArgumentException("Difficulty must be EASY, MEDIUM or HARD.");
    }

    /** Checks the submitted answer. Each subclass marks answers differently. */
    public abstract boolean evaluateAnswer(String userAnswer);

    /** Short type code stored in questions.txt, e.g. MCQ or SHORT. */
    public abstract String getQuestionType();

    /** The stored answer key (option letter for MCQ, accepted answer text for short answer). */
    public abstract String getAnswerKey();

    /** Human-readable correct answer shown to students after they submit. */
    public abstract String getCorrectAnswerDisplay();

    /** Options for display; short-answer questions return an empty array. */
    public String[] getOptions() { return new String[0]; }

    @Override
    public String toString() {
        return "[" + getQuestionType() + "|" + difficulty + "] " + questionId
                + " (" + courseCode + " - " + topic + ", " + points + " pts)"
                + (aiGenerated ? " [AI practice]" : "") + ": " + prompt;
    }
}
