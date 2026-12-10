package service;

import model.Question;
import model.QuizAttempt;

/**
 * Chooses the next quiz question for a student. Rules:
 * 1. After a wrong answer, stay on the same topic and go one difficulty easier.
 * 2. After a correct answer, go one difficulty harder.
 * 3. At the start, aim for the student's level on each topic and favour weak topics
 *    and questions they have not tried yet.
 */
public final class AdaptiveQuizEngine {
    /** Use when there is no previous answer in this quiz. */
    public static final int NO_PREVIOUS = -1;

    private AdaptiveQuizEngine() { }

    /**
     * @param pool         questions the student may answer (already filtered by course/topic)
     * @param history      the student's previous attempts
     * @param excludeIds   IDs already asked in this quiz
     * @param lastTopic    topic of the previous question in this quiz, or null
     * @param lastLevel    difficulty level 0-2 of the previous question, or NO_PREVIOUS
     * @param lastCorrect  whether the previous answer was correct (ignored if lastLevel is NO_PREVIOUS)
     * @return the best next question, or null when none are left
     */
    public static Question pickNext(Question[] pool, QuizAttempt[] history, String[] excludeIds,
                                    String lastTopic, int lastLevel, boolean lastCorrect) {
        TopicStat[] map = Analytics.knowledgeMap(history);
        Question best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Question q : pool) {
            if (contains(excludeIds, q.getQuestionId())) continue;
            double accuracy = Analytics.topicAccuracy(map, q.getCourseCode(), q.getTopic());
            int target;
            if (lastLevel != NO_PREVIOUS) {
                target = clamp(lastLevel + (lastCorrect ? 1 : -1));
            } else if (accuracy < 0) {
                target = 0; // never tried: start easy
            } else {
                target = accuracy < 50 ? 0 : accuracy < 80 ? 1 : 2;
            }
            int score = -10 * Math.abs(q.getDifficultyLevel() - target);
            if (lastLevel != NO_PREVIOUS && !lastCorrect && q.getTopic().equalsIgnoreCase(lastTopic)) score += 25;
            if (accuracy >= 0) score += (int) ((100 - accuracy) / 10);   // weaker topic -> higher priority
            if (!attemptedBefore(history, q.getQuestionId())) score += 6;
            else if (lastWasWrong(history, q.getQuestionId())) score += 4; // retry old mistakes
            if (score > bestScore) {
                bestScore = score;
                best = q;
            }
        }
        return best;
    }

    private static int clamp(int level) { return Math.max(0, Math.min(2, level)); }

    private static boolean contains(String[] ids, String id) {
        if (ids == null) return false;
        for (String value : ids) if (value != null && value.trim().equalsIgnoreCase(id)) return true;
        return false;
    }

    private static boolean attemptedBefore(QuizAttempt[] history, String questionId) {
        for (QuizAttempt attempt : history) if (attempt.getQuestionId().equalsIgnoreCase(questionId)) return true;
        return false;
    }

    private static boolean lastWasWrong(QuizAttempt[] history, String questionId) {
        for (int i = history.length - 1; i >= 0; i--) {
            if (history[i].getQuestionId().equalsIgnoreCase(questionId)) return !history[i].isCorrect();
        }
        return false;
    }
}
