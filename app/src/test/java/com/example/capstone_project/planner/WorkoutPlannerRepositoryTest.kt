package com.example.capstone_project.planner

import com.example.capstone_project.recognition.RecognizedExercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WorkoutPlannerRepositoryTest {
    private val benchPress = RecognizedExercise(0, "bench press")
    private val pushUp = RecognizedExercise(14, "push up")

    @Test
    fun restoresSavedItemsWhenStoredDateMatchesToday() {
        val storage = FakePlannerStorage()
        val firstRepository = WorkoutPlannerRepository(storage) { "2026-05-11" }
        firstRepository.addSupportedExercise(benchPress)

        val secondRepository = WorkoutPlannerRepository(storage) { "2026-05-11" }
        val snapshot = secondRepository.loadForToday()

        assertEquals("2026-05-11", snapshot.plannerDate)
        assertEquals(listOf("bench press"), snapshot.items.map { it.label })
    }

    @Test
    fun resetsToEmptyWhenStoredDateIsFromPreviousDay() {
        val storage = FakePlannerStorage()
        val yesterdayRepository = WorkoutPlannerRepository(storage) { "2026-05-10" }
        yesterdayRepository.addSupportedExercise(benchPress)

        val todayRepository = WorkoutPlannerRepository(storage) { "2026-05-11" }
        val snapshot = todayRepository.loadForToday()

        assertEquals("2026-05-11", snapshot.plannerDate)
        assertTrue(snapshot.items.isEmpty())
    }

    @Test
    fun supportedExerciseAddAppendsItemsInInsertionOrder() {
        val repository = WorkoutPlannerRepository(FakePlannerStorage()) { "2026-05-11" }

        repository.addSupportedExercise(benchPress)
        val snapshot = repository.addSupportedExercise(pushUp)

        assertEquals(listOf("bench press", "push up"), snapshot.items.map { it.label })
        assertTrue(snapshot.items.none { it.isCustomExercise })
    }

    @Test
    fun customExerciseAddRejectsBlankInputAndTrimsValidNames() {
        val repository = WorkoutPlannerRepository(FakePlannerStorage()) { "2026-05-11" }

        try {
            repository.addCustomExercise("   ")
            fail("Expected blank custom exercise names to be rejected.")
        } catch (_: IllegalArgumentException) {
        }

        val snapshot = repository.addCustomExercise("  farmer walk  ")

        assertEquals(listOf("farmer walk"), snapshot.items.map { it.label })
        assertTrue(snapshot.items.single().isCustomExercise)
    }

    @Test
    fun checkboxTogglePersistsCompletionState() {
        val repository = WorkoutPlannerRepository(FakePlannerStorage()) { "2026-05-11" }
        val addedSnapshot = repository.addSupportedExercise(benchPress)
        val itemId = addedSnapshot.items.single().id

        repository.setCompleted(itemId, true)
        val reloadedSnapshot = repository.loadForToday()

        assertTrue(reloadedSnapshot.items.single().isCompleted)
    }

    @Test
    fun deleteRemovesOnlyTheTargetedExercise() {
        val repository = WorkoutPlannerRepository(FakePlannerStorage()) { "2026-05-11" }
        val firstSnapshot = repository.addSupportedExercise(benchPress)
        val secondSnapshot = repository.addSupportedExercise(pushUp)
        val itemToDelete = firstSnapshot.items.single().id

        val updatedSnapshot = repository.deleteExercise(itemToDelete)

        assertEquals(1, updatedSnapshot.items.size)
        assertEquals(listOf("push up"), updatedSnapshot.items.map { it.label })
        assertFalse(updatedSnapshot.items.any { it.id == itemToDelete })
        assertEquals(secondSnapshot.items.last().id, updatedSnapshot.items.single().id)
    }

    private class FakePlannerStorage : WorkoutPlannerStorage {
        private val values = mutableMapOf<String, String>()

        override fun getString(
            key: String,
            defaultValue: String?,
        ): String? = values[key] ?: defaultValue

        override fun putString(
            key: String,
            value: String,
        ) {
            values[key] = value
        }
    }
}
