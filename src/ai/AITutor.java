package ai;

import model.MCQQuestion;
import model.Question;
import model.QuizAttempt;
import model.ShortAnswerQuestion;
import model.TrueFalseQuestion;

/**
 * Builds the prompts for every AI feature and turns the replies into useful results.
 * All requests are sent through AIHelper.ask, so logging and the offline fallback
 * (AIServiceException) work the same way for every feature.
 */
public class AITutor {
    public static final int MAX_GENERATED = 10;
    private static final int MAX_NOTES_CHARS = 12000;
    /** Question types accepted by the generator. */
    public static final String[] GENERATOR_TYPES = {"MCQ", "TF", "SHORT", "MIXED"};

    private final AIHelper helper;

    public AITutor(AIHelper helper) {
        this.helper = helper;
    }

    public boolean isConfigured() { return helper.isConfigured(); }

    /** Startup message about the AI key (never contains the key itself). */
    public String statusLine() { return helper.statusLine(); }

    /** Explains why the student's answer is wrong, tuned to how confident they felt. */
    public String explainMistake(Question question, String answer, int confidence) throws AIServiceException {
        StringBuilder prompt = new StringBuilder();
        prompt.append("A university student answered a practice question wrongly. Explain the mistake in at most ")
                .append("6 short sentences a beginner understands, then give one quick tip to remember it.\n")
                .append("Course: ").append(question.getCourseCode()).append("\nTopic: ").append(question.getTopic())
                .append("\nQuestion: ").append(question.getPrompt()).append('\n');
        String[] options = question.getOptions();
        for (int i = 0; i < options.length; i++) {
            prompt.append((char) ('A' + i)).append(") ").append(options[i]).append('\n');
        }
        prompt.append("Student's answer: ").append(answer)
                .append("\nCorrect answer: ").append(question.getCorrectAnswerDisplay())
                .append("\nStudent's confidence: ").append(QuizAttempt.confidenceLabel(confidence));
        if (confidence == QuizAttempt.CONFIDENCE_VERY) {
            prompt.append("\nThe student was very confident, so name the likely misconception directly.");
        }
        return helper.ask(prompt.toString());
    }

    /** Asks the AI which topics to study next, based on a knowledge-map summary. */
    public String recommendTopics(String profileLine, String knowledgeSummary) throws AIServiceException {
        String prompt = "You are a study coach. Using this student's quiz results, recommend the 3 topics they "
                + "should study next, in priority order. For each topic give one sentence on why and one concrete "
                + "15-minute study action. Keep it under 150 words.\n"
                + "Student: " + profileLine + "\nResults per topic:\n" + knowledgeSummary;
        return helper.ask(prompt);
    }

    /** Coach chat: answers a student's study question using their quiz results and recent mistakes. */
    public String coachReply(String question, String knowledgeSummary, String recentMistakes) throws AIServiceException {
        String prompt = "You are a friendly study coach for a university programming student. Answer the student's "
                + "question in under 120 words, using plain language. When it helps, refer to their own results below "
                + "and end with one concrete next action. If the question is not about studying, gently steer back to "
                + "their studies.\nResults per topic:\n" + (knowledgeSummary.isEmpty() ? "(no answers yet)\n" : knowledgeSummary)
                + "Recent wrong answers:\n" + (recentMistakes.isEmpty() ? "(none)\n" : recentMistakes)
                + "Student's question: " + question;
        return helper.ask(prompt);
    }

    /**
     * Misconception Detector: asks the AI to find the misunderstanding behind repeated or
     * confident mistakes, given a list of the student's mistake patterns.
     */
    public String analyseMisconceptions(String mistakePatterns) throws AIServiceException {
        String prompt = "You are a university tutor. Below are a student's recurring or confident wrong answers. "
                + "Identify up to 3 likely misconceptions (the wrong idea behind the mistakes, not just the right answer). "
                + "For each, give: the misconception in one sentence, why it is wrong, and one short exercise to fix it. "
                + "Keep it under 200 words.\nMistakes:\n" + mistakePatterns;
        return helper.ask(prompt);
    }

    /** Generates practice questions from a topic and/or pasted notes (notes are split into sections). */
    public GeneratedQuiz generateQuiz(String courseCode, String topic, String notes, String difficulty,
                                      String type, int count) throws AIServiceException {
        String[] sections = notes == null || notes.trim().isEmpty() ? new String[0] : splitSections(notes);
        return generateFromSections(courseCode, topic, sections, difficulty, type, count);
    }

