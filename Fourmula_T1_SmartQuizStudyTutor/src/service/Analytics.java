package service;

import java.time.LocalDate;
import model.QuizAttempt;
import model.StudyLog;

/**
 * Learning analytics computed with loops over plain arrays: knowledge map, weak topics,
 * daily streak, XP and level.
 */
public final class Analytics {
    /** Level titles, unlocked every 200 XP. */
    private static final String[] LEVEL_TITLES = {
        "Freshie", "Explorer", "Consistent Learner", "Topic Hunter", "Scholar", "Dean's Lister", "UM Legend"
    };
    private static final int XP_PER_LEVEL = 200;

    private Analytics() { }

    /** Groups a student's attempts by course + topic. Early/recent = first 3 vs last 3 attempts. */
    public static TopicStat[] knowledgeMap(QuizAttempt[] attempts) {
        TopicStat[] stats = new TopicStat[attempts.length];
        int count = 0;
        for (QuizAttempt attempt : attempts) {
            int index = find(stats, count, attempt.getCourseCode(), attempt.getTopic());
            if (index < 0) {
                stats[count] = new TopicStat(attempt.getCourseCode(), attempt.getTopic());
                index = count++;
            }
            stats[index].addAttempt(attempt.isCorrect(), attempt.getInsight());
        }
        // Second pass: early vs recent accuracy per topic.
        for (int s = 0; s < count; s++) {
            int total = stats[s].getAttempts();
            int window = Math.min(3, total / 2);
            int seen = 0;
            for (QuizAttempt attempt : attempts) {
                if (!sameTopic(attempt, stats[s].getCourseCode(), stats[s].getTopic())) continue;
                if (seen < window) stats[s].addEarly(attempt.isCorrect());
                if (seen >= total - window) stats[s].addRecent(attempt.isCorrect());
                seen++;
            }
        }
        TopicStat[] result = new TopicStat[count];
        for (int i = 0; i < count; i++) result[i] = stats[i];
        sortWeakestFirst(result);
        return result;
    }

    /** Selection sort: lowest accuracy first, so the weakest topics come first. */
    public static void sortWeakestFirst(TopicStat[] stats) {
        for (int i = 0; i < stats.length - 1; i++) {
            int lowest = i;
            for (int j = i + 1; j < stats.length; j++) {
                if (stats[j].getAccuracy() < stats[lowest].getAccuracy()) lowest = j;
            }
            TopicStat temp = stats[i];
            stats[i] = stats[lowest];
            stats[lowest] = temp;
        }
    }

    /** Topics whose status is "Needs Practice" or "Weak Topic" (weakest first). */
    public static TopicStat[] weakTopics(TopicStat[] map) {
        int found = 0;
        for (TopicStat stat : map) if (stat.isWeak()) found++;
        TopicStat[] result = new TopicStat[found];
        int next = 0;
        for (TopicStat stat : map) if (stat.isWeak()) result[next++] = stat;
        return result;
    }

    /** Number of topics with status Mastered. */
    public static int masteredCount(TopicStat[] map) {
        int found = 0;
        for (TopicStat stat : map) if (stat.getStatus().equals(TopicStat.MASTERED)) found++;
        return found;
    }

    /** Longest run of consecutive active days in the whole history. */
    public static int longestStreak(QuizAttempt[] attempts, StudyLog[] logs) {
        String[] days = activeDays(attempts, logs);
        int best = 0;
        int run = 0;
        LocalDate previous = null;
        for (String day : days) {
            LocalDate date;
            try {
                date = LocalDate.parse(day);
            } catch (RuntimeException badDate) {
                continue;
            }
            run = previous != null && previous.plusDays(1).equals(date) ? run + 1 : 1;
            best = Math.max(best, run);
            previous = date;
        }
        return best;
    }

    /** Distinct active dates (yyyy-MM-dd), sorted oldest first with insertion sort. */
    public static String[] activeDays(QuizAttempt[] attempts, StudyLog[] logs) {
        String[] days = new String[attempts.length + logs.length];
        int count = 0;
        for (QuizAttempt a : attempts) count = addDistinct(days, count, a.getDate());
        for (StudyLog l : logs) count = addDistinct(days, count, l.getDate());
        for (int i = 1; i < count; i++) {
            String key = days[i];
            int j = i - 1;
            while (j >= 0 && days[j].compareTo(key) > 0) {
                days[j + 1] = days[j];
                j--;
            }
            days[j + 1] = key;
        }
        String[] result = new String[count];
        for (int i = 0; i < count; i++) result[i] = days[i];
        return result;
    }

