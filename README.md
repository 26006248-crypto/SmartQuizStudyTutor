# SmartQuiz – UM Learning Hub

A personalised learning app for Universiti Malaya students in any faculty, programme, year or semester.
WIX1002 FOP Hackathon · Track: **Student Learning & Education** · SDG 4 (Quality Education)

**SDG 4:** students practise with adaptive quizzes, see which topics are weak, and get AI explanations
and study advice for free. Students in any faculty can use it, and lecturers can spot topics the whole class struggles with.

## Features

| Area | Feature |
|---|---|
| Accounts | Student and instructor login; student registration with a profile (name, matric number, faculty, programme, year, semester) |
| My Courses | Add, edit and remove any course (nothing is hard-coded), with an optional exam date and countdown |
| Adaptive quiz | Picks the next question from the student's history. After a wrong answer it stays on the same topic, easier when an easier question exists. After a correct one it goes harder, and it prefers weak topics. Every quiz is saved to **Quiz history** |
| Exam simulator | Timed EXAM mode with a fixed paper mixing easy, medium and hard questions (ordered easy → hard). No feedback until the time is up or the student submits, then a full result sheet |
| True/false | `TrueFalseQuestion` (extends `MCQQuestion`) accepts A/B, true/false or t/f |
| Confidence check | Not sure / Somewhat / Very confident → *Strong understanding, Possible guessing, Possible misconception, Knowledge gap* |
| AI Tutor | Explains a wrong answer (falls back to the stored explanation when offline) |
| AI Quiz Generator | Builds questions from a topic and/or pasted lecture notes (Easy/Medium/Hard, MCQ/Short/Mixed, 1–10 questions, coverage summary). You can preview, edit or remove questions before saving them to the personal bank (student) or the course bank (instructor). Every generated question is labelled as an AI practice question, not an official UM exam paper |
| My Notes → quiz | Save pasted lecture notes. The app splits them into sections S1, S2, …, generates MCQ/TF/Short/Mixed questions in which each question names the section it came from, and shows a topic summary. The **Lecture Coverage Indicator** shows which sections already have saved questions |
| AI recommendations | Suggests 3 topics to study next (falls back to rule-based advice when offline) |
| Misconception detector | Finds questions answered wrong repeatedly or wrong while very confident, and shows the most common wrong answer. The AI can then analyse these patterns (built-in analysis when offline) |
| Analytics | Knowledge map (Mastered / Almost Mastered / Learning / Needs Practice / Weak Topic, plus first vs latest accuracy per topic), weak topics, mistake notebook, daily and longest streak, XP and level (Freshie → UM Legend), learning timeline (per-day trend) and a **recommended next step** on the dashboard |
| Achievements | 13 milestones (first answer, 50 answers, 5 quizzes, topic mastered, +20-point improvement, misconception fixed, 3/7/30-day streaks, 300 focused minutes, first spark, 7-day spark, helpful answer) |
| Study Sparks | Add a friend by user ID or matric number. Both studying on the same day keeps a **shared streak** alive, with milestones at 3/7/14/30/50/100 days. This is separate from the personal daily streak |
| Study buddies | Suggests classmates who share your courses and are strong where you are weak (and vice versa) |
| Course forum + Question Bounty | Ask a question in a course forum with an optional bounty (0–50). The asker marks one reply helpful, and its author earns the points (shown on the dashboard and added to XP). Instructors can moderate (delete posts) |
| Study tracker | Logs minutes and focus score for each course and topic |
| Reports | Student performance report → `data/report.txt`; instructor class report (most-missed questions, students who may need help) → `data/class_report.txt` |
| Interfaces | Text menu (Scanner) **and** a JSON HTTP API on `http://localhost:8080` for a web front end (see [API.md](API.md)) |

## How it meets the hackathon rules

