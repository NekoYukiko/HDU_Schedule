package com.schedule.hdu.model

/** 保存前发现的冲突：与哪门课、哪条安排冲突。 */
data class ConflictInfo(
    val otherCourse: Course,
    val otherSession: Session
)

/** 周视图中互相重叠的两块。 */
data class ConflictPair(
    val first: Occurrence,
    val second: Occurrence
)

fun Session.overlapsWith(other: Session): Boolean {
    if (dayOfWeek != other.dayOfWeek) return false
    if (startPeriod > other.endPeriod || other.startPeriod > endPeriod) return false
    return weeks.intersect(other.weeks).isNotEmpty()
}

fun findConflicts(
    targetCourse: Course,
    targetSession: Session,
    allCourses: List<CourseWithSessions>
): List<ConflictInfo> = buildList {
    allCourses.forEach { item ->
        if (item.course.id == targetCourse.id) return@forEach
        item.sessions.forEach { other ->
            if (targetSession.overlapsWith(other)) {
                add(ConflictInfo(item.course, other))
            }
        }
    }
}

fun findConflictPairs(occurrences: List<Occurrence>): List<ConflictPair> {
    val pairs = mutableListOf<ConflictPair>()
    for (i in occurrences.indices) {
        for (j in i + 1 until occurrences.size) {
            val a = occurrences[i]
            val b = occurrences[j]
            if (a.course.id == b.course.id) continue
            if (a.session.dayOfWeek != b.session.dayOfWeek) continue
            if (a.session.startPeriod > b.session.endPeriod ||
                b.session.startPeriod > a.session.endPeriod
            ) continue
            pairs.add(ConflictPair(a, b))
        }
    }
    return pairs
}

fun conflictSessionIds(pairs: List<ConflictPair>): Set<Long> =
    pairs.flatMap { listOf(it.first.session.id, it.second.session.id) }.toSet()