    private static int addDistinct(String[] days, int count, String day) {
        if (day == null || day.isEmpty()) return count;
        for (int i = 0; i < count; i++) if (days[i].equals(day)) return count;
        days[count] = day;
        return count + 1;
    }

    /**
     * Study Sparks shared streak: consecutive days, ending today, on which BOTH students were active.
     * If they have not both been active yet today, the streak is still alive from yesterday.
     * Days before the friendship was accepted (since) do not count.
     */
    public static int sharedStreak(QuizAttempt[] attemptsA, StudyLog[] logsA, QuizAttempt[] attemptsB, StudyLog[] logsB,
                                   LocalDate today, String since) {
        LocalDate start = parseOr(since, today);
        LocalDate day = today;
        if (!(activeOn(attemptsA, logsA, day.toString()) && activeOn(attemptsB, logsB, day.toString()))) {
            day = day.minusDays(1);
        }
        int streak = 0;
        while (!day.isBefore(start) && activeOn(attemptsA, logsA, day.toString()) && activeOn(attemptsB, logsB, day.toString())) {
            streak++;
            day = day.minusDays(1);
        }
        return streak;
    }

    private static LocalDate parseOr(String date, LocalDate fallback) {
        try {
            return date == null || date.isEmpty() ? fallback : LocalDate.parse(date);
        } catch (RuntimeException badDate) {
            return fallback;
        }
    }

    /**
     * Misconception Detector: questions answered wrongly more than once, or wrongly while very
     * confident. Also finds the wrong answer the student repeats most often. Most serious first.
     */
    public static MistakePattern[] mistakePatterns(QuizAttempt[] attempts) {
        MistakePattern[] found = new MistakePattern[attempts.length];
        int count = 0;
        for (QuizAttempt a : attempts) {
            if (a.isCorrect()) continue;
            int index = -1;
            for (int i = 0; i < count; i++) if (found[i].getQuestionId().equalsIgnoreCase(a.getQuestionId())) index = i;
            if (index < 0) {
                found[count] = new MistakePattern(a.getQuestionId(), a.getCourseCode(), a.getTopic());
                index = count++;
            }
            found[index].addWrong(a.getSubmittedAnswer(), a.getConfidence() == QuizAttempt.CONFIDENCE_VERY);
        }
        // Mark whether the latest attempt at each question was finally correct.
        for (int i = 0; i < count; i++) {
            for (int j = attempts.length - 1; j >= 0; j--) {
                if (attempts[j].getQuestionId().equalsIgnoreCase(found[i].getQuestionId())) {
                    found[i].setFixed(attempts[j].isCorrect());
                    break;
                }
            }
        }
        int kept = 0;
        for (int i = 0; i < count; i++) if (found[i].isRecurring() || found[i].getConfidentWrong() > 0) found[kept++] = found[i];
        MistakePattern[] result = new MistakePattern[kept];
        for (int i = 0; i < kept; i++) result[i] = found[i];
        // Selection sort: highest severity first.
        for (int i = 0; i < result.length - 1; i++) {
            int top = i;
            for (int j = i + 1; j < result.length; j++) if (result[j].getSeverity() > result[top].getSeverity()) top = j;
            MistakePattern temp = result[i];
            result[i] = result[top];
            result[top] = temp;
        }
        return result;
    }

    /** True when a question once answered wrongly with high confidence was later answered correctly. */
    public static boolean fixedAMisconception(QuizAttempt[] attempts) {
        for (int i = 0; i < attempts.length; i++) {
            if (attempts[i].isCorrect() || attempts[i].getConfidence() != QuizAttempt.CONFIDENCE_VERY) continue;
            for (int j = i + 1; j < attempts.length; j++) {
                if (attempts[j].getQuestionId().equalsIgnoreCase(attempts[i].getQuestionId()) && attempts[j].isCorrect()) return true;
            }
        }
        return false;
    }