- **Java only, at least 10 classes:** 30+ classes in `src/` (`model`, `storage`, `ai`, `service`, `app`).
- **Text menu with Scanner:** `app/ConsoleMenu.java`, with a menu for each role. Invalid input is asked again and never crashes the program.
- **Plain arrays only:** every record is stored in arrays such as `Question[]` with an `int` counter (`model/QuizManager.java`). Searching, adding and deleting use loops, and sorting uses bubble or selection sort. No ArrayList, HashMap or other collections are used.
- **Text files:** all data is saved to `.txt` files in `data/` after every change and reloaded on start. The formats are in [DATA_FORMATS.md](DATA_FORMATS.md).
- **AI integration:** all AI calls go through `ai/AIHelper.ask(String prompt)` using `HttpURLConnection`. JSON is built and parsed with String methods. The key is read from `config.txt`. When the key or the internet is missing, `AIServiceException` is thrown, caught, and a fallback is shown. Every AI reply is appended to `data/ai_log.txt`.
- **Inheritance and polymorphism:** `User` → `Student`/`Instructor`, `Question` → `MCQQuestion` → `TrueFalseQuestion` and `Question` → `ShortAnswerQuestion`, and `ForumPost` → `ForumThread`/`ForumReply` are abstract parents with overridden `evaluateAnswer`, `getRoleSummary`, `getPostType` and similar methods.
- **API key safety:** the key is only read from `config.txt` (git-ignored). At startup the app prints just whether a key was loaded and its length, never the key. The key is sent only to an `https://` URL, and any key-like text is redacted from error messages and `ai_log.txt`.
- **Custom exceptions:** `InvalidInputException`, `DuplicateRecordException`, `StorageFullException`, `RecordNotFoundException`, `PermissionDeniedException` and `AIServiceException`.

## Setup for the evaluator

1. Install JDK 17 or later.
2. (Optional, for live AI) copy `config.example.txt` to `config.txt` in the project folder and fill in `API_KEY`, `API_URL` and `API_MODEL`. Without it the app still works and shows built-in fallback messages.
3. Demo accounts are created on the first run: **S001** (student) and **I001** (instructor).

### NetBeans
Open the project and press **Run**. The main class is `smartquizstudytutor.SmartQuizStudyTutor`, and data is saved in `data/` inside the project folder.

### Command line (PowerShell, from the project folder)
```powershell
New-Item -ItemType Directory -Force build\classes | Out-Null
javac -encoding UTF-8 -d build\classes (Get-ChildItem -Recurse src -Filter *.java).FullName
java -cp build\classes smartquizstudytutor.SmartQuizStudyTutor
```
To run only the API server for a web front end, use:
```powershell
java -cp build\classes smartquizstudytutor.SmartQuizStudyTutor --server
```
Options: `--port=8080`, `--data=data`, `--config=config.txt`. You can also start the server from the main menu (option 3).

## Tests
Run these from the project folder. They use throwaway data in `build\` and never touch `data\` or `config.txt`. The AI is always offline during the API tests.
```powershell
powershell -ExecutionPolicy Bypass -File tests\run_api_tests.ps1
powershell -ExecutionPolicy Bypass -File tests\run_mastery_check.ps1
```
- `run_api_tests.ps1` runs `api_compat.ps1` (the original endpoints) and `api_features.ps1 -Phase 1`. It then restarts the server on the same data and runs `-Phase 2` (persistence), comparing every HTTP status with `tests\expected\`.
- `run_mastery_check.ps1` checks every mastery threshold boundary.

## Project structure
```
src/model/      User, Student, Instructor, Question, MCQQuestion, TrueFalseQuestion, ShortAnswerQuestion,
                QuizAttempt, QuizSession, LectureNote, StudyLog, Course, Friendship, ForumPost, ForumThread,
                ForumReply, QuizManager + SocialManager (arrays) + custom exceptions
src/storage/    DataStore (.txt load/save), TextCodec (safe '|' escaping), DemoData (first-run seed)
src/ai/         AIHelper, AIServiceException, AITutor (prompts + parsing), GeneratedQuiz
src/service/    LearningHub (business rules), SocialService (Study Sparks, forum, buddies), Analytics,
                AdaptiveQuizEngine, TopicStat, MistakePattern, TimelineDay, Achievement, FriendSpark,
                StudyBuddy, StudentDashboard, AnswerResult, AIResult
src/app/        ConsoleMenu (Scanner), ApiServer (HTTP JSON), Json (String-method JSON)
member4/        Earlier Swing GUI prototype (unchanged, separate demo)
```
