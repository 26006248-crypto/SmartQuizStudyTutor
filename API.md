# HTTP API

Base URL: `http://localhost:8080/api`. Start it with `--server` or with main menu option 3. It listens on 127.0.0.1 only.
Request and response bodies are JSON. A success looks like `{"ok":true,...}` and a failure looks like `{"ok":false,"error":"..."}`.
Status codes: 400 for invalid input, 403 when the action isn't allowed, 404 when something isn't found, 409 for a duplicate, and 503 when the AI is offline (the response then also includes `"aiOffline":true`).
CORS allows `http://localhost:*`, `http://127.0.0.1:*`, pages opened from a file, and the optional `ALLOWED_ORIGIN` from `config.txt`.

| Method | Path | Body / query | Notes |
|---|---|---|---|
| GET | `/health` | – | Also reports `aiConfigured` |
| POST | `/login` | `{userId}` | Returns the user and profile |
| POST | `/register` | `{userId,name,matric,faculty,programme,year,semester}` | New student |
| GET | `/profile` | `?userId=` | |
| POST/PUT | `/profile` | `{userId, name?, matric?, faculty?, programme?, year?, semester?}` | Blank or missing fields keep their value |
| GET | `/courses` | `?studentId=` | My Courses |
| POST | `/courses` | `{studentId,code,name,semester,examDate?}` | |
| PUT | `/courses` | `{studentId,code,name?,semester?,examDate?}` | `examDate:""` clears it |
| DELETE | `/courses` | `?studentId=&code=` | |
| GET | `/questions` | `?userId=&course=&topic=` | Course bank + the student's personal bank. Answers are hidden for students on shared questions |
| POST | `/questions` | `{userId,course,topic,prompt,points,difficulty,type?,options?[],answer,explanation?,aiGenerated?}` | `type:"TF"` with `answer` true/false makes a true/false question. Otherwise, options give an MCQ and no options give a short answer. Instructor → course bank, student → personal bank |
| PUT | `/questions` | same fields + `questionId` | Owner or instructor only |
| DELETE | `/questions` | `?userId=&questionId=` | |
| POST | `/quiz/start` | `{studentId,course,topic?,count(1-50),mode(PRACTICE\|EXAM),minutes(1-300, exam only)}` | Returns `session`. An EXAM fixes a balanced paper (easy → hard) and a deadline |
| GET | `/quiz/next` | With a session: `?studentId=&sessionId=`. Without one (old style): `?studentId=&course=&topic=&exclude=Q001,Q002&lastQuestionId=&lastCorrect=true\|false` | Adaptive pick (practice) or the next exam question. The answer is hidden. `finished:true` when none are left. The session state is included when `sessionId` is given |
| POST | `/quiz/submit` | `{studentId,questionId,answer,confidence(1-3),sessionId?}` | Returns correct, earned, correctAnswer, insight and explanation. During an unfinished EXAM it returns only `recorded:true,resultsHidden:true`. Answering the same question twice in a quiz → 400. After the deadline → 400 "Time is up" |
| POST | `/quiz/finish` | `{studentId,sessionId}` | Ends the quiz. Returns the final `session` (score) and every `answers` entry |
| GET | `/quiz/history` | `?studentId=` | All quizzes, newest first. Scores are hidden for running exams |
| GET | `/quiz/session` | `?studentId=&sessionId=` | One quiz plus its answers (`answers:[]` and `resultsHidden:true` while an exam runs). Another student's quiz → 403 |
| GET | `/mistakes` | `?studentId=&limit=20` | Mistake notebook |
| POST | `/study-logs` | `{studentId,course,topic,minutes,focus}` | |
| GET | `/study-logs` | `?studentId=` | |
| GET | `/knowledge-map` | `?studentId=` | Also available at `/analytics/knowledge-map` |
| GET | `/dashboard` | `?studentId=` | Level, XP, streak, insights, knowledge map (status: Mastered / Almost Mastered / Learning / Needs Practice / Weak Topic), weak topics, exam countdowns, plus `quizzesCompleted`, `longestStreak`, `helpfulPoints`, `recurringMistakes`, `friendCount`, `bestSharedStreak`, `achievementsUnlocked/Total` and `nextStep{text,course,topic}` |
| GET | `/timeline` | `?studentId=&days=30` | One row per day: answered, correct, accuracy (-1 = no answers), studyMinutes, quizzesCompleted, topics |
| GET | `/achievements` | `?studentId=` | 13 milestones with progress / target / unlocked |
| GET | `/misconceptions` | `?studentId=` | Recurring mistakes (wrong 2+ times, or wrong while very confident), with the most common wrong answer and a diagnosis |
| GET | `/notes` | `?userId=` | My saved lecture notes (without content) |
| POST | `/notes` | `{userId,course,title,content}` | Saves a note (up to 20,000 characters, pasted text). Returns the note and its section count |
| GET | `/notes/coverage` (also `/note`) | `?userId=&noteId=` | The note's content plus per-section `coverage` (questions saved from each section), `coveredSections` and `coveragePercent`. Owner only |
| DELETE | `/notes` | `?userId=&noteId=` | Saved questions are kept |
| GET | `/friends` | `?studentId=` | Study Sparks: `friends` (sharedStreak, longestSharedStreak, youActiveToday, friendActiveToday, milestones, daysToNextMilestone, message), plus `incoming` and `outgoing` requests |
| POST | `/friends/request` | `{studentId,friend}` (user ID or matric number) | If they already asked you, the request is accepted at once |
| POST | `/friends/respond` | `{studentId,requestId,accept:true\|false}` | Only the person asked can answer. Declining deletes the request |
| DELETE | `/friends` | `?studentId=&friendId=` | |
| GET | `/study-buddies` | `?studentId=&limit=5` | Students in your courses with complementary strengths |
| GET | `/forum/threads` | `?userId=&course=` | Newest first, with replyCount, bounty and answered |
| POST | `/forum/threads` | `{userId,course,title,body,bounty(0-50)?}` | Question Bounty: a helpful answer earns the bounty (10 when there is none) |
| GET | `/forum/thread` | `?userId=&threadId=` | Thread + replies (`helpful:true` marks the chosen one) |
| POST | `/forum/replies` | `{userId,threadId,body}` | |
| POST | `/forum/helpful` | `{userId,threadId,replyId}` | Only the asker. Not your own reply. The choice is final |
| DELETE | `/forum/posts` | `?userId=&postId=` | The author, or any instructor (moderation). Deleting a thread deletes its replies. A reply marked helpful can't be deleted |
| GET | `/report` | `?studentId=` | Also writes `data/report.txt` |
| GET | `/instructor/report` | `?instructorId=` | Also writes `data/class_report.txt` |
| POST | `/ai/explain` | `{studentId,questionId,answer,confidence}` | `fromAI:false` and a `notice` when the built-in fallback is used |
| POST | `/ai/recommend-topics` | `{studentId}` | Same fallback behaviour |
| POST | `/ai/generate-quiz` | `{userId,course,topic?,notes?,difficulty,type(MCQ\|TF\|SHORT\|MIXED),count(1-10)}` | Returns unsaved drafts for preview and edit. Save each one with `POST /questions` and `aiGenerated:true`. See the response fields below |
| POST | `/ai/generate-from-note` | `{userId,noteId,topic?,difficulty,type,count}` | Same response, plus `noteId`. Each draft carries `sourceRef` (`S1`…) and `noteId`. Saving them with `sourceRef`/`noteId` updates `/notes/coverage` |
| POST | `/ai/misconceptions` | `{studentId}` | AI analysis of mistake patterns. Uses the built-in rule-based analysis (`fromAI:false`) when offline |

Response fields of `/ai/generate-quiz` and `/ai/generate-from-note`:
- `coverage` / `summary`: the topic summary.
- `disclaimer`.
- `drafts`: the unsaved questions.
- `coverageIndicator{sections,covered,percent,details[]}`: the Lecture Coverage Indicator.

Every question JSON also includes `sourceRef` and `noteId` (blank when not from a note).
Every attempt JSON includes `sessionId`.
All older request shapes still work unchanged.

Quick test (PowerShell):
```powershell
curl.exe -s http://localhost:8080/api/health
curl.exe -s -X POST http://localhost:8080/api/login -H "Content-Type: application/json" --data-binary '{\"userId\":\"S001\"}'
curl.exe -s "http://localhost:8080/api/quiz/next?studentId=S001&course=WIX1002"
```