    /** Learning timeline: one entry per active day (newest first), at most maxDays entries. */
    public static TimelineDay[] timeline(QuizAttempt[] attempts, StudyLog[] logs, model.QuizSession[] sessions, int maxDays) {
        String[] days = activeDays(attempts, logs);
        int size = Math.min(Math.max(maxDays, 0), days.length);
        TimelineDay[] result = new TimelineDay[size];
        for (int i = 0; i < size; i++) {
            String date = days[days.length - 1 - i];
            TimelineDay day = new TimelineDay(date);
            for (QuizAttempt a : attempts) if (date.equals(a.getDate())) day.addAnswer(a.isCorrect(), a.getTopic());
            for (StudyLog l : logs) if (date.equals(l.getDate())) day.addStudy(l.getMinutesSpent(), l.getTopic());
            for (model.QuizSession s : sessions) if (s.isFinished() && date.equals(s.getFinishedAt().length() >= 10
                    ? s.getFinishedAt().substring(0, 10) : "")) day.addQuiz();
            result[i] = day;
        }
        return result;
    }

    /** Accuracy (0-100) for one topic, or -1 if the student has never tried it. */
    public static double topicAccuracy(TopicStat[] map, String courseCode, String topic) {
        int index = find(map, map.length, courseCode, topic);
        return index < 0 ? -1 : map[index].getAccuracy();
    }

    /**
     * Daily streak: consecutive days, ending today, with at least one quiz answer or study log.
     * If nothing has been done yet today, the streak is still alive from yesterday.
     */
    public static int streak(QuizAttempt[] attempts, StudyLog[] logs, LocalDate today) {
        LocalDate day = today;
        if (!activeOn(attempts, logs, day.toString())) day = day.minusDays(1);
        int streak = 0;
        while (activeOn(attempts, logs, day.toString())) {
            streak++;
            day = day.minusDays(1);
        }
        return streak;
    }

    /** Whether the student studied or answered a question today. */
    public static boolean activeOn(QuizAttempt[] attempts, StudyLog[] logs, String date) {
        for (QuizAttempt attempt : attempts) if (date.equals(attempt.getDate())) return true;
        for (StudyLog log : logs) if (date.equals(log.getDate())) return true;
        return false;
    }

    /** XP: 10 per correct answer, 2 per attempt, 1 per 5 focused study minutes. */
    public static int experience(QuizAttempt[] attempts, StudyLog[] logs) {
        int xp = 0;
        for (QuizAttempt attempt : attempts) xp += attempt.isCorrect() ? 12 : 2;
        for (StudyLog log : logs) xp += log.getMinutesSpent() * log.getFocusScore() / 100 / 5;
        return xp;
    }

    public static int level(int xp) { return Math.min(xp / XP_PER_LEVEL, LEVEL_TITLES.length - 1) + 1; }

    public static String levelTitle(int xp) { return LEVEL_TITLES[level(xp) - 1]; }

    /** XP still needed to reach the next level (0 at the top level). */
    public static int xpToNextLevel(int xp) {
        if (level(xp) == LEVEL_TITLES.length) return 0;
        return level(xp) * XP_PER_LEVEL - xp;
    }

    public static int totalMinutes(StudyLog[] logs) {
        int total = 0;
        for (StudyLog log : logs) total += log.getMinutesSpent();
        return total;
    }

    public static double averageFocus(StudyLog[] logs) {
        if (logs.length == 0) return 0;
        int total = 0;
        for (StudyLog log : logs) total += log.getFocusScore();
        return (double) total / logs.length;
    }

    /** Counts attempts with a given insight label (e.g. "Possible guessing"). */
    public static int countInsight(QuizAttempt[] attempts, String insight) {
        int found = 0;
        for (QuizAttempt attempt : attempts) if (attempt.getInsight().equals(insight)) found++;
        return found;
    }

    private static int find(TopicStat[] stats, int count, String courseCode, String topic) {
        for (int i = 0; i < count; i++) {
            if (stats[i].getCourseCode().equalsIgnoreCase(courseCode) && stats[i].getTopic().equalsIgnoreCase(topic)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean sameTopic(QuizAttempt attempt, String courseCode, String topic) {
        return attempt.getCourseCode().equalsIgnoreCase(courseCode) && attempt.getTopic().equalsIgnoreCase(topic);
    }
}
