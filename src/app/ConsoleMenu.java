package app;

import ai.AIServiceException;
import ai.GeneratedQuiz;
import java.util.Scanner;
import model.Course;
import model.ForumReply;
import model.ForumThread;
import model.Friendship;
import model.LectureNote;
import model.MCQQuestion;
import model.Question;
import model.QuizAttempt;
import model.QuizSession;
import model.ShortAnswerQuestion;
import model.Student;
import model.StudyLog;
import model.TrueFalseQuestion;
import model.User;
import service.AIResult;
import service.Achievement;
import service.AnswerResult;
import service.FriendSpark;
import service.LearningHub;
import service.MistakePattern;
import service.SocialService;
import service.StudentDashboard;
import service.StudyBuddy;
import service.TimelineDay;
import service.TopicStat;

/**
 * Text menu (Scanner) for every user role. Invalid input is caught and the user is asked
 * again, so the program never crashes on bad input.
 */
public class ConsoleMenu {
    private final LearningHub hub;
    private final ApiServer api;
    private final Scanner in;

    public ConsoleMenu(LearningHub hub, ApiServer api, Scanner in) {
        this.hub = hub;
        this.api = api;
        this.in = in;
    }

    /** Main menu loop; returns when the user chooses Exit. */
    public void run() {
        System.out.println("==============================================");
        System.out.println("   SmartQuiz - UM Learning Hub");
        System.out.println("   Personalised quizzes and study tracking for UM students");
        System.out.println("==============================================");
        if (!hub.isAiConfigured()) {
            System.out.println("Note: AI is offline (no API key in config.txt). AI features will use built-in fallbacks.");
        }
        while (true) {
            System.out.println("\n--- Main menu ---");
            System.out.println("1. Log in");
            System.out.println("2. Register as a new student");
            System.out.println("3. " + (api.isRunning() ? "Stop" : "Start") + " web API server (http://localhost:" + api.getPort() + ")");
            System.out.println("0. Exit");
            int choice = readInt("Choose", 0, 3);
            try {
                if (choice == 0) {
                    api.stop();
                    System.out.println("Goodbye! All data is saved in the data folder.");
                    return;
                } else if (choice == 1) {
                    User user = hub.login(readText("User ID (demo: S001 student, I001 instructor)"));
                    System.out.println("Welcome, " + user.getName() + "!");
                    if (user.canManageQuestions()) instructorMenu(user);
                    else studentMenu((Student) user);
                } else if (choice == 2) {
                    register();
                } else {
                    toggleServer();
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private void toggleServer() throws java.io.IOException {
        if (api.isRunning()) {
            api.stop();
            System.out.println("API server stopped.");
        } else {
            api.start();
            System.out.println("API server running at http://localhost:" + api.getPort() + "/api/health");
        }
    }

    private void register() throws Exception {
        System.out.println("\n--- New student profile ---");
        String id = readText("Choose a user ID (e.g. your matric number)");
        String name = readText("Full name");
        String matric = readText("Matric number");
        String faculty = readText("Faculty (e.g. Faculty of Engineering)");
        String programme = readText("Programme (e.g. Bachelor of Accounting)");
        int year = readInt("Year of study", 1, 7);
        int semester = readInt("Semester", 1, 3);
        Student student = hub.registerStudent(id, name, matric, faculty, programme, year, semester);
        System.out.println("Registered " + student.getRoleSummary() + ". You can log in with " + student.getUserId() + ".");
    }

    // ================================================================ student

    private void studentMenu(Student student) {
        String id = student.getUserId();
        while (true) {
            System.out.println("\n--- Student menu (" + student.getName() + ") ---");
            System.out.println(" 1. Dashboard (level, streak, exam countdown)");
            System.out.println(" 2. My profile");
            System.out.println(" 3. My courses");
            System.out.println(" 4. Adaptive quiz");
            System.out.println(" 5. AI quiz generator (from topic or lecture notes)");
            System.out.println(" 6. My personal question bank");
            System.out.println(" 7. Mistake notebook");
            System.out.println(" 8. Log a study session");
            System.out.println(" 9. Knowledge map");
            System.out.println("10. AI study recommendations");
            System.out.println("11. Generate my performance report (report.txt)");
            System.out.println("12. Quiz history");
            System.out.println("13. Exam simulator (timed)");
            System.out.println("14. My lecture notes (notes -> quiz, coverage)");
            System.out.println("15. Achievements and learning timeline");
            System.out.println("16. Misconception detector");
            System.out.println("17. Study Sparks (friend streaks, study buddies)");
            System.out.println("18. Course forum (ask, answer, bounties)");
            System.out.println(" 0. Log out");
            int choice = readInt("Choose", 0, 18);
            if (choice == 0) return;
            try {
                switch (choice) {
                    case 1: showDashboard(id); break;
                    case 2: editProfile(student); break;
                    case 3: manageCourses(id); break;
                    case 4: adaptiveQuiz(id); break;
                    case 5: aiGenerator(id); break;
                    case 6: personalBank(id); break;
                    case 7: mistakeNotebook(id); break;
                    case 8: logStudy(id); break;
                    case 9: showKnowledgeMap(hub.knowledgeMap(id)); break;
                    case 10: printAI(hub.recommendTopics(id)); break;
                    case 12: quizHistory(id); break;
                    case 13: examSimulator(id); break;
                    case 14: myNotes(id); break;
                    case 15: journey(id); break;
                    case 16: misconceptions(id); break;
                    case 17: studySparks(id); break;
                    case 18: forum(id); break;
                    default:
                        String[] report = hub.studentReport(id);
                        System.out.println(report[0]);
                        System.out.println("Saved to " + report[1]);
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private void showDashboard(String id) throws Exception {
        StudentDashboard d = hub.dashboard(id);
        System.out.println("\n=== Dashboard ===");
        System.out.printf("Level %d - %s | %d XP (%d XP to next level)%n", d.level, d.levelTitle, d.experience, d.xpToNextLevel);
        System.out.printf("Streak: %d day(s) %s%n", d.streakDays, d.activeToday ? "- done for today!" : "- study today to keep it alive!");
        System.out.printf("Answered %d, correct %d (%.0f%%) | Study time %d min, focus %.0f/100%n",
                d.attempts, d.correct, d.accuracy(), d.studyMinutes, d.averageFocus);
        System.out.printf("Insights: %d strong, %d guessing, %d misconception, %d knowledge gap%n",
                d.strongUnderstanding, d.possibleGuessing, d.possibleMisconception, d.knowledgeGap);
        System.out.printf("Longest streak %d day(s) | Quizzes completed %d | Recurring mistakes %d%n",
                d.longestStreak, d.quizzesCompleted, d.recurringMistakes);
        System.out.printf("Study Sparks: %d friend(s), best shared streak %d | Forum helpful points %d | Achievements %d/%d%n",
                d.friendCount, d.bestSharedStreak, d.helpfulPoints, d.achievementsUnlocked, d.achievementsTotal);
        for (String exam : d.examCountdowns) System.out.println("Exam: " + exam);
        if (!d.nextStep.isEmpty()) System.out.println("Next step: " + d.nextStep);
        if (d.weakTopics.length > 0) {
            System.out.println("Weak topics to practise:");
            for (TopicStat stat : d.weakTopics) System.out.println("  - " + stat.summary());
        }
    }

    private void editProfile(Student s) throws Exception {
        System.out.println("\n" + s.getRoleSummary() + " | Matric " + s.getMatricNumber());
        if (!readYesNo("Edit profile?")) return;
        System.out.println("Press Enter to keep the current value.");
        String name = readOptional("Name [" + s.getName() + "]");
        String matric = readOptional("Matric [" + s.getMatricNumber() + "]");
        String faculty = readOptional("Faculty [" + s.getFaculty() + "]");
        String programme = readOptional("Programme [" + s.getProgramme() + "]");
        int year = readOptionalInt("Year [" + s.getYear() + "]", 1, 7);
        int semester = readOptionalInt("Semester [" + s.getSemester() + "]", 1, 3);
        hub.updateProfile(s.getUserId(), name, matric, faculty, programme, year, semester);
        System.out.println("Profile saved.");
    }

    private void manageCourses(String id) throws Exception {
        while (true) {
            Course[] courses = hub.myCourses(id);
            System.out.println("\n--- My courses ---");
            if (courses.length == 0) System.out.println("(none yet)");
            for (int i = 0; i < courses.length; i++) System.out.println((i + 1) + ". " + courses[i]);
            System.out.println("a) Add  e) Edit / set exam date  r) Remove  b) Back");
            String choice = readText("Choose").toLowerCase();
            try {
                if (choice.equals("b")) return;
                if (choice.equals("a")) {
                    String code = readText("Course code (e.g. WIX1002)");
                    String name = readText("Course name");
                    int sem = readInt("Semester", 1, 3);
                    String exam = readOptional("Exam date yyyy-mm-dd (optional)");
                    hub.addCourse(id, code, name, sem, exam);
                    System.out.println("Course added.");
                } else if (choice.equals("e") || choice.equals("r")) {
                    if (courses.length == 0) continue;
                    Course c = courses[readInt("Course number", 1, courses.length) - 1];
                    if (choice.equals("r")) {
                        if (readYesNo("Remove " + c.getCourseCode() + "?")) hub.removeCourse(id, c.getCourseCode());
                    } else {
                        String name = readOptional("Name [" + c.getCourseName() + "]");
                        String exam = readOptional("Exam date yyyy-mm-dd [" + c.getExamDate() + "] (type - to clear)");
                        hub.updateCourse(id, c.getCourseCode(), name, 0,
                                exam.equals("-") ? "" : exam.isEmpty() ? null : exam);
                        System.out.println("Course updated.");
                    }
                } else {
                    System.out.println("Please choose a, e, r or b.");
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private String chooseCourse(String id) throws Exception {
        Course[] courses = hub.myCourses(id);
        for (int i = 0; i < courses.length; i++) System.out.println((i + 1) + ". " + courses[i].getCourseCode()
                + " - " + courses[i].getCourseName());
        String answer = readText(courses.length == 0 ? "Course code" : "Course number or code");
        try {
            int number = Integer.parseInt(answer);
            if (number >= 1 && number <= courses.length) return courses[number - 1].getCourseCode();
        } catch (NumberFormatException typedCode) {
            // the student typed a course code instead of a number
        }
        return answer.toUpperCase();
    }

    private void adaptiveQuiz(String id) throws Exception {
        System.out.println("\n--- Adaptive quiz ---");
        String course = chooseCourse(id);
        String topic = readOptional("Topic (optional, Enter for all topics)");
        int total = readInt("How many questions", 1, 20);
        QuizSession session;
        try {
            session = hub.startQuiz(id, course, topic, total, QuizSession.PRACTICE, 0);
        } catch (model.InvalidInputException none) {
            System.out.println(none.getMessage());
            return;
        }
        int number = 0;
        while (true) {
            Question q = hub.nextInSession(id, session.getSessionId());
            if (q == null) break;
            number++;
            printQuestion(q, number, session.getPlannedCount());
            String answer = readAnswer(q);
            int confidence = readConfidence();
            AnswerResult r = hub.submitAnswer(id, q.getQuestionId(), answer, confidence, session.getSessionId());
            System.out.println(r.isCorrect() ? "Correct! +" + (int) r.getEarned() : "Not quite. Correct answer: " + r.getCorrectAnswer());
            System.out.println("Insight: " + r.getInsight());
            if (!r.isCorrect() && readYesNo("Ask the AI tutor to explain?")) {
                printAI(hub.explainMistake(id, q.getQuestionId(), answer, confidence));
            } else if (!r.getExplanation().isEmpty()) {
                System.out.println("Why: " + r.getExplanation());
            }
            if (number < session.getPlannedCount() && !readYesNo("Next question?")) break;
        }
        session = hub.finishQuiz(id, session.getSessionId());
        if (session.getAnswered() == 0) System.out.println("No more questions available.");
        else System.out.printf("%nQuiz %s finished: %d/%d correct, %.0f / %.0f points (%.0f%%).%n", session.getSessionId(),
                session.getCorrect(), session.getAnswered(), session.getEarned(), session.getMaximum(), session.getScorePercent());
    }

    private void printQuestion(Question q, int number, int total) {
        System.out.printf("%nQ%d/%d  [%s | %s | %s | %d pts]%s%n", number, total, q.getCourseCode(), q.getTopic(),
                q.getDifficulty(), q.getPoints(), q.isAiGenerated() ? " (AI practice question)" : "");
        System.out.println(q.getPrompt());
        if (q instanceof MCQQuestion) {
            for (int i = 0; i < q.getOptions().length; i++) System.out.println("   " + ((MCQQuestion) q).getLabelledOption(i));
        }
    }

    private String readAnswer(Question q) {
        return q instanceof MCQQuestion ? readLetter(q.getOptions().length) : readText("Your answer");
    }

    private int readConfidence() {
        System.out.println("How confident are you? 1) Not sure  2) Somewhat confident  3) Very confident");
        return readInt("Confidence", 1, 3);
    }

    /** AI Exam Simulator: fixed timed paper, no feedback until the end. */
    private void examSimulator(String id) throws Exception {
        System.out.println("\n--- Exam simulator ---");
        String course = chooseCourse(id);
        String topic = readOptional("Topic (optional, Enter for the whole course)");
        int count = readInt("Number of questions", 1, QuizSession.MAX_QUESTIONS);
        int minutes = readInt("Time limit in minutes", 1, 300);
        QuizSession session = hub.startQuiz(id, course, topic, count, QuizSession.EXAM, minutes);
        System.out.println("Exam " + session.getSessionId() + " started: " + session.getPlannedCount()
                + " question(s), finish by " + session.getDeadline().replace('T', ' ') + ". Results are shown at the end.");
        int number = 0;
        while (true) {
            Question q = hub.nextInSession(id, session.getSessionId());
            if (q == null) break;
            number++;
            long left = LearningHub.secondsLeft(session);
            System.out.printf("%n(Time left: %d min %02d s)", left / 60, left % 60);
            printQuestion(q, number, session.getPlannedCount());
            String answer = readAnswer(q);
            try {
                hub.submitAnswer(id, q.getQuestionId(), answer, readConfidence(), session.getSessionId());
            } catch (model.InvalidInputException timeUp) {
                System.out.println(timeUp.getMessage());
                break;
            }
            if (number < session.getPlannedCount() && !readYesNo("Next question? (n = submit the exam now)")) break;
        }
        session = hub.finishQuiz(id, session.getSessionId());
        showSessionResult(id, session);
    }

    private void showSessionResult(String id, QuizSession s) throws Exception {
        System.out.printf("%n=== %s %s | %s%s ===%n", s.getMode(), s.getSessionId(), s.getCourseCode(),
                s.getTopic().isEmpty() ? "" : " / " + s.getTopic());
        System.out.printf("Score: %d/%d correct, %.0f / %.0f points (%.0f%%)%n", s.getCorrect(), s.getAnswered(),
                s.getEarned(), s.getMaximum(), s.getScorePercent());
        for (QuizAttempt a : hub.sessionAttempts(id, s.getSessionId())) {
            String correct;
            try {
                correct = hub.findQuestion(a.getQuestionId()).getCorrectAnswerDisplay();
            } catch (Exception deleted) {
                correct = "-";
            }
            System.out.printf("  %s %s: you said '%s' -> %s%s%n", a.isCorrect() ? "[OK]" : "[X] ", a.getQuestionId(),
                    a.getSubmittedAnswer(), a.isCorrect() ? "correct" : "correct answer " + correct,
                    a.isCorrect() ? "" : " (" + a.getInsight() + ")");
        }
    }

    private void quizHistory(String id) throws Exception {
        QuizSession[] list = hub.quizHistory(id);
        System.out.println("\n--- Quiz history (" + list.length + ") ---");
        if (list.length == 0) {
            System.out.println("No quizzes yet.");
            return;
        }
        for (int i = 0; i < list.length; i++) {
            QuizSession s = list[i];
            boolean hidden = s.isExam() && !s.isFinished();
            System.out.printf("%d. %s %s %-8s %s%s | %d/%d answered | %s%n", i + 1, s.getDate(), s.getSessionId(), s.getMode(),
                    s.getCourseCode(), s.getTopic().isEmpty() ? "" : " / " + s.getTopic(), s.getAnswered(), s.getPlannedCount(),
                    hidden ? "in progress" : String.format("%.0f%%", s.getScorePercent()));
        }
        int pick = readOptionalInt("Quiz number to see details (Enter to go back)", 1, list.length);
        if (pick > 0) {
            QuizSession s = list[pick - 1];
            if (s.isExam() && !s.isFinished()) System.out.println("This exam is still running - results appear once it ends.");
            else showSessionResult(id, s);
        }
    }

    // ---------------------------------------------------------------- My notes

    private void myNotes(String userId) throws Exception {
        while (true) {
            LectureNote[] notes = hub.myNotes(userId);
            System.out.println("\n--- My lecture notes (" + notes.length + ") ---");
            for (int i = 0; i < notes.length; i++) {
                System.out.printf("%d. %s %s [%s] %s (%d section(s))%n", i + 1, notes[i].getNoteId(), notes[i].getDate(),
                        notes[i].getCourseCode(), notes[i].getTitle(), notes[i].getSections().length);
            }
            System.out.println("a) Add note  g) Generate quiz from a note  c) Coverage  v) View  d) Delete  b) Back");
            String choice = readText("Choose").toLowerCase();
            try {
                if (choice.equals("b")) return;
                if (choice.equals("a")) {
                    String course = userCourse(userId);
                    String title = readText("Title (e.g. Week 3 - Loops)");
                    String content = readMultiline();
                    LectureNote n = hub.addNote(userId, course, title, content);
                    System.out.println("Saved as " + n.getNoteId() + " with " + n.getSections().length + " section(s).");
                } else if ("gcvd".indexOf(choice) >= 0 && choice.length() == 1) {
                    if (notes.length == 0) {
                        System.out.println("Add a note first.");
                        continue;
                    }
                    LectureNote n = notes[readInt("Note number", 1, notes.length) - 1];
                    if (choice.equals("g")) generateFromNote(userId, n);
                    else if (choice.equals("c")) showCoverage(userId, n);
                    else if (choice.equals("v")) System.out.println("\n" + n.getTitle() + "\n" + n.getContent());
                    else if (readYesNo("Delete " + n.getNoteId() + "? (saved questions are kept)")) hub.deleteNote(userId, n.getNoteId());
                } else {
                    System.out.println("Please choose a, g, c, v, d or b.");
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private String readMultiline() {
        System.out.println("Paste your notes, then type END on its own line:");
        StringBuilder text = new StringBuilder();
        while (in.hasNextLine()) {
            String line = in.nextLine();
            if (line.trim().equals("END")) break;
            text.append(line).append('\n');
        }
        return text.toString();
    }

    private void generateFromNote(String userId, LectureNote n) throws Exception {
        System.out.println(GeneratedQuiz.DISCLAIMER);
        String topic = readOptional("Topic (Enter to use the note title)");
        String difficulty = readChoice("Difficulty (EASY/MEDIUM/HARD)", new String[]{"EASY", "MEDIUM", "HARD"});
        String type = readChoice("Question type (MCQ/TF/SHORT/MIXED)", new String[]{"MCQ", "TF", "SHORT", "MIXED"});
        int count = readInt("Number of questions", 1, 10);
        System.out.println("Asking the AI... (this can take up to a minute)");
        try {
            reviewDrafts(userId, hub.generateFromNote(userId, n.getNoteId(), topic, difficulty, type, count));
        } catch (AIServiceException offline) {
            System.out.println("AI is unavailable: " + offline.getMessage());
            System.out.println("Your note is saved - try again later, or add questions manually.");
        }
    }

    private void showCoverage(String userId, LectureNote n) throws Exception {
        int[] coverage = hub.noteCoverage(userId, n.getNoteId());
        String[] sections = n.getSections();
        int covered = 0;
        System.out.println("\nLecture coverage for " + n.getTitle() + ":");
        for (int i = 0; i < sections.length; i++) {
            if (coverage[i] > 0) covered++;
            System.out.printf("  [%s] S%d %s (%d question(s))%n", coverage[i] > 0 ? "x" : " ", i + 1,
                    LectureNote.sectionHeadline(sections[i]), coverage[i]);
        }
        System.out.printf("Covered %d of %d section(s) (%.0f%%).%n", covered, sections.length,
                sections.length == 0 ? 0.0 : covered * 100.0 / sections.length);
    }

    // ---------------------------------------------------------------- learning journey

    private void journey(String id) throws Exception {
        Achievement[] badges = hub.achievements(id);
        int unlocked = 0;
        for (Achievement a : badges) if (a.isUnlocked()) unlocked++;
        System.out.println("\n--- Achievements (" + unlocked + "/" + badges.length + ") ---");
        for (Achievement a : badges) System.out.println("  " + a);
        TimelineDay[] days = hub.timeline(id, 14);
        System.out.println("\n--- Learning timeline (last 14 days) ---");
        for (TimelineDay d : days) {
            if (d.getAnswered() == 0 && d.getStudyMinutes() == 0 && d.getQuizzesCompleted() == 0) continue;
            System.out.printf("%s | %d answered%s | %d min | %d quiz(zes) | %s%n", d.getDate(), d.getAnswered(),
                    d.getAccuracy() < 0 ? "" : String.format(" (%.0f%%)", d.getAccuracy()), d.getStudyMinutes(),
                    d.getQuizzesCompleted(), d.getTopics());
        }
    }

    private void misconceptions(String id) throws Exception {
        MistakePattern[] list = hub.mistakePatterns(id);
        System.out.println("\n--- Misconception detector ---");
        if (list.length == 0) System.out.println("No recurring or confident mistakes found. Nice!");
        for (MistakePattern p : list) {
            System.out.printf("%s %s/%s: wrong %d time(s), %d while very confident%s%n   %s%n", p.getQuestionId(),
                    p.getCourseCode(), p.getTopic(), p.getWrongCount(), p.getConfidentWrong(), p.isFixed() ? " [fixed]" : "",
                    p.getDiagnosis());
        }
        if (list.length > 0 && readYesNo("Ask the AI tutor to analyse these patterns?")) printAI(hub.detectMisconceptions(id));
    }

    // ---------------------------------------------------------------- Study Sparks

    private void studySparks(String id) throws Exception {
        SocialService social = hub.social();
        while (true) {
            FriendSpark[] sparks = social.sparks(id);
            Friendship[] incoming = social.incomingRequests(id);
            System.out.println("\n--- Study Sparks (study together, keep the streak) ---");
            if (sparks.length == 0) System.out.println("No study friends yet.");
            for (FriendSpark s : sparks) {
                System.out.printf("%s (%s): %d-day spark | you %s, %s %s%n   %s%n", s.getFriendName(), s.getFriendId(),
                        s.getSharedStreak(), s.isYouActiveToday() ? "done today" : "not yet today", s.getFriendName(),
                        s.isFriendActiveToday() ? "done today" : "not yet today", s.getStatusMessage());
            }
            for (Friendship f : incoming) {
                System.out.println("Request " + f.getRequestId() + " from " + social.nameOf(f.getRequesterId())
                        + " (" + f.getRequesterId() + ")");
            }
            System.out.println("a) Add friend  r) Answer a request  x) Remove friend  m) Study buddy matches  b) Back");
            String choice = readText("Choose").toLowerCase();
            try {
                if (choice.equals("b")) return;
                if (choice.equals("a")) {
                    Friendship f = social.sendFriendRequest(id, readText("Friend's user ID or matric number"));
                    System.out.println(f.isAccepted() ? "You are now study friends!" : "Request " + f.getRequestId() + " sent.");
                } else if (choice.equals("r")) {
                    if (incoming.length == 0) {
                        System.out.println("No requests waiting.");
                        continue;
                    }
                    String requestId = readText("Request ID").toUpperCase();
                    boolean accept = readYesNo("Accept?");
                    social.respondToRequest(id, requestId, accept);
                    System.out.println(accept ? "Accepted - your shared spark starts when you both study today." : "Declined.");
                } else if (choice.equals("x")) {
                    String friendId = readText("Friend's user ID");
                    if (readYesNo("Remove " + friendId + "?")) social.removeFriend(id, friendId);
                } else if (choice.equals("m")) {
                    studyBuddies(id);
                } else {
                    System.out.println("Please choose a, r, x, m or b.");
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private void studyBuddies(String id) throws Exception {
        StudyBuddy[] list = hub.social().studyBuddies(id, 5);
        System.out.println("\n--- Study buddy matches ---");
        if (list.length == 0) System.out.println("No matches yet - add courses and take some quizzes first.");
        for (StudyBuddy s : list) {
            System.out.printf("%s (%s) - shares %s%s%n", s.getName(), s.getStudentId(), s.getSharedCourses(),
                    s.isAlreadyFriend() ? " [already a friend]" : "");
            if (!s.getTheyCanHelpWith().isEmpty()) System.out.println("   They are strong in: " + s.getTheyCanHelpWith());
            if (!s.getYouCanHelpWith().isEmpty()) System.out.println("   You can help with: " + s.getYouCanHelpWith());
        }
    }

    // ---------------------------------------------------------------- forum + bounty

    private void forum(String userId) throws Exception {
        SocialService social = hub.social();
        String course = userCourse(userId);
        while (true) {
            ForumThread[] threads = social.threads(userId, course);
            System.out.println("\n--- " + course + " forum (" + threads.length + " thread(s)) ---");
            for (int i = 0; i < threads.length; i++) {
                ForumThread t = threads[i];
                System.out.printf("%d. %s %s%s by %s, %d repl(ies)%s%n", i + 1, t.getPostId(), t.getTitle(),
                        t.getBountyPoints() > 0 ? " [bounty " + t.getBountyPoints() + "]" : "", social.nameOf(t.getAuthorId()),
                        social.replyCount(t.getPostId()), t.getHelpfulReplyId().isEmpty() ? "" : " [answered]");
            }
            System.out.println("n) New question  o) Open thread  b) Back");
            String choice = readText("Choose").toLowerCase();
            try {
                if (choice.equals("b")) return;
                if (choice.equals("n")) {
                    String title = readText("Title");
                    String body = readText("Your question");
                    int bounty = readOptionalInt("Bounty points 0-50 (Enter for none)", 0, 50);
                    ForumThread t = social.createThread(userId, course, title, body, Math.max(0, bounty));
                    System.out.println("Posted " + t.getPostId() + ".");
                } else if (choice.equals("o")) {
                    if (threads.length == 0) continue;
                    openThread(userId, threads[readInt("Thread number", 1, threads.length) - 1].getPostId());
                } else {
                    System.out.println("Please choose n, o or b.");
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private void openThread(String userId, String threadId) throws Exception {
        SocialService social = hub.social();
        while (true) {
            ForumThread t = social.thread(userId, threadId);
            ForumReply[] replies = social.replies(userId, threadId);
            System.out.printf("%n%s: %s (by %s, %s)%n%s%n", t.getPostId(), t.getTitle(), social.nameOf(t.getAuthorId()),
                    t.getDate(), t.getBody());
            System.out.println("Helpful answer earns " + t.getRewardPoints() + " points.");
            for (ForumReply r : replies) {
                System.out.printf("  %s %s%s: %s%n", r.getPostId(), social.nameOf(r.getAuthorId()),
                        r.getPostId().equalsIgnoreCase(t.getHelpfulReplyId()) ? " [HELPFUL]" : "", r.getBody());
            }
            System.out.println("r) Reply  h) Mark a reply helpful  d) Delete a post  b) Back");
            String choice = readText("Choose").toLowerCase();
            try {
                if (choice.equals("b")) return;
                if (choice.equals("r")) {
                    social.reply(userId, threadId, readText("Your reply"));
                } else if (choice.equals("h")) {
                    social.markHelpful(userId, threadId, readText("Reply ID").toUpperCase());
                    System.out.println("Marked as helpful - points awarded.");
                } else if (choice.equals("d")) {
                    String postId = readText("Post ID (thread or reply)").toUpperCase();
                    if (readYesNo("Delete " + postId + "?")) {
                        social.deletePost(userId, postId);
                        if (postId.equalsIgnoreCase(threadId)) return;
                    }
                } else {
                    System.out.println("Please choose r, h, d or b.");
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private void aiGenerator(String userId) throws Exception {
        System.out.println("\n--- AI quiz generator ---");
        System.out.println(GeneratedQuiz.DISCLAIMER);
        String course = userCourse(userId);
        String topic = readOptional("Topic (optional if you paste notes)");
        String notes = "";
        if (readYesNo("Paste lecture notes?")) {
            System.out.println("Paste your notes, then type END on its own line:");
            StringBuilder text = new StringBuilder();
            while (in.hasNextLine()) {
                String line = in.nextLine();
                if (line.trim().equals("END")) break;
                text.append(line).append('\n');
            }
            notes = text.toString();
        }
        String difficulty = readChoice("Difficulty (EASY/MEDIUM/HARD)", new String[]{"EASY", "MEDIUM", "HARD"});
        String type = readChoice("Question type (MCQ/TF/SHORT/MIXED)", new String[]{"MCQ", "TF", "SHORT", "MIXED"});
        int count = readInt("Number of questions", 1, 10);
        System.out.println("Asking the AI... (this can take up to a minute)");
        GeneratedQuiz quiz;
        try {
            quiz = hub.generateQuiz(userId, course, topic, notes, difficulty, type, count);
        } catch (AIServiceException offline) {
            System.out.println("AI is unavailable: " + offline.getMessage());
            System.out.println("You can still add questions manually from the question bank menu.");
            return;
        }
        reviewDrafts(userId, quiz);
    }

    /** Instructors type any course code; students pick from My Courses. */
    private String userCourse(String userId) throws Exception {
        User user = hub.login(userId);
        return user.canManageQuestions() ? readText("Course code").toUpperCase() : chooseCourse(userId);
    }

    private void reviewDrafts(String userId, GeneratedQuiz quiz) throws Exception {
        while (true) {
            System.out.println("\nCoverage: " + quiz.getCoverageSummary());
            for (int i = 0; i < quiz.getCount(); i++) {
                Question q = quiz.getDraft(i);
                System.out.println("\n#" + (i + 1) + " [" + q.getQuestionType() + " | " + q.getTopic() + "] " + q.getPrompt());
                if (q instanceof MCQQuestion) {
                    for (int j = 0; j < q.getOptions().length; j++) System.out.println("   " + ((MCQQuestion) q).getLabelledOption(j));
                }
                System.out.println("   Answer: " + q.getCorrectAnswerDisplay() + " | " + q.getExplanation());
            }
            System.out.println("\ns) Save all  e) Edit one  r) Remove one  c) Cancel");
            String choice = readText("Choose").toLowerCase();
            try {
                if (choice.equals("c")) return;
                if (choice.equals("s")) {
                    int saved = hub.saveGeneratedQuiz(userId, quiz);
                    System.out.println(saved + " question(s) saved to " + (hub.login(userId).canManageQuestions()
                            ? "the course question bank." : "your personal question bank."));
                    return;
                }
                if (!choice.equals("e") && !choice.equals("r")) {
                    System.out.println("Please choose s, e, r or c.");
                    continue;
                }
                if (quiz.getCount() == 0) continue;
                int index = readInt("Question number", 1, quiz.getCount()) - 1;
                if (choice.equals("r")) {
                    quiz.removeDraft(index);
                } else if (choice.equals("e")) {
                    editDraft(quiz.getDraft(index));
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private void editDraft(Question q) {
        System.out.println("Press Enter to keep the current value.");
        String prompt = readOptional("Question");
        if (!prompt.isEmpty()) q.setPrompt(prompt);
        String answer = readOptional("Answer [" + q.getAnswerKey() + "]");
        if (!answer.isEmpty()) {
            if (q instanceof TrueFalseQuestion) ((MCQQuestion) q).setCorrectOption(TrueFalseQuestion.parseValue(answer) ? "A" : "B");
            else if (q instanceof MCQQuestion) ((MCQQuestion) q).setCorrectOption(answer);
            else ((ShortAnswerQuestion) q).setExpectedAnswer(answer);
        }
        String explanation = readOptional("Explanation");
        if (!explanation.isEmpty()) q.setExplanation(explanation);
    }

    private void personalBank(String id) throws Exception {
        while (true) {
            Question[] all = hub.questionsFor(id, "", "");
            int mine = 0;
            for (Question q : all) if (q.isPersonal()) mine++;
            Question[] personal = new Question[mine];
            int next = 0;
            for (Question q : all) if (q.isPersonal()) personal[next++] = q;
            System.out.println("\n--- My personal question bank (" + mine + ") ---");
            for (int i = 0; i < personal.length; i++) System.out.println((i + 1) + ". " + personal[i]);
            System.out.println("a) Add my own question  d) Delete  b) Back");
            String choice = readText("Choose").toLowerCase();
            try {
                if (choice.equals("b")) return;
                if (choice.equals("a")) {
                    hub.addQuestion(id, askQuestionFields(chooseCourse(id)));
                    System.out.println("Saved to your personal bank.");
                } else if (choice.equals("d") && personal.length > 0) {
                    Question q = personal[readInt("Question number", 1, personal.length) - 1];
                    if (readYesNo("Delete " + q.getQuestionId() + "?")) hub.deleteQuestion(id, q.getQuestionId());
                } else if (!choice.equals("d")) {
                    System.out.println("Please choose a, d or b.");
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    private void mistakeNotebook(String id) throws Exception {
        QuizAttempt[] mistakes = hub.mistakes(id, 15);
        System.out.println("\n--- Mistake notebook (latest " + mistakes.length + ") ---");
        if (mistakes.length == 0) System.out.println("No mistakes yet - keep going!");
        for (QuizAttempt a : mistakes) {
            String prompt;
            String correct;
            try {
                Question q = hub.findQuestion(a.getQuestionId());
                prompt = q.getPrompt();
                correct = q.getCorrectAnswerDisplay();
            } catch (Exception deleted) {
                prompt = "(question deleted)";
                correct = "-";
            }
            System.out.printf("%s %s/%s: %s%n   You said '%s', correct: %s (%s)%n", a.getDate(), a.getCourseCode(),
                    a.getTopic(), prompt, a.getSubmittedAnswer(), correct, a.getInsight());
        }
        if (mistakes.length > 0) System.out.println("Tip: take an adaptive quiz - it brings back questions you got wrong.");
    }

    private void logStudy(String id) throws Exception {
        System.out.println("\n--- Log a study session ---");
        String course = chooseCourse(id);
        String topic = readText("Topic");
        int minutes = readInt("Minutes studied", 1, 1440);
        int focus = readInt("Focus score", 0, 100);
        StudyLog log = hub.logStudy(id, course, topic, minutes, focus);
        System.out.println("Saved " + log.getFormattedDuration() + " on " + log.getTopic() + ".");
        StudentDashboard d = hub.dashboard(id);
        System.out.println("Streak: " + d.streakDays + " day(s). Level " + d.level + " - " + d.levelTitle + ".");
    }

    private void showKnowledgeMap(TopicStat[] map) {
        System.out.println("\n--- Knowledge map ---");
        if (map.length == 0) System.out.println("Take a quiz to build your knowledge map.");
        for (TopicStat stat : map) {
            int bars = (int) Math.round(stat.getAccuracy() / 10);
            StringBuilder bar = new StringBuilder();
            for (int i = 0; i < 10; i++) bar.append(i < bars ? '#' : '.');
            System.out.printf("[%s] %s%n", bar, stat.summary());
        }
    }

    // ============================================================== instructor

    private void instructorMenu(User instructor) {
        String id = instructor.getUserId();
        while (true) {
            System.out.println("\n--- Instructor menu (" + instructor.getName() + ") ---");
            System.out.println("1. View question bank");
            System.out.println("2. Add question");
            System.out.println("3. Edit question");
            System.out.println("4. Delete question");
            System.out.println("5. AI quiz generator (save to course bank)");
            System.out.println("6. Class report (class_report.txt)");
            System.out.println("7. My lecture notes (notes -> quiz, coverage)");
            System.out.println("8. Course forum (answer and moderate)");
            System.out.println("0. Log out");
            int choice = readInt("Choose", 0, 8);
            if (choice == 0) return;
            try {
                switch (choice) {
                    case 1: {
                        Question[] list = hub.questionsFor(id, readOptional("Course code (Enter for all)"),
                                readOptional("Topic (Enter for all)"));
                        System.out.println(list.length + " question(s):");
                        for (Question q : list) System.out.println("  " + q + "  -> " + q.getCorrectAnswerDisplay());
                        break;
                    }
                    case 2:
                        System.out.println("Saved as " + hub.addQuestion(id,
                                askQuestionFields(readText("Course code").toUpperCase())).getQuestionId());
                        break;
                    case 3: {
                        Question old = hub.findQuestion(readText("Question ID to edit"));
                        System.out.println("Current: " + old);
                        Question updated = askQuestionFields(old.getCourseCode());
                        updated.setQuestionId(old.getQuestionId());
                        hub.updateQuestion(id, updated);
                        System.out.println("Question updated.");
                        break;
                    }
                    case 4: {
                        String qid = readText("Question ID to delete");
                        if (readYesNo("Delete " + qid + "?")) {
                            hub.deleteQuestion(id, qid);
                            System.out.println("Deleted.");
                        }
                        break;
                    }
                    case 5: aiGenerator(id); break;
                    case 7: myNotes(id); break;
                    case 8: forum(id); break;
                    default: {
                        String[] report = hub.instructorReport(id);
                        System.out.println(report[0]);
                        System.out.println("Saved to " + report[1]);
                    }
                }
            } catch (Exception failure) {
                showError(failure);
            }
        }
    }

    /** Reads every field of a question; options blank means short answer. */
    private Question askQuestionFields(String course) throws Exception {
        String topic = readText("Topic");
        String prompt = readText("Question text");
        int points = readInt("Points", 1, 100);
        String difficulty = readChoice("Difficulty (EASY/MEDIUM/HARD)", new String[]{"EASY", "MEDIUM", "HARD"});
        if (readChoice("Type (MCQ/TF/SHORT)", new String[]{"MCQ", "TF", "SHORT"}).equals("TF")) {
            String value = readChoice("Correct answer (TRUE/FALSE)", new String[]{"TRUE", "FALSE", "T", "F"});
            return LearningHub.buildQuestion("NEW", course, topic, prompt, points, difficulty, "TF", null, value,
                    readOptional("Explanation (optional)"));
        }
        int optionCount = readInt("Number of options (0 for short answer, 2-6 for MCQ)", 0, 6);
        while (optionCount == 1) optionCount = readInt("MCQ needs at least 2 options. Number of options", 0, 6);
        String[] options = new String[optionCount];
        for (int i = 0; i < optionCount; i++) options[i] = readText("Option " + (char) ('A' + i));
        String answer = readText(optionCount > 0 ? "Correct option letter" : "Expected answer (use ; between alternatives)");
        String explanation = readOptional("Explanation (optional)");
        return LearningHub.buildQuestion("NEW", course, topic, prompt, points, difficulty, options, answer, explanation);
    }

    // ================================================================ input helpers

    private void printAI(AIResult result) {
        if (!result.isFromAI()) {
            System.out.println("[AI unavailable" + (result.getNotice().isEmpty() ? "" : ": " + result.getNotice())
                    + " Showing built-in help instead.]");
        } else {
            System.out.println("[AI tutor]");
        }
        System.out.println(result.getText());
    }

    private String readText(String label) {
        while (true) {
            System.out.print(label + ": ");
            if (!in.hasNextLine()) throw new IllegalStateException("Input ended.");
            String value = in.nextLine().trim();
            if (!value.isEmpty()) return value;
            System.out.println("Please enter a value.");
        }
    }

    private String readOptional(String label) {
        System.out.print(label + ": ");
        if (!in.hasNextLine()) throw new IllegalStateException("Input ended.");
        return in.nextLine().trim();
    }

    private int readInt(String label, int min, int max) {
        while (true) {
            String value = readText(label + " (" + min + "-" + max + ")");
            try {
                int number = Integer.parseInt(value);
                if (number >= min && number <= max) return number;
            } catch (NumberFormatException notANumber) {
                // fall through to the message below
            }
            System.out.println("Please enter a whole number from " + min + " to " + max + ".");
        }
    }

    /** Like readInt but Enter returns 0 (keep current value). */
    private int readOptionalInt(String label, int min, int max) {
        while (true) {
            String value = readOptional(label);
            if (value.isEmpty()) return 0;
            try {
                int number = Integer.parseInt(value);
                if (number >= min && number <= max) return number;
            } catch (NumberFormatException notANumber) {
                // fall through
            }
            System.out.println("Please enter a whole number from " + min + " to " + max + ", or press Enter.");
        }
    }

    /** Reads an option letter between A and the last option. */
    private String readLetter(int optionCount) {
        char last = (char) ('A' + optionCount - 1);
        while (true) {
            String value = readText("Your answer (A-" + last + ")").toUpperCase();
            if (value.length() == 1 && value.charAt(0) >= 'A' && value.charAt(0) <= last) return value;
            System.out.println("Please type a letter from A to " + last + ".");
        }
    }

    private String readChoice(String label, String[] allowed) {
        while (true) {
            String value = readText(label).toUpperCase();
            for (String option : allowed) if (option.equals(value)) return value;
            System.out.println("Please type one of the listed options.");
        }
    }

    private boolean readYesNo(String label) {
        while (true) {
            String value = readText(label + " (y/n)").toLowerCase();
            if (value.equals("y") || value.equals("yes")) return true;
            if (value.equals("n") || value.equals("no")) return false;
            System.out.println("Please type y or n.");
        }
    }

    private static void showError(Exception failure) {
        if (failure instanceof IllegalStateException && "Input ended.".equals(failure.getMessage())) throw (IllegalStateException) failure;
        String message = failure.getMessage();
        System.out.println("! " + (message == null || message.isEmpty() ? "Something went wrong. Please try again." : message));
    }
}
