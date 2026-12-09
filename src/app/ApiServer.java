package app;

import ai.AIServiceException;
import ai.GeneratedQuiz;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import model.AuthenticationException;
import model.Course;
import model.DuplicateRecordException;
import model.Instructor;
import model.InvalidInputException;
import model.JournalEntry;
import model.MCQQuestion;
import model.PermissionDeniedException;
import model.Question;
import model.QuizAttempt;
import model.RecordNotFoundException;
import model.StorageFullException;
import model.Student;
import model.StudyLog;
import model.User;
import model.ForumReply;
import model.ForumThread;
import model.Friendship;
import model.LectureNote;
import model.QuizSession;
import service.AIResult;
import service.Achievement;
import service.AnswerResult;
import service.FriendSpark;
import service.LearningHub;
import service.MistakePattern;
import service.PdfTextExtractor;
import service.SessionTokens;
import service.StudentDashboard;
import service.StudyBuddy;
import service.TimelineDay;
import service.TopicStat;

/**
 * JSON HTTP API for a web or mobile front end, built on the JDK's com.sun.net.httpserver.
 * Listens on 127.0.0.1 by default; a hosted run can bind to 0.0.0.0 with setHost.
 * Every response is JSON: {"ok":true,...} or {"ok":false,"error":"..."}.
 * See API.md for the full list of endpoints.
 */
public class ApiServer {
    private static final int MAX_BODY_BYTES = 65536;

    private final LearningHub hub;
    private final int port;
    private final String extraAllowedOrigin;
    private String host = "127.0.0.1";
    private SessionTokens tokens = new SessionTokens(null);
    private GoogleVerifier google = new GoogleVerifier("");
    private HttpServer server;
    private ExecutorService workers;

    /**
     * @param extraAllowedOrigin an additional browser origin allowed by CORS (from ALLOWED_ORIGIN in
     *                           config.txt); localhost origins are always allowed
     */
    public ApiServer(LearningHub hub, int port, String extraAllowedOrigin) {
        this.hub = hub;
        this.port = port;
        this.extraAllowedOrigin = extraAllowedOrigin == null ? "" : extraAllowedOrigin.trim();
    }

    public void start() throws IOException {
        // On some Windows PCs the JDK cannot create its internal wake-up socket in the default temp
        // folder ("Unable to establish loopback connection"). Use a folder inside the data folder instead.
        if (System.getProperty("jdk.net.unixdomain.tmpdir") == null) {
            java.nio.file.Path runtime = hub.getStore().getFolder().resolve(".runtime").toAbsolutePath();
            java.nio.file.Files.createDirectories(runtime);
            System.setProperty("jdk.net.unixdomain.tmpdir", runtime.toString());
        }
        server = HttpServer.create(new InetSocketAddress(host, port), 0);
        server.createContext("/api/", this::handle);
        server.createContext("/", this::serveWeb);
        workers = Executors.newFixedThreadPool(4);
        server.setExecutor(workers);
        server.start();
    }

    public void stop() {
        if (server != null) server.stop(0);
        if (workers != null) workers.shutdownNow();
        server = null;
    }

    public boolean isRunning() { return server != null; }

    /**
     * Network address to listen on. Default 127.0.0.1 (this PC only). Use 0.0.0.0 only for a hosted
     * run, such as inside a Docker container. Must be called before start().
     */
    public void setHost(String address) {
        if (address != null && !address.isBlank()) host = address.trim();
    }

    public String getHost() { return host; }

    /** Login token signer (SESSION_SECRET) and Google client ID (GOOGLE_CLIENT_ID). Call before start(). */
    public void setAuth(SessionTokens tokens, GoogleVerifier google) {
        if (tokens != null) this.tokens = tokens;
        if (google != null) this.google = google;
    }

    /** Folder whose files are served at http://localhost:PORT/ (the web interface). Default: "web". */
    public void setWebFolder(java.nio.file.Path folder) {
        if (folder != null) webFolder = folder;
    }

    public boolean hasWebInterface() { return java.nio.file.Files.isRegularFile(webFolder.resolve("index.html")); }

    private java.nio.file.Path webFolder = java.nio.file.Path.of("web");