    /**
     * Generates practice questions from numbered lecture sections (S1, S2, ...). Each question
     * reports the section it came from, which powers the Lecture Coverage Indicator.
     *
     * @param type MCQ, TF, SHORT or MIXED
     */
    public GeneratedQuiz generateFromSections(String courseCode, String topic, String[] sections, String difficulty,
                                              String type, int count) throws AIServiceException {
        if ((topic == null || topic.trim().isEmpty()) && sections.length == 0) {
            throw new IllegalArgumentException("Enter a topic or provide some lecture notes.");
        }
        if (count < 1 || count > MAX_GENERATED) {
            throw new IllegalArgumentException("Question count must be between 1 and " + MAX_GENERATED + ".");
        }
        String level = Question.normaliseDifficulty(difficulty);
        String kind = normaliseType(type);

        StringBuilder prompt = new StringBuilder();
        prompt.append("Create ").append(count).append(' ').append(level)
                .append(" practice questions for the university course ").append(courseCode).append(".\n");
        if (topic != null && !topic.trim().isEmpty()) prompt.append("Topic: ").append(topic.trim()).append('\n');
        if (kind.equals("MCQ")) prompt.append("Use only multiple-choice questions with 4 options.\n");
        else if (kind.equals("TF")) prompt.append("Use only true/false statements.\n");
        else if (kind.equals("SHORT")) prompt.append("Use only short-answer questions whose answer is 1-4 words.\n");
        else prompt.append("Mix multiple-choice (4 options), true/false and short-answer (1-4 word answer) questions.\n");
        if (sections.length > 0) {
            prompt.append("Base every question only on these lecture notes. Spread the questions across the sections ")
                    .append("so the important parts are covered:\n");
            int used = 0;
            for (int i = 0; i < sections.length && used < MAX_NOTES_CHARS; i++) {
                String text = sections[i];
                if (used + text.length() > MAX_NOTES_CHARS) text = text.substring(0, MAX_NOTES_CHARS - used);
                prompt.append("[S").append(i + 1).append("]\n").append(text).append('\n');
                used += text.length();
            }
        }
        prompt.append("Reply in EXACTLY this plain-text format with no markdown:\n")
                .append("COVERAGE: <a short summary of the key ideas the questions practise>\n")
                .append("###\nTYPE: MCQ\nTOPIC: <short topic name>\n");
        if (sections.length > 0) prompt.append("SOURCE: <section label such as S2>\n");
        prompt.append("QUESTION: <question text>\nA) <option>\nB) <option>\nC) <option>\nD) <option>\nANSWER: <letter>\n")
                .append("EXPLANATION: <one sentence>\n")
                .append("###\nTYPE: TF\nTOPIC: <short topic name>\n");
        if (sections.length > 0) prompt.append("SOURCE: <section label>\n");
        prompt.append("QUESTION: <a statement that is either true or false>\nANSWER: <True or False>\n")
                .append("EXPLANATION: <one sentence>\n")
                .append("###\nTYPE: SHORT\nTOPIC: <short topic name>\n");
        if (sections.length > 0) prompt.append("SOURCE: <section label>\n");
        prompt.append("QUESTION: <question text>\n")
                .append("ANSWER: <expected answer; separate acceptable alternatives with ;>\n")
                .append("EXPLANATION: <one sentence>\n");
        String reply = helper.ask(prompt.toString());
        GeneratedQuiz quiz = parseGeneratedQuiz(reply, courseCode, topic, level, count, sections);
        if (quiz.getCount() == 0) {
            throw new AIServiceException("The AI reply could not be turned into questions. Please try again.");
        }
        return quiz;
    }

    /** MCQ, TF, SHORT or MIXED; TRUE_FALSE and TRUEFALSE are accepted as TF. */
    public static String normaliseType(String type) {
        String kind = type == null || type.trim().isEmpty() ? "MIXED" : type.trim().toUpperCase();
        if (kind.equals("TRUE_FALSE") || kind.equals("TRUEFALSE") || kind.equals("T/F")) kind = "TF";
        for (String allowed : GENERATOR_TYPES) if (allowed.equals(kind)) return kind;
        throw new IllegalArgumentException("Question type must be MCQ, TF, SHORT or MIXED.");
    }

    /** Splits pasted notes into sections the same way saved lecture notes are split. */
    public static String[] splitSections(String notes) {
        return new model.LectureNote("TEMP", "TEMP", "TEMP", "temp", "", notes.length() > model.LectureNote.MAX_CONTENT
                ? notes.substring(0, model.LectureNote.MAX_CONTENT) : notes).getSections();
    }

    static GeneratedQuiz parseGeneratedQuiz(String reply, String courseCode, String defaultTopic,
                                            String difficulty, int maxCount) {
        return parseGeneratedQuiz(reply, courseCode, defaultTopic, difficulty, maxCount, new String[0]);
    }

