import model.QuizAttempt;
import service.Analytics;
import service.TopicStat;

/**
 * Focused check of the topic mastery thresholds (TopicStat.getStatus) through the same
 * Analytics.knowledgeMap path the dashboard uses. Run with tests\run_mastery_check.ps1.
 *
 * Rules under test (adjusted score = (correct - 0.5 * guesses) / attempts):
 *   3+ attempts: Mastered >= 85% and no confident mistakes, Almost Mastered >= 70%,
 *                Needs Practice >= 40%, otherwise Weak Topic.
 *   under 3 attempts: Needs Practice if under 40%, otherwise Learning.
 */
public class MasteryThresholdCheck {
    private static int failures = 0;

    public static void main(String[] args) {
        // name, correct (somewhat confident), guesses (correct but not sure), confident mistakes, other mistakes, expected
        check("Requirement example 92%: 12/13", 12, 0, 0, 1, TopicStat.MASTERED);
        check("All correct 4/4", 4, 0, 0, 0, TopicStat.MASTERED);
        check("Boundary exactly 85%: 17/20", 17, 0, 0, 3, TopicStat.MASTERED);
        check("Just below 85%: 21/25 = 84%", 21, 0, 0, 4, TopicStat.ALMOST_MASTERED);
        check("90% but 1 confident mistake", 9, 0, 1, 0, TopicStat.ALMOST_MASTERED);
        check("Requirement example 78%: 7/9", 7, 0, 0, 2, TopicStat.ALMOST_MASTERED);
        check("Boundary exactly 70%: 7/10", 7, 0, 0, 3, TopicStat.ALMOST_MASTERED);
        check("Just below 70%: 9/13 = 69.2%", 9, 0, 0, 4, TopicStat.NEEDS_PRACTICE);
        check("Requirement example 43%: 3/7", 3, 0, 0, 4, TopicStat.NEEDS_PRACTICE);
        check("Boundary exactly 40%: 2/5", 2, 0, 0, 3, TopicStat.NEEDS_PRACTICE);
        check("Just below 40%: 1/3 = 33%", 1, 0, 0, 2, TopicStat.WEAK);
        check("Requirement example 25%: 1/4", 1, 0, 0, 3, TopicStat.WEAK);
        check("Guess penalty: 6/6 with 2 guesses = 83%", 4, 2, 0, 0, TopicStat.ALMOST_MASTERED);
        check("Under 3 attempts: 2/2", 2, 0, 0, 0, TopicStat.LEARNING);
        check("Under 3 attempts: 1/2 = 50%", 1, 0, 0, 1, TopicStat.LEARNING);
        check("Under 3 attempts: 0/2", 0, 0, 1, 1, TopicStat.NEEDS_PRACTICE);
        System.out.println(failures == 0 ? "ALL MASTERY CHECKS PASSED" : failures + " MASTERY CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(String name, int correct, int guesses, int confidentWrong, int otherWrong, String expected) {
        int total = correct + guesses + confidentWrong + otherWrong;
        QuizAttempt[] attempts = new QuizAttempt[total];
        int n = 0;
        for (int i = 0; i < correct; i++) attempts[n] = attempt(n++, true, QuizAttempt.CONFIDENCE_SOMEWHAT);
        for (int i = 0; i < guesses; i++) attempts[n] = attempt(n++, true, QuizAttempt.CONFIDENCE_NOT_SURE);
        for (int i = 0; i < confidentWrong; i++) attempts[n] = attempt(n++, false, QuizAttempt.CONFIDENCE_VERY);
        for (int i = 0; i < otherWrong; i++) attempts[n] = attempt(n++, false, QuizAttempt.CONFIDENCE_SOMEWHAT);
        TopicStat[] map = Analytics.knowledgeMap(attempts);
        String actual = map.length == 1 ? map[0].getStatus() : "(" + map.length + " topics)";
        boolean ok = actual.equals(expected);
        if (!ok) failures++;
        System.out.printf("%s %-42s %2d/%-2d raw %5.1f%% -> %-15s (expected %s)%n", ok ? "PASS" : "FAIL", name,
                correct + guesses, total, (correct + guesses) * 100.0 / total, actual, expected);
    }

    private static QuizAttempt attempt(int index, boolean correct, int confidence) {
        return new QuizAttempt(String.format("A%05d", index + 1), "T001", String.format("Q%03d", index + 1),
                correct ? "A" : "B", correct, correct ? 5 : 0, 5, "WIX1002", "Arrays", "EASY", confidence, "2026-12-08");
    }
}