    /** Serves the static web interface (GET/HEAD only, files inside the web folder only). */
    private void serveWeb(HttpExchange exchange) throws IOException {
        try {
            String method = exchange.getRequestMethod().toUpperCase();
            if (!method.equals("GET") && !method.equals("HEAD")) {
                sendText(exchange, 405, "text/plain; charset=utf-8", "Method not allowed".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String path = URLDecoder.decode(exchange.getRequestURI().getPath(), StandardCharsets.UTF_8);
            if (path.equals("/") || path.isEmpty()) path = "/index.html";
            java.nio.file.Path root = webFolder.toAbsolutePath().normalize();
            java.nio.file.Path file = root.resolve(path.substring(1)).normalize();
            if (!file.startsWith(root) || !java.nio.file.Files.isRegularFile(file)) {
                sendText(exchange, 404, "text/plain; charset=utf-8",
                        ("Not found. " + (hasWebInterface() ? "" : "The web folder " + root + " has no index.html."))
                                .getBytes(StandardCharsets.UTF_8));
                return;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(file);
            sendText(exchange, 200, contentType(file.getFileName().toString()), method.equals("HEAD") ? null : bytes);
        } finally {
            exchange.close();
        }
    }

    private static String contentType(String name) {
        String n = name.toLowerCase();
        if (n.endsWith(".html")) return "text/html; charset=utf-8";
        if (n.endsWith(".css")) return "text/css; charset=utf-8";
        if (n.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (n.endsWith(".svg")) return "image/svg+xml";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".ico")) return "image/x-icon";
        if (n.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    private static void sendText(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
        Headers h = exchange.getResponseHeaders();
        h.set("Content-Type", type);
        h.set("Cache-Control", "no-store");
        h.set("X-Content-Type-Options", "nosniff");
        if (bytes == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    public int getPort() { return port; }

    // ------------------------------------------------------------- dispatch

    private void handle(HttpExchange exchange) throws IOException {
        try {
            addCors(exchange);
            String method = exchange.getRequestMethod().toUpperCase();
            if (method.equals("OPTIONS")) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/") && path.length() > 5) path = path.substring(0, path.length() - 1);
            String query = exchange.getRequestURI().getRawQuery();
            String sessionUser = tokens.verify(bearerToken(exchange));
            if (method.equals("POST") && path.equals("/api/notes/extract-pdf")) {
                checkAccess(path, query, null, sessionUser);
                send(exchange, 200, extractPdf(exchange, query));   // raw PDF bytes, not JSON
                return;
            }
            Json.Body body = method.equals("POST") || method.equals("PUT")
                    ? Json.parse(readBody(exchange)) : Json.parse("");
            checkAccess(path, query, body, sessionUser);
            String result = route(method, path, query, body);
            if (result == null) {
                send(exchange, 404, error("No endpoint " + method + " " + path + ". See API.md."));
            } else {
                send(exchange, 200, result);
            }
        } catch (InvalidInputException | IllegalArgumentException bad) {
            send(exchange, 400, error(bad.getMessage()));
        } catch (AuthenticationException notLoggedIn) {
            send(exchange, 401, error(notLoggedIn.getMessage()));
        } catch (PermissionDeniedException denied) {
            send(exchange, 403, error(denied.getMessage()));
        } catch (RecordNotFoundException missing) {
            send(exchange, 404, error(missing.getMessage()));
        } catch (DuplicateRecordException duplicate) {
            send(exchange, 409, error(duplicate.getMessage()));
        } catch (AIServiceException offline) {
            send(exchange, 503, new Json.Obj().put("ok", false).put("aiOffline", true)
                    .put("error", offline.getMessage()).toString());
        } catch (StorageFullException full) {
            send(exchange, 507, error(full.getMessage()));
        } catch (Exception unexpected) {
            System.err.println("API error: " + unexpected);
            send(exchange, 500, error("Unexpected server error. Check the server console."));
        } finally {
            exchange.close();
        }
    }

    // ------------------------------------------------------------- login tokens

    private static final String[] PUBLIC_PATHS = {
            "/api/health", "/api/login", "/api/register", "/api/auth/config", "/api/auth/google"};
    private static final String[] ACTOR_FIELDS = {"userId", "studentId", "instructorId"};

    private static String bearerToken(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) return null;
        return header.substring(7).trim();
    }

    /**
     * A request that acts as a protected account (one with a password or Google sign-in) must carry
     * that account's login token. Open demo accounts (S001, I001, ...) still work without one.
     */
    private void checkAccess(String path, String query, Json.Body body, String sessionUser) throws AuthenticationException {
        for (String open : PUBLIC_PATHS) if (open.equals(path)) return;
        for (String field : ACTOR_FIELDS) {
            requireSession(param(query, field), sessionUser);
            if (body != null) requireSession(body.get(field), sessionUser);
        }
    }

    private void requireSession(String actingId, String sessionUser) throws AuthenticationException {
        if (actingId == null || actingId.isBlank()) return;
        User acting = hub.findUserOrNull(actingId);
        if (acting == null || !acting.hasCredentials()) return;
        if (sessionUser == null) throw new AuthenticationException("Please log in again to continue.");
        if (!sessionUser.equalsIgnoreCase(acting.getUserId())) {
            throw new AuthenticationException("You are logged in as a different user.");
        }
    }

    private String withToken(User user) {
        return ok().raw("user", userJson(user)).put("token", tokens.issue(user.getUserId())).toString();
    }

    private String route(String method, String path, String query, Json.Body b) throws Exception {
        switch (method + " " + path) {
            case "GET /api/health":
                return ok().put("service", "SmartQuiz - UM Learning Hub").put("aiConfigured", hub.isAiConfigured()).toString();

            // ---- accounts (password login, registration, Google sign-in)
            case "POST /api/login":
                return withToken(hub.authenticate(b.get("userId").isBlank() ? b.get("email") : b.get("userId"),
                        b.get("password")));
            case "POST /api/register":
                return withToken(hub.registerStudent(b.get("userId"), b.get("name"), b.get("matric"),
                        b.get("faculty"), b.get("programme"), b.getInt("year", 1), b.getInt("semester", 1),
                        b.get("email"), b.get("password")));
            case "GET /api/auth/config":
                return ok().put("googleClientId", google.getClientId()).toString();
            case "POST /api/auth/google": {
                String[] account = google.verify(b.get("credential"));
                boolean isNew = !hub.hasGoogleAccount(account[0]);
                User user = hub.googleSignIn(account[0], account[1], account[2]);
                return ok().raw("user", userJson(user)).put("token", tokens.issue(user.getUserId()))
                        .put("isNew", isNew).toString();
            }
            case "PUT /api/profile/password":
                return ok().raw("user", userJson(hub.setPassword(b.get("userId"), b.get("currentPassword"),
                        b.get("newPassword")))).toString();
            case "GET /api/profile":
                return ok().raw("user", userJson(hub.login(param(query, "userId")))).toString();
            case "POST /api/profile":
            case "PUT /api/profile":
                return ok().raw("user", userJson(hub.updateProfile(b.get("userId"), b.get("name"), b.get("matric"),
                        b.get("faculty"), b.get("programme"), b.getInt("year", 0), b.getInt("semester", 0)))).toString();
            case "PUT /api/profile/bio":
                return ok().raw("user", userJson(hub.setBio(b.get("userId"), b.get("bio")))).toString();

            // ---- learning journal (Dashboard: journal text, study mood, daily goals)
            case "GET /api/journal": {
                JournalEntry[] entries = hub.journal(param(query, "studentId"));
                String[] items = new String[entries.length];
                for (int i = 0; i < entries.length; i++) items[i] = journalJson(entries[i]);
                return ok().raw("entries", Json.array(items)).toString();
            }
            case "PUT /api/journal":
                return ok().raw("entry", journalJson(hub.updateJournalDay(b.get("studentId"), b.get("date"),
                        b.has("text") ? b.get("text") : null, b.has("mood") ? b.get("mood") : null))).toString();
            case "POST /api/journal/goals":
                return ok().raw("entry", journalJson(hub.addGoal(b.get("studentId"), b.get("date"), b.get("text")))).toString();
            case "PUT /api/journal/goals":
                return ok().raw("entry", journalJson(hub.updateGoal(b.get("studentId"), b.get("date"),
                        b.getInt("index", -1), b.getBoolean("done"), false))).toString();
            case "DELETE /api/journal/goals":
                return ok().raw("entry", journalJson(hub.updateGoal(param(query, "studentId"), param(query, "date"),
                        parseIndex(param(query, "index")), false, true))).toString();

            // ---- My Courses
            case "GET /api/courses": {
                Course[] courses = hub.myCourses(param(query, "studentId"));
                String[] items = new String[courses.length];
                for (int i = 0; i < courses.length; i++) items[i] = courseJson(courses[i]);
                return ok().raw("courses", Json.array(items)).toString();
            }
            case "POST /api/courses":
                return ok().raw("course", courseJson(hub.addCourse(b.get("studentId"), b.get("code"), b.get("name"),
                        b.getInt("semester", 1), b.get("examDate")))).toString();
            case "PUT /api/courses":
                return ok().raw("course", courseJson(hub.updateCourse(b.get("studentId"), b.get("code"), b.get("name"),
                        b.getInt("semester", 0), b.has("examDate") ? b.get("examDate") : null))).toString();
            case "DELETE /api/courses":
                hub.removeCourse(param(query, "studentId"), param(query, "code"));
                return ok().toString();

            // ---- question banks
            case "GET /api/questions": {
                String userId = param(query, "userId");
                User user = hub.login(userId);
                Question[] questions = hub.questionsFor(userId, param(query, "course"), param(query, "topic"));
                String[] items = new String[questions.length];
                for (int i = 0; i < questions.length; i++) {
                    boolean showAnswer = user.canManageQuestions() || questions[i].isPersonal();
                    items[i] = questionJson(questions[i], showAnswer);
                }
                return ok().raw("questions", Json.array(items)).toString();
            }
            case "POST /api/questions": {
                Question q = questionFromBody(b, "NEW");
                q.setAiGenerated(b.getBoolean("aiGenerated"));
                q.setSourceRef(b.get("sourceRef"));     // optional link to a section of a saved note
                q.setNoteId(b.get("noteId"));
                return ok().raw("question", questionJson(hub.addQuestion(b.get("userId"), q), true)).toString();
            }
            case "PUT /api/questions": {
                Question q = questionFromBody(b, b.get("questionId"));
                return ok().raw("question", questionJson(hub.updateQuestion(b.get("userId"), q), true)).toString();
            }
            case "DELETE /api/questions":
                hub.deleteQuestion(param(query, "userId"), param(query, "questionId"));
                return ok().toString();

            // ---- adaptive quiz
            case "GET /api/quiz/next": {
                String studentId = param(query, "studentId");
                String sessionId = param(query, "sessionId");
                Question next;
                if (!sessionId.isEmpty()) {
                    next = hub.nextInSession(studentId, sessionId);
                } else {
                    String exclude = param(query, "exclude");
                    next = hub.nextQuestion(studentId, param(query, "course"), param(query, "topic"),
                            exclude.isEmpty() ? new String[0] : exclude.split(","), param(query, "lastQuestionId"),
                            param(query, "lastCorrect").equalsIgnoreCase("true"));
                }
                Json.Obj o = ok().raw("question", next == null ? "null" : questionJson(next, false)).put("finished", next == null);
                if (!sessionId.isEmpty()) o.raw("session", sessionJson(hub.getSession(studentId, sessionId)));
                return o.toString();
            }
            case "POST /api/quiz/submit": {
                String sessionId = b.get("sessionId");
                AnswerResult r = hub.submitAnswer(b.get("studentId"), b.get("questionId"), b.get("answer"),
                        b.getInt("confidence", QuizAttempt.CONFIDENCE_SOMEWHAT), sessionId);
                Json.Obj o = ok().put("attemptId", r.getAttemptId());
                QuizSession session = sessionId.isEmpty() ? null : hub.getSession(b.get("studentId"), sessionId);
                if (session != null && session.isExam() && !session.isFinished()) {
                    o.put("recorded", true).put("resultsHidden", true);   // exam: results only after finishing
                } else {
                    o.put("correct", r.isCorrect()).put("earned", r.getEarned()).put("maximum", r.getMaximum())
                            .put("correctAnswer", r.getCorrectAnswer()).put("insight", r.getInsight())
                            .put("explanation", r.getExplanation());
                }
                if (session != null) o.raw("session", sessionJson(session));
                return o.toString();
            }
            case "POST /api/quiz/start": {
                QuizSession s = hub.startQuiz(b.get("studentId"), b.get("course"), b.get("topic"), b.getInt("count", 5),
                        b.get("mode"), b.getInt("minutes", 15));
                return ok().raw("session", sessionJson(s)).toString();
            }
            case "POST /api/quiz/finish": {
                QuizSession s = hub.finishQuiz(b.get("studentId"), b.get("sessionId"));
                return ok().raw("session", sessionJson(s))
                        .raw("answers", attemptsJson(hub.sessionAttempts(b.get("studentId"), s.getSessionId()))).toString();
            }
            case "GET /api/quiz/history": {
                QuizSession[] list = hub.quizHistory(param(query, "studentId"));
                String[] items = new String[list.length];
                for (int i = 0; i < list.length; i++) items[i] = sessionJson(list[i]);
                return ok().raw("quizzes", Json.array(items)).toString();
            }
            case "GET /api/quiz/session": {
                String studentId = param(query, "studentId");
                QuizSession s = hub.getSession(studentId, param(query, "sessionId"));
                boolean hide = s.isExam() && !s.isFinished();
                return ok().raw("session", sessionJson(s))
                        .raw("answers", hide ? "[]" : attemptsJson(hub.sessionAttempts(studentId, s.getSessionId())))
                        .put("resultsHidden", hide).toString();
            }
            case "GET /api/mistakes": {
                QuizAttempt[] list = hub.mistakes(param(query, "studentId"), intParam(query, "limit", 20));
                String[] items = new String[list.length];
                for (int i = 0; i < list.length; i++) items[i] = attemptJson(list[i]);
                return ok().raw("mistakes", Json.array(items)).toString();
            }

            // ---- study logs
            case "POST /api/study-logs":
                return ok().raw("log", logJson(hub.logStudy(b.get("studentId"), b.get("course"), b.get("topic"),
                        b.getInt("minutes", 0), b.getInt("focus", -1)))).toString();
            case "GET /api/study-logs": {
                StudyLog[] logs = hub.studyLogs(param(query, "studentId"));
                String[] items = new String[logs.length];
                for (int i = 0; i < logs.length; i++) items[i] = logJson(logs[i]);
                return ok().raw("logs", Json.array(items)).toString();
            }

            // ---- analytics and reports
            case "GET /api/knowledge-map":
            case "GET /api/analytics/knowledge-map":
                return ok().raw("topics", topicsJson(hub.knowledgeMap(param(query, "studentId")))).toString();
            case "GET /api/dashboard":
            case "GET /api/analytics/dashboard":
                return dashboardJson(hub.dashboard(param(query, "studentId")));
            case "GET /api/report": {
                String[] report = hub.studentReport(param(query, "studentId"));
                return ok().put("report", report[0]).put("file", report[1]).toString();
            }
            case "GET /api/instructor/report": {
                String[] report = hub.instructorReport(param(query, "instructorId"));
                return ok().put("report", report[0]).put("file", report[1]).toString();
            }

            // ---- AI
            case "POST /api/ai/explain": {
                AIResult r = hub.explainMistake(b.get("studentId"), b.get("questionId"), b.get("answer"),
                        b.getInt("confidence", QuizAttempt.CONFIDENCE_SOMEWHAT));
                return aiJson(r);
            }
            case "POST /api/ai/recommend-topics":
                return aiJson(hub.recommendTopics(b.get("studentId")));
            case "POST /api/ai/coach":
                return aiJson(hub.askCoach(b.get("studentId"), b.get("question")));
            case "POST /api/ai/generate-quiz":
                return generatedJson(hub.generateQuiz(b.get("userId"), b.get("course"), b.get("topic"), b.get("notes"),
                        b.get("difficulty"), b.get("type"), b.getInt("count", 5)));
            case "POST /api/ai/generate-from-note":
                return generatedJson(hub.generateFromNote(b.get("userId"), b.get("noteId"), b.get("topic"),
                        b.get("difficulty"), b.get("type"), b.getInt("count", 5)));
            case "POST /api/ai/misconceptions":
                return aiJson(hub.detectMisconceptions(b.get("studentId")));

            // ---- My Notes
            case "GET /api/notes": {
                LectureNote[] notes = hub.myNotes(param(query, "userId"));
                String[] items = new String[notes.length];
                for (int i = 0; i < notes.length; i++) items[i] = noteJson(notes[i], false, null);
                return ok().raw("notes", Json.array(items)).toString();
            }
            case "POST /api/notes":
                return ok().raw("note", noteJson(hub.addNote(b.get("userId"), b.get("course"), b.get("title"),
                        b.get("content")), true, null)).toString();
            case "GET /api/note":
            case "GET /api/notes/coverage": {
                String userId = param(query, "userId");
                String noteId = param(query, "noteId");
                return ok().raw("note", noteJson(hub.getNote(userId, noteId), true, hub.noteCoverage(userId, noteId))).toString();
            }
            case "DELETE /api/notes":
                hub.deleteNote(param(query, "userId"), param(query, "noteId"));
                return ok().toString();

            // ---- learning journey
            case "GET /api/timeline": {
                TimelineDay[] days = hub.timeline(param(query, "studentId"), intParam(query, "days", 30));
                String[] items = new String[days.length];
                for (int i = 0; i < days.length; i++) {
                    TimelineDay d = days[i];
                    items[i] = new Json.Obj().put("date", d.getDate()).put("answered", d.getAnswered()).put("correct", d.getCorrect())
                            .put("accuracy", d.getAccuracy()).put("studyMinutes", d.getStudyMinutes())
                            .put("quizzesCompleted", d.getQuizzesCompleted()).put("topics", d.getTopics()).toString();
                }
                return ok().raw("days", Json.array(items)).toString();
            }
            case "GET /api/achievements":
                return ok().raw("achievements", achievementsJson(hub.achievements(param(query, "studentId")))).toString();
            case "GET /api/misconceptions": {
                MistakePattern[] list = hub.mistakePatterns(param(query, "studentId"));
                String[] items = new String[list.length];
                for (int i = 0; i < list.length; i++) {
                    MistakePattern p = list[i];
                    items[i] = new Json.Obj().put("questionId", p.getQuestionId()).put("course", p.getCourseCode())
                            .put("topic", p.getTopic()).put("wrongCount", p.getWrongCount())
                            .put("confidentWrong", p.getConfidentWrong()).put("commonWrongAnswer", p.getCommonWrongAnswer())
                            .put("commonWrongCount", p.getCommonWrongCount()).put("fixed", p.isFixed())
                            .put("diagnosis", p.getDiagnosis()).toString();
                }
                return ok().raw("patterns", Json.array(items)).toString();
            }

            // ---- Study Sparks (friend streaks)
            case "GET /api/friends": {
                String studentId = param(query, "studentId");
                FriendSpark[] sparks = hub.social().sparks(studentId);
                String[] items = new String[sparks.length];
                for (int i = 0; i < sparks.length; i++) items[i] = sparkJson(sparks[i]);
                return ok().raw("friends", Json.array(items))
                        .raw("incoming", requestsJson(hub.social().incomingRequests(studentId), true))
                        .raw("outgoing", requestsJson(hub.social().outgoingRequests(studentId), false)).toString();
            }
            case "POST /api/friends/request": {
                Friendship f = hub.social().sendFriendRequest(b.get("studentId"), b.has("friend") ? b.get("friend") : b.get("friendId"));
                return ok().raw("request", requestJson(f)).toString();
            }
            case "POST /api/friends/respond": {
                Friendship f = hub.social().respondToRequest(b.get("studentId"), b.get("requestId"), b.getBoolean("accept"));
                return ok().raw("request", requestJson(f)).put("accepted", b.getBoolean("accept")).toString();
            }
            case "DELETE /api/friends":
                hub.social().removeFriend(param(query, "studentId"), param(query, "friendId"));
                return ok().toString();
            case "GET /api/study-buddies": {
                StudyBuddy[] list = hub.social().studyBuddies(param(query, "studentId"), intParam(query, "limit", 5));
                String[] items = new String[list.length];
                for (int i = 0; i < list.length; i++) {
                    StudyBuddy s = list[i];
                    items[i] = new Json.Obj().put("studentId", s.getStudentId()).put("name", s.getName())
                            .put("sharedCourses", s.getSharedCourses()).put("theyCanHelpWith", s.getTheyCanHelpWith())
                            .put("youCanHelpWith", s.getYouCanHelpWith()).put("score", s.getScore())
                            .put("alreadyFriend", s.isAlreadyFriend()).toString();
                }
                return ok().raw("buddies", Json.array(items)).toString();
            }

            // ---- discussion forum + Question Bounty
            case "GET /api/forum/threads": {
                ForumThread[] list = hub.social().threads(param(query, "userId"), param(query, "course"));
                String[] items = new String[list.length];
                for (int i = 0; i < list.length; i++) items[i] = threadJson(list[i]);
                return ok().raw("threads", Json.array(items)).toString();
            }
            case "POST /api/forum/threads":
                return ok().raw("thread", threadJson(hub.social().createThread(b.get("userId"), b.get("course"), b.get("title"),
                        b.get("body"), b.getInt("bounty", 0)))).toString();
            case "GET /api/forum/thread": {
                String userId = param(query, "userId");
                String threadId = param(query, "threadId");
                ForumThread t = hub.social().thread(userId, threadId);
                ForumReply[] list = hub.social().replies(userId, threadId);
                String[] items = new String[list.length];
                for (int i = 0; i < list.length; i++) items[i] = replyJson(list[i], t);
                return ok().raw("thread", threadJson(t)).raw("replies", Json.array(items)).toString();
            }
            case "POST /api/forum/replies": {
                ForumReply r = hub.social().reply(b.get("userId"), b.get("threadId"), b.get("body"));
                return ok().raw("reply", replyJson(r, hub.social().thread(b.get("userId"), r.getThreadId()))).toString();
            }
            case "POST /api/forum/helpful":
                return ok().raw("thread", threadJson(hub.social().markHelpful(b.get("userId"), b.get("threadId"),
                        b.get("replyId")))).toString();
            case "DELETE /api/forum/posts":
                hub.social().deletePost(param(query, "userId"), param(query, "postId"));
                return ok().toString();
            default:
                return null;
        }
    }

    // ------------------------------------------------------------- converters

    private static Question questionFromBody(Json.Body b, String id) throws InvalidInputException {
        return LearningHub.buildQuestion(id, b.get("course"), b.get("topic"), b.get("prompt"), b.getInt("points", 10),
                b.get("difficulty"), b.get("type"), b.getArray("options"), b.get("answer"), b.get("explanation"));
    }

    private static String journalJson(JournalEntry e) {
        String[] goals = new String[e.getGoalCount()];
        for (int i = 0; i < goals.length; i++) {
            goals[i] = new Json.Obj().put("index", i).put("text", e.getGoal(i)).put("done", e.isGoalDone(i)).toString();
        }
        return new Json.Obj().put("date", e.getDate()).put("mood", e.getMood()).put("text", e.getText())
                .raw("goals", Json.array(goals)).put("goalsDone", e.getGoalsDone()).toString();
    }

    private static int parseIndex(String text) throws InvalidInputException {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException bad) {
            throw new InvalidInputException("index must be a number.");
        }
    }

    private static String userJson(User user) {
        Json.Obj o = new Json.Obj().put("userId", user.getUserId()).put("name", user.getName())
                .put("role", user.getRole()).put("summary", user.getRoleSummary()).put("bio", user.getBio())
                .put("email", user.getEmail()).put("hasPassword", user.hasPassword())
                .put("google", !user.getGoogleId().isEmpty());   // never the hash or the Google ID itself
        if (user instanceof Student) {
            Student s = (Student) user;
            o.put("matric", s.getMatricNumber()).put("faculty", s.getFaculty()).put("programme", s.getProgramme())
                    .put("year", s.getYear()).put("semester", s.getSemester());
        } else if (user instanceof Instructor) {
            o.put("department", ((Instructor) user).getDepartment());
        }
        return o.toString();
    }

    private static String courseJson(Course c) {
        return new Json.Obj().put("code", c.getCourseCode()).put("name", c.getCourseName())
                .put("semester", c.getSemester()).put("examDate", c.getExamDate()).toString();
    }

    private static String questionJson(Question q, boolean includeAnswer) {
        Json.Obj o = new Json.Obj().put("questionId", q.getQuestionId()).put("type", q.getQuestionType())
                .put("course", q.getCourseCode()).put("topic", q.getTopic()).put("prompt", q.getPrompt())
                .put("points", q.getPoints()).put("difficulty", q.getDifficulty()).put("source", q.getSource())
                .put("ownerId", q.getOwnerId()).put("aiGenerated", q.isAiGenerated())
                .put("sourceRef", q.getSourceRef()).put("noteId", q.getNoteId())
                .raw("options", Json.stringArray(q.getOptions()));
        if (q.isAiGenerated()) o.put("label", GeneratedQuiz.DISCLAIMER);
        if (includeAnswer) {
            o.put("answer", q.getAnswerKey()).put("correctAnswer", q.getCorrectAnswerDisplay())
                    .put("explanation", q.getExplanation());
        }
        if (q instanceof MCQQuestion) {
            String[] labelled = new String[q.getOptions().length];
            for (int i = 0; i < labelled.length; i++) labelled[i] = ((MCQQuestion) q).getLabelledOption(i);
            o.raw("labelledOptions", Json.stringArray(labelled));
        }
        return o.toString();
    }

    private static String generatedJson(GeneratedQuiz quiz) {
        Question[] drafts = quiz.getDrafts();
        String[] items = new String[drafts.length];
        for (int i = 0; i < drafts.length; i++) items[i] = questionJson(drafts[i], true);
        String[] sections = new String[quiz.getSectionCount()];
        for (int i = 0; i < sections.length; i++) {
            sections[i] = new Json.Obj().put("section", "S" + (i + 1)).put("headline", quiz.getSectionHeadline(i))
                    .put("covered", quiz.isSectionCovered(i)).toString();
        }
        return ok().put("coverage", quiz.getCoverageSummary()).put("summary", quiz.getCoverageSummary())
                .put("disclaimer", GeneratedQuiz.DISCLAIMER).put("noteId", quiz.getNoteId())
                .raw("drafts", Json.array(items))
                .raw("coverageIndicator", new Json.Obj().put("sections", quiz.getSectionCount())
                        .put("covered", quiz.getCoveredSectionCount()).put("percent", quiz.getCoveragePercent())
                        .raw("details", Json.array(sections)).toString()).toString();
    }

    private static String noteJson(LectureNote n, boolean withContent, int[] coverage) {
        String[] sections = n.getSections();
        Json.Obj o = new Json.Obj().put("noteId", n.getNoteId()).put("course", n.getCourseCode()).put("title", n.getTitle())
                .put("date", n.getDate()).put("sections", sections.length).put("characters", n.getContent().length());
        if (withContent) o.put("content", n.getContent());
        if (coverage != null) {
            String[] items = new String[sections.length];
            int covered = 0;
            for (int i = 0; i < sections.length; i++) {
                if (coverage[i] > 0) covered++;
                items[i] = new Json.Obj().put("section", "S" + (i + 1)).put("headline", LectureNote.sectionHeadline(sections[i]))
                        .put("questions", coverage[i]).put("covered", coverage[i] > 0).toString();
            }
            o.raw("coverage", Json.array(items)).put("coveredSections", covered)
                    .put("coveragePercent", sections.length == 0 ? 0.0 : covered * 100.0 / sections.length);
        }
        return o.toString();
    }

    private static String sessionJson(QuizSession s) {
        boolean hide = s.isExam() && !s.isFinished();
        Json.Obj o = new Json.Obj().put("sessionId", s.getSessionId()).put("mode", s.getMode()).put("course", s.getCourseCode())
                .put("topic", s.getTopic()).put("startedAt", s.getStartedAt()).put("deadline", s.getDeadline())
                .put("secondsLeft", LearningHub.secondsLeft(s)).put("plannedCount", s.getPlannedCount())
                .put("answered", s.getAnswered()).put("finished", s.isFinished()).put("finishedAt", s.getFinishedAt());
        if (!hide) {
            o.put("correct", s.getCorrect()).put("earned", s.getEarned()).put("maximum", s.getMaximum())
                    .put("scorePercent", s.getScorePercent());
        }
        return o.toString();
    }

    private String attemptsJson(QuizAttempt[] list) {
        String[] items = new String[list.length];
        for (int i = 0; i < list.length; i++) items[i] = attemptJson(list[i]);
        return Json.array(items);
    }

    private static String achievementsJson(Achievement[] list) {
        String[] items = new String[list.length];
        for (int i = 0; i < list.length; i++) {
            Achievement a = list[i];
            items[i] = new Json.Obj().put("id", a.getId()).put("title", a.getTitle()).put("description", a.getDescription())
                    .put("progress", a.getProgress()).put("target", a.getTarget()).put("unlocked", a.isUnlocked()).toString();
        }
        return Json.array(items);
    }

    private static String sparkJson(FriendSpark s) {
        return new Json.Obj().put("friendId", s.getFriendId()).put("name", s.getFriendName()).put("since", s.getSince())
                .put("sharedStreak", s.getSharedStreak()).put("longestSharedStreak", s.getLongestSharedStreak())
                .put("youActiveToday", s.isYouActiveToday()).put("friendActiveToday", s.isFriendActiveToday())
                .put("sparkKeptToday", s.isSparkKeptToday()).put("daysToNextMilestone", s.getDaysToNextMilestone())
                .raw("milestones", Json.stringArray(s.getMilestones())).put("message", s.getStatusMessage()).toString();
    }

    private String requestsJson(Friendship[] list, boolean incoming) {
        String[] items = new String[list.length];
        for (int i = 0; i < list.length; i++) {
            String other = incoming ? list[i].getRequesterId() : list[i].getAddresseeId();
            items[i] = new Json.Obj().put("requestId", list[i].getRequestId()).put("studentId", other)
                    .put("name", hub.social().nameOf(other)).put("date", list[i].getCreatedDate()).toString();
        }
        return Json.array(items);
    }

    private static String requestJson(Friendship f) {
        return new Json.Obj().put("requestId", f.getRequestId()).put("from", f.getRequesterId()).put("to", f.getAddresseeId())
                .put("status", f.getStatus()).put("createdDate", f.getCreatedDate()).put("acceptedDate", f.getAcceptedDate()).toString();
    }

    private String threadJson(ForumThread t) {
        return new Json.Obj().put("threadId", t.getPostId()).put("course", t.getCourseCode()).put("title", t.getTitle())
                .put("body", t.getBody()).put("authorId", t.getAuthorId()).put("authorName", hub.social().nameOf(t.getAuthorId()))
                .put("date", t.getDate()).put("bounty", t.getBountyPoints()).put("rewardPoints", t.getRewardPoints())
                .put("helpfulReplyId", t.getHelpfulReplyId()).put("answered", !t.getHelpfulReplyId().isEmpty())
                .put("replyCount", hub.social().replyCount(t.getPostId())).toString();
    }

    private String replyJson(ForumReply r, ForumThread t) {
        return new Json.Obj().put("replyId", r.getPostId()).put("threadId", r.getThreadId()).put("body", r.getBody())
                .put("authorId", r.getAuthorId()).put("authorName", hub.social().nameOf(r.getAuthorId())).put("date", r.getDate())
                .put("helpful", t.getHelpfulReplyId().equalsIgnoreCase(r.getPostId())).toString();
    }

    /**
     * One of the student's own answers. Also includes the question text, correct answer and explanation
     * (already shown after answering in practice), so result sheets and the mistake notebook can show them.
     * Callers never use this for an exam that is still running.
     */
    private String attemptJson(QuizAttempt a) {
        Json.Obj o = new Json.Obj().put("attemptId", a.getAttemptId()).put("questionId", a.getQuestionId())
                .put("course", a.getCourseCode()).put("topic", a.getTopic()).put("difficulty", a.getDifficulty())
                .put("sessionId", a.getSessionId())
                .put("answer", a.getSubmittedAnswer()).put("correct", a.isCorrect())
                .put("confidence", QuizAttempt.confidenceLabel(a.getConfidence())).put("insight", a.getInsight())
                .put("date", a.getDate());
        try {
            Question q = hub.findQuestion(a.getQuestionId());
            o.put("prompt", q.getPrompt()).put("correctAnswer", q.getCorrectAnswerDisplay()).put("explanation", q.getExplanation());
        } catch (RecordNotFoundException deleted) {
            o.put("prompt", "(question deleted)").put("correctAnswer", "").put("explanation", "");
        }
        return o.toString();
    }

    private static String logJson(StudyLog l) {
        return new Json.Obj().put("logId", l.getLogId()).put("course", l.getCourseCode()).put("topic", l.getTopic())
                .put("minutes", l.getMinutesSpent()).put("focus", l.getFocusScore()).put("date", l.getDate()).toString();
    }

    private static String topicsJson(TopicStat[] stats) {
        String[] items = new String[stats.length];
        for (int i = 0; i < stats.length; i++) {
            TopicStat s = stats[i];
            Json.Obj o = new Json.Obj().put("course", s.getCourseCode()).put("topic", s.getTopic())
                    .put("attempts", s.getAttempts()).put("correct", s.getCorrect()).put("accuracy", s.getAccuracy())
                    .put("status", s.getStatus()).put("guesses", s.getGuesses())
                    .put("misconceptions", s.getMisconceptions()).put("hasProgress", s.hasProgress());
            if (s.hasProgress()) o.put("beforeAccuracy", s.getEarlyAccuracy()).put("nowAccuracy", s.getRecentAccuracy());
            items[i] = o.toString();
        }
        return Json.array(items);
    }

    private static String dashboardJson(StudentDashboard d) {
        return ok().put("attempts", d.attempts).put("correct", d.correct).put("accuracy", d.accuracy())
                .put("averageScore", d.averageScore).put("xp", d.experience).put("level", d.level)
                .put("levelTitle", d.levelTitle).put("xpToNextLevel", d.xpToNextLevel)
                .put("streakDays", d.streakDays).put("activeToday", d.activeToday)
                .put("studyMinutes", d.studyMinutes).put("averageFocus", d.averageFocus)
                .raw("insights", new Json.Obj().put("strongUnderstanding", d.strongUnderstanding)
                        .put("possibleGuessing", d.possibleGuessing).put("possibleMisconception", d.possibleMisconception)
                        .put("knowledgeGap", d.knowledgeGap).toString())
                .raw("knowledgeMap", topicsJson(d.knowledgeMap)).raw("weakTopics", topicsJson(d.weakTopics))
                .raw("examCountdowns", Json.stringArray(d.examCountdowns))
                .put("quizzesCompleted", d.quizzesCompleted).put("longestStreak", d.longestStreak)
                .put("helpfulPoints", d.helpfulPoints).put("recurringMistakes", d.recurringMistakes)
                .put("friendCount", d.friendCount).put("bestSharedStreak", d.bestSharedStreak)
                .put("achievementsUnlocked", d.achievementsUnlocked).put("achievementsTotal", d.achievementsTotal)
                .raw("nextStep", new Json.Obj().put("text", d.nextStep).put("course", d.nextStepCourse)
                        .put("topic", d.nextStepTopic).toString()).toString();
    }

    private static String aiJson(AIResult r) {
        return ok().put("text", r.getText()).put("fromAI", r.isFromAI()).put("notice", r.getNotice()).toString();
    }

    private static Json.Obj ok() { return new Json.Obj().put("ok", true); }

    private static String error(String message) {
        return new Json.Obj().put("ok", false).put("error", message == null ? "Request failed." : message).toString();
    }

    // ------------------------------------------------------------- HTTP helpers

    /** Allows browser front ends on localhost (any port), file:// pages and the configured origin. */
    private void addCors(HttpExchange exchange) {
        Headers headers = exchange.getResponseHeaders();
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && (origin.startsWith("http://localhost:") || origin.equals("http://localhost")
                || origin.startsWith("http://127.0.0.1:") || origin.equals("null")
                || (!extraAllowedOrigin.isEmpty() && origin.equals(extraAllowedOrigin)))) {
            headers.set("Access-Control-Allow-Origin", origin);
            headers.set("Vary", "Origin");
        }
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
        headers.set("Access-Control-Max-Age", "600");
    }

    /**
     * POST /api/notes/extract-pdf?userId=... with the PDF file as the request body.
     * Returns the text so the user can check it before saving it as a note; nothing is stored here.
     */
    private String extractPdf(HttpExchange exchange, String query) throws Exception {
        hub.login(param(query, "userId"));        // only known users may upload
        byte[] pdf;
        try (InputStream input = exchange.getRequestBody()) {
            pdf = input.readNBytes(PdfTextExtractor.MAX_PDF_BYTES + 1);
        }
        PdfTextExtractor.Result r = PdfTextExtractor.extract(pdf, LectureNote.MAX_CONTENT);
        return ok().put("text", r.text).put("pages", r.pages).put("truncated", r.truncated)
                .put("characters", r.text.length()).toString();
    }

    private static String readBody(HttpExchange exchange) throws IOException, InvalidInputException {
        try (InputStream input = exchange.getRequestBody()) {
            byte[] bytes = input.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) throw new InvalidInputException("Request body is larger than 64 KB.");
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    private static void send(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    /** Reads one query-string parameter (URL-decoded), or "" when absent. */
    static String param(String query, String name) {
        if (query == null || query.isEmpty()) return "";
        String[] pairs = query.split("&");
        for (String pair : pairs) {
            int equals = pair.indexOf('=');
            String key = equals < 0 ? pair : pair.substring(0, equals);
            if (URLDecoder.decode(key, StandardCharsets.UTF_8).equals(name)) {
                return equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8).trim();
            }
        }
        return "";
    }

    private static int intParam(String query, String name, int defaultValue) throws InvalidInputException {
        String value = param(query, name);
        if (value.isEmpty()) return defaultValue;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException bad) {
            throw new InvalidInputException(name + " must be a whole number.");
        }
    }
}
