package com.livescoreisland.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalEventPolicyTest {
    @Test fun firstSnapshotIsBaselineAndDoesNotReplayOldGoals() {
        val result = GoalEventPolicy.classify(listOf("g1", "g2"), emptySet(), false, false)
        assertTrue(result.primed)
        assertEquals(setOf("g1", "g2"), result.seenIds)
        assertTrue(result.newlyConfirmedIds.isEmpty())
    }

    @Test fun onlyPreviouslyUnseenConfirmedEventsAreQueuedInTimelineOrder() {
        val result = GoalEventPolicy.classify(listOf("g1", "g2", "g2", "g3"), setOf("g1"), true, false)
        assertEquals(listOf("g2", "g3"), result.newlyConfirmedIds)
    }

    @Test fun reconnectRecoveryMarksEventsSeenWithoutReplayingThem() {
        val result = GoalEventPolicy.classify(listOf("old", "during-outage"), setOf("old"), true, true)
        assertTrue(result.newlyConfirmedIds.isEmpty())
        assertEquals(setOf("old", "during-outage"), result.seenIds)
    }

    @Test fun cancelledOrOverturnedGoalIsNotConfirmed() {
        assertFalse(GoalEventPolicy.isConfirmedGoal("goal", "Goal disallowed after VAR"))
        assertFalse(GoalEventPolicy.isConfirmedGoal("review", "No goal"))
        assertTrue(GoalEventPolicy.isConfirmedGoal("goal", "A. Player scores"))
    }

    @Test fun scoreCorrectionDoesNotBecomeAGoalEvent() {
        val result = GoalEventPolicy.classify(emptyList(), setOf("g1"), true, false)
        assertTrue(result.newlyConfirmedIds.isEmpty())
        assertEquals(setOf("g1"), result.seenIds)
    }

    @Test fun secondPollCannotReplayAnAlreadyConsumedGoalId() {
        val first = GoalEventPolicy.classify(listOf("g9"), emptySet(), true, false)
        val second = GoalEventPolicy.classify(listOf("g9"), first.seenIds, first.primed, false)
        assertEquals(listOf("g9"), first.newlyConfirmedIds)
        assertTrue(second.newlyConfirmedIds.isEmpty())
    }
}