    /** Reads the line-based format requested above. Badly formed questions are skipped. */
    static GeneratedQuiz parseGeneratedQuiz(String reply, String courseCode, String defaultTopic,
                                            String difficulty, int maxCount, String[] sections) {
        String[] lines = reply.replace("\r", "").split("\n");
        Question[] drafts = new Question[maxCount];
        int count = 0;
        String coverage = "";
        String type = "";
        String topic = "";
        String source = "";
        String prompt = "";
        String answer = "";
        String explanation = "";
        String[] options = new String[6];
        int optionCount = 0;
        for (int i = 0; i <= lines.length; i++) {
            String line = i < lines.length ? clean(lines[i]) : "###";
            if (line.isEmpty()) continue;
            String upper = line.toUpperCase();
            if (upper.startsWith("###")) {
                if (!prompt.isEmpty() && count < maxCount) {
                    Question q = build(count + 1, courseCode, topic.isEmpty() ? defaultTopic : topic, type,
                            prompt, options, optionCount, answer, explanation, difficulty);
                    if (q != null) {
                        q.setSourceRef(validSource(source, sections.length));
                        drafts[count++] = q;
                    }
                }
                type = "";
                topic = "";
                source = "";
                prompt = "";
                answer = "";
                explanation = "";
                optionCount = 0;
            } else if (upper.startsWith("COVERAGE:")) {
                coverage = after(line);
            } else if (upper.startsWith("TYPE:")) {
                type = after(line).toUpperCase();
            } else if (upper.startsWith("TOPIC:")) {
                topic = after(line);
            } else if (upper.startsWith("SOURCE:")) {
                source = after(line);
            } else if (upper.startsWith("QUESTION:")) {
                prompt = after(line);
            } else if (upper.startsWith("ANSWER:")) {
                answer = after(line);
            } else if (upper.startsWith("EXPLANATION:")) {
                explanation = after(line);
            } else if (line.length() > 2 && upper.charAt(0) >= 'A' && upper.charAt(0) <= 'F'
                    && (line.charAt(1) == ')' || line.charAt(1) == '.' || line.charAt(1) == ':')) {
                if (optionCount < options.length) options[optionCount++] = line.substring(2).trim();
            } else if (!prompt.isEmpty() && answer.isEmpty() && optionCount == 0) {
                prompt = prompt + " " + line; // question text that continues on the next line
            }
        }
        return new GeneratedQuiz(coverage, drafts, count, sections);
    }

    /** Keeps "S3" only if section 3 exists; accepts "S3", "s3", "[S3]" or "3". */
    private static String validSource(String source, int sectionCount) {
        String digits = source.replaceAll("[^0-9]", "");
        if (digits.isEmpty() || digits.length() > 3) return "";
        int number = Integer.parseInt(digits);
        return number >= 1 && number <= sectionCount ? "S" + number : "";
    }

    private static Question build(int number, String courseCode, String topic, String type, String prompt,
                                  String[] options, int optionCount, String answer, String explanation,
                                  String difficulty) {
        try {
            String id = "DRAFT" + number;
            String safeTopic = topic == null || topic.trim().isEmpty() ? "General" : topic.trim();
            int points = difficulty.equals("EASY") ? 5 : difficulty.equals("HARD") ? 15 : 10;
            Question q;
            if (type.equals("TF") || type.equals("TRUE/FALSE") || type.equals("TRUE_FALSE")) {
                q = new TrueFalseQuestion(id, courseCode, safeTopic, prompt, points, TrueFalseQuestion.parseValue(answer));
            } else if (optionCount >= 2 && !type.equals("SHORT")) {
                String[] exact = new String[optionCount];
                for (int i = 0; i < optionCount; i++) exact[i] = options[i];
                String letter = answer.trim().isEmpty() ? "" : answer.trim().substring(0, 1);
                q = new MCQQuestion(id, courseCode, safeTopic, prompt, points, exact, letter);
            } else if (type.equals("MCQ") || optionCount > 0) {
                return null; // an MCQ without enough options is unusable, so skip it
            } else {
                q = new ShortAnswerQuestion(id, courseCode, safeTopic, prompt, points, answer);
            }
            q.setDifficulty(difficulty);
            q.setExplanation(explanation);
            q.setAiGenerated(true);
            return q;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /** Removes markdown bold markers and bullet characters the AI sometimes adds. */
    private static String clean(String line) {
        String value = line.replace("**", "").trim();
        if (value.startsWith("- ") || value.startsWith("* ")) value = value.substring(2).trim();
        return value;
    }

    private static String after(String line) {
        return line.substring(line.indexOf(':') + 1).trim();
    }
}
