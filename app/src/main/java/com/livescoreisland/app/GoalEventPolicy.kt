package com.livescoreisland.app

internal data class GoalEventDecision(
    val primed: Boolean,
    val seenIds: Set<String>,
    val newlyConfirmedIds: List<String>
)

internal object GoalEventPolicy {
    fun isConfirmedGoal(type: String, comment: String): Boolean {
        val t = type.lowercase()
        val c = comment.lowercase()
        if (listOf("no goal", "goal disallowed", "overturned", "cancelled", "canceled", "var review").any { c.contains(it) }) return false
        return t.contains("goal") || Regex("\\b(scored|own goal|penalty goal)\\b").containsMatchIn(c)
    }

    fun classify(
        eventIds: List<String>,
        previouslySeen: Set<String>,
        wasPrimed: Boolean,
        recoveringFromStaleData: Boolean
    ): GoalEventDecision {
        val seen = previouslySeen.toMutableSet()
        if (!wasPrimed || recoveringFromStaleData) {
            seen.addAll(eventIds)
            return GoalEventDecision(true, seen, emptyList())
        }
        val fresh = eventIds.distinct().filter { it.isNotBlank() && seen.add(it) }
        return GoalEventDecision(true, seen, fresh)
    }
}
