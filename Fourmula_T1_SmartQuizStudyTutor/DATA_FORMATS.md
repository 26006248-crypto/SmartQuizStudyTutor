# Data file formats

All files are plain UTF-8 text in the `data/` folder and are created automatically on the first run.
Each file starts with a `#` comment line that describes its format; lines starting with `#` are ignored.
Each record is one line, and its fields are separated by `|`.
Inside a field, `\` is written as `\\`, `|` as `\p`, a new line as `\n` and a carriage return as `\r`, so any text can be stored safely.
A damaged line is skipped (with a warning) instead of crashing the program.
Every save writes a temporary file first and then replaces the old file, so a crash mid-save cannot leave half a file.

| File | Fields |
|---|---|
| `users.txt` | `STUDENT\|userId\|name\|matric\|faculty\|programme\|year\|semester\|bio\|email\|passwordHash\|googleId` or `INSTRUCTOR\|userId\|name\|department\|bio\|email\|passwordHash\|googleId` |
| `journal.txt` | `studentId\|date\|mood\|text\|goalCount\|done1\|goal1\|done2\|goal2…` (one line per student per day) |
| `courses.txt` | `studentId\|courseCode\|courseName\|semester\|examDate` (examDate is `yyyy-MM-dd` or blank) |
| `questions.txt` | `type\|id\|course\|topic\|points\|difficulty\|source\|ownerId\|aiGenerated\|prompt\|answerKey\|explanation\|optionCount\|option1\|…\|optionN\|sourceRef\|noteId` |
| `attempts.txt` | `attemptId\|studentId\|questionId\|answer\|correct\|earned\|max\|course\|topic\|difficulty\|confidence\|date\|sessionId` |
| `study_logs.txt` | `logId\|studentId\|course\|topic\|minutes\|focus\|date` |
| `quiz_sessions.txt` | `sessionId\|studentId\|mode\|course\|topic\|startedAt\|deadline\|plannedCount\|answered\|correct\|earned\|max\|finished\|finishedAt\|questionCount\|questionId1\|…` |
| `notes.txt` | `noteId\|ownerId\|course\|title\|date\|content` |
| `friends.txt` | `requestId\|requesterId\|addresseeId\|status\|createdDate\|acceptedDate` |
| `forum.txt` | `THREAD\|threadId\|course\|authorId\|date\|bountyPoints\|helpfulReplyId\|title\|body` or `REPLY\|replyId\|threadId\|authorId\|date\|body` |
| `ai_log.txt` | Free text: timestamp, `PROMPT:` and `REPLY:` for every AI call. A failed call is logged as `REPLY: FAILED (offline fallback used): …`. The API key is never written. |
| `report.txt` | Latest student performance report (overwritten each time) |
| `class_report.txt` | Latest instructor class report (overwritten each time) |

Field values:
- Account fields in `users.txt` (all optional; older lines without them still load):
  - `bio`: up to 320 characters.
  - `email`: lower case, used to log in.
  - `passwordHash`: `pbkdf2$iterations$salt$hash` (PBKDF2-HMAC-SHA256, Base64). The password itself is never stored.
  - `googleId`: the Google account ID, set by "Sign in with Google".
  - An account with a password or Google ID needs a login token for every request that acts as it. Accounts with neither (the shared demo accounts) open with the user ID alone.
- `type`: `MCQ`, `TF` or `SHORT`.
  - For MCQ, `answerKey` is a letter (`A`–`F`).
  - TF is stored like an MCQ with the options `True|False`, so `A` means true and `B` means false.
  - For SHORT, `answerKey` lists the accepted answers separated by `;`.
- `sourceRef` / `noteId` (optional, at the end of a question line):
  - These are set on AI questions generated from a saved note.
  - `sourceRef` is the section of the note the question came from (`S1`, `S2`, …). It drives the Lecture Coverage Indicator.
  - Older lines without these two fields still load.
- `sessionId` (optional, the last field of an attempt):
  - It names the quiz the answer belongs to.
  - It is blank for answers given outside a quiz session, and older lines without it still load.
- `mode`: `PRACTICE` (adaptive, feedback after each answer) or `EXAM` (fixed timed paper, results only after it ends).
  - `deadline` is an ISO date-time for exams and is blank for practice.
  - `questionCount` + the IDs list an exam's fixed questions, or the questions asked so far in practice.
- `status` (friends): `PENDING` until the other student accepts, then `ACCEPTED` with an `acceptedDate`. A declined request is deleted.
- `bountyPoints`: 0–50. A helpful answer earns the bounty, or 10 points when there is no bounty. `helpfulReplyId` is blank until the asker picks one.
- `difficulty`: `EASY`, `MEDIUM` or `HARD`.
- `source`: `INSTRUCTOR` (course bank), `AI_SHARED` (AI question saved by an instructor) or `PERSONAL` (a student's own bank, where `ownerId` is the student).
- `confidence`: `1` = Not sure, `2` = Somewhat confident, `3` = Very confident.
- `date`: `yyyy-MM-dd`. Date-times: `yyyy-MM-ddTHH:mm:ss`.

`config.txt` (in the project folder, not in `data/`) uses `KEY=VALUE` lines:
- `API_KEY`, `API_URL` (must be `https://`) and `API_MODEL` (`MODEL` also works);
- optionally `ALLOWED_ORIGIN`.

It is listed in `.gitignore` and must never be committed.
