package study.progresspanel.data;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The plan from Junior to Specialist: how many more right answers each level needs, and the running total. */
class LevelPlanTest {
    static final LevelModel.Config CFG = LevelModel.Config.defaults();

    private static List<LevelModel.PlanStep> planFor(List<ProgressRecord> records) {
        return LevelModel.plan(LevelModel.place(records, CFG, 8), CFG);
    }

    private static int[] needed(List<LevelModel.PlanStep> plan) {
        return plan.stream().mapToInt(LevelModel.PlanStep::rightAnswersNeeded).toArray();
    }

    private static int[] totals(List<LevelModel.PlanStep> plan) {
        return plan.stream().mapToInt(LevelModel.PlanStep::totalFromNow).toArray();
    }

    @Test
    void fromScratchEveryLevelNeedsTheMinimumAndTheTotalsAdd() {
        List<LevelModel.PlanStep> plan = planFor(new ArrayList<>());
        assertEquals(List.of("junior", "mid-senior", "senior", "specialist"),
                plan.stream().map(LevelModel.PlanStep::tier).toList());
        assertEquals(List.of(5, 5, 5, 5), java.util.Arrays.stream(needed(plan)).boxed().toList());
        assertEquals(List.of(5, 10, 15, 20), java.util.Arrays.stream(totals(plan)).boxed().toList());
        assertTrue(plan.stream().noneMatch(LevelModel.PlanStep::reached));
    }

    @Test
    void aLevelBelowThePassScoreNeedsEnoughRightAnswersToLiftIt() {
        List<ProgressRecord> records = new ArrayList<>();
        LevelModelTest.add(records, "SQL", "junior", "right", 10);       // reached
        LevelModelTest.add(records, "SQL", "mid-senior", "right", 6);    // 6 of 10 = 60%
        LevelModelTest.add(records, "SQL", "mid-senior", "wrong", 4);
        List<LevelModel.PlanStep> plan = planFor(records);
        assertTrue(plan.get(0).reached());
        assertFalse(plan.get(1).reached());
        // (6 + x) / (10 + x) >= 0.7  ->  x = 4 (3 gives 9/13 = 69%, 4 gives 10/14 = 71%)
        assertEquals(List.of(0, 4, 5, 5), java.util.Arrays.stream(needed(plan)).boxed().toList());
        assertEquals(List.of(0, 4, 9, 14), java.util.Arrays.stream(totals(plan)).boxed().toList());
    }

    @Test
    void nextStepMatchesWhatTheHeadlineSays() {
        List<ProgressRecord> records = new ArrayList<>();
        LevelModelTest.add(records, "SQL", "junior", "right", 10);
        LevelModelTest.add(records, "SQL", "mid-senior", "right", 6);
        LevelModelTest.add(records, "SQL", "mid-senior", "wrong", 4);
        LevelModel.Placement placement = LevelModel.place(records, CFG, 8);
        List<LevelModel.PlanStep> plan = LevelModel.plan(placement, CFG);
        int next = LevelModel.TIERS.indexOf(placement.nextTier());
        assertEquals(placement.moreAnswersNeeded(), plan.get(next).rightAnswersNeeded());
    }

    @Test
    void aLevelThatPassesButHasALowerLevelMissingIsNotReached() {
        List<ProgressRecord> records = new ArrayList<>();
        LevelModelTest.add(records, "SQL", "junior", "right", 3);        // needs 2 more answers
        LevelModelTest.add(records, "SQL", "mid-senior", "right", 5);    // passes by itself
        List<LevelModel.PlanStep> plan = planFor(records);
        assertFalse(plan.get(0).reached());
        assertFalse(plan.get(1).reached(), "a level counts only when every level below it is reached");
        assertEquals(List.of(2, 0, 5, 5), java.util.Arrays.stream(needed(plan)).boxed().toList());
        assertEquals(List.of(2, 2, 7, 12), java.util.Arrays.stream(totals(plan)).boxed().toList());
    }

    @Test
    void everyLevelReachedMeansNothingLeftToDo() {
        List<ProgressRecord> records = new ArrayList<>();
        for (String tier : LevelModel.TIERS) {
            LevelModelTest.add(records, "SQL", tier, "right", 5);
        }
        List<LevelModel.PlanStep> plan = planFor(records);
        assertTrue(plan.stream().allMatch(LevelModel.PlanStep::reached));
        assertEquals(List.of(0, 0, 0, 0), java.util.Arrays.stream(totals(plan)).boxed().toList());
    }

    @Test
    void theRulesFileChangesThePlan() {
        LevelModel.Config strict = LevelModel.Config.parse("{\"pass_score\": 0.8, \"min_answers_per_tier\": 10}");
        List<LevelModel.PlanStep> plan = LevelModel.plan(LevelModel.place(new ArrayList<>(), strict, 8), strict);
        assertEquals(List.of(10, 10, 10, 10), java.util.Arrays.stream(needed(plan)).boxed().toList());
    }
}
