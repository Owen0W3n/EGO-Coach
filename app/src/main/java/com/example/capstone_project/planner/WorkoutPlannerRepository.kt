package com.example.capstone_project.planner

import android.content.Context
import android.content.SharedPreferences
import com.example.capstone_project.recognition.RecognizedExercise
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class WorkoutPlannerItem(
    val id: String,
    val label: String,
    val isCompleted: Boolean,
    val isCustomExercise: Boolean,
)

data class WorkoutPlannerSnapshot(
    val plannerDate: String,
    val items: List<WorkoutPlannerItem>,
)

class WorkoutPlannerRepository internal constructor(
    private val storage: WorkoutPlannerStorage,
    private val todayProvider: () -> String = ::defaultPlannerDate,
) {
    fun loadForToday(): WorkoutPlannerSnapshot {
        val today = todayProvider()
        val storedDate = storage.getString(KEY_PLANNER_DATE, null)
        if (storedDate != today) {
            return persist(today, emptyList())
        }

        val storedItems = storage.getString(KEY_PLANNER_ITEMS, null)
        val decodedItems = decodeItems(storedItems)
        return if (storedItems != null && decodedItems.isEmpty()) {
            persist(today, emptyList())
        } else {
            WorkoutPlannerSnapshot(
                plannerDate = today,
                items = decodedItems,
            )
        }
    }

    fun addSupportedExercise(exercise: RecognizedExercise): WorkoutPlannerSnapshot =
        appendItem(
            label = exercise.label,
            isCustomExercise = false,
        )

    fun addCustomExercise(label: String): WorkoutPlannerSnapshot {
        val trimmedLabel = label.trim()
        require(trimmedLabel.isNotEmpty()) {
            "Enter an exercise name before adding it to today's planner."
        }
        return appendItem(
            label = trimmedLabel,
            isCustomExercise = true,
        )
    }

    fun setCompleted(
        itemId: String,
        isCompleted: Boolean,
    ): WorkoutPlannerSnapshot {
        val current = loadForToday()
        val updatedItems = current.items.map { item ->
            if (item.id == itemId) {
                item.copy(isCompleted = isCompleted)
            } else {
                item
            }
        }
        return persist(current.plannerDate, updatedItems)
    }

    fun deleteExercise(itemId: String): WorkoutPlannerSnapshot {
        val current = loadForToday()
        val updatedItems = current.items.filterNot { item -> item.id == itemId }
        return persist(current.plannerDate, updatedItems)
    }

    private fun appendItem(
        label: String,
        isCustomExercise: Boolean,
    ): WorkoutPlannerSnapshot {
        val current = loadForToday()
        val updatedItems = current.items + WorkoutPlannerItem(
            id = UUID.randomUUID().toString(),
            label = label,
            isCompleted = false,
            isCustomExercise = isCustomExercise,
        )
        return persist(current.plannerDate, updatedItems)
    }

    private fun persist(
        plannerDate: String,
        items: List<WorkoutPlannerItem>,
    ): WorkoutPlannerSnapshot {
        storage.putString(KEY_PLANNER_DATE, plannerDate)
        storage.putString(KEY_PLANNER_ITEMS, encodeItems(items))
        return WorkoutPlannerSnapshot(
            plannerDate = plannerDate,
            items = items,
        )
    }

    private fun encodeItems(items: List<WorkoutPlannerItem>): String {
        return buildString {
            append('[')
            items.forEachIndexed { index, item ->
                if (index > 0) append(',')
                append('{')
                append("\"").append(JSON_KEY_ID).append("\":\"").append(escapeJson(item.id)).append("\",")
                append("\"").append(JSON_KEY_LABEL).append("\":\"").append(escapeJson(item.label)).append("\",")
                append("\"").append(JSON_KEY_IS_COMPLETED).append("\":").append(item.isCompleted).append(',')
                append("\"").append(JSON_KEY_IS_CUSTOM).append("\":").append(item.isCustomExercise)
                append('}')
            }
            append(']')
        }
    }

    private fun decodeItems(serializedItems: String?): List<WorkoutPlannerItem> {
        if (serializedItems.isNullOrBlank()) return emptyList()
        return runCatching {
            OBJECT_PATTERN.findAll(serializedItems).mapNotNull { match ->
                val label = unescapeJson(match.groupValues[2]).trim()
                if (label.isBlank()) {
                    null
                } else {
                    WorkoutPlannerItem(
                        id = unescapeJson(match.groupValues[1]).ifBlank { UUID.randomUUID().toString() },
                        label = label,
                        isCompleted = match.groupValues[3].toBoolean(),
                        isCustomExercise = match.groupValues[4].toBoolean(),
                    )
                }
            }.toList()
        }.getOrElse { emptyList() }
    }

    private fun escapeJson(value: String): String = buildString(value.length) {
        value.forEach { character ->
            when (character) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(character)
            }
        }
    }

    private fun unescapeJson(value: String): String = buildString(value.length) {
        var index = 0
        while (index < value.length) {
            val character = value[index]
            if (character == '\\' && index + 1 < value.length) {
                index += 1
                append(
                    when (value[index]) {
                        '\\' -> '\\'
                        '"' -> '"'
                        'n' -> '\n'
                        'r' -> '\r'
                        't' -> '\t'
                        else -> value[index]
                    },
                )
            } else {
                append(character)
            }
            index += 1
        }
    }

    companion object {
        private const val PREFERENCES_NAME = "ego_coach_workout_planner"
        private const val KEY_PLANNER_DATE = "planner_date"
        private const val KEY_PLANNER_ITEMS = "planner_items"
        private const val JSON_KEY_ID = "id"
        private const val JSON_KEY_LABEL = "label"
        private const val JSON_KEY_IS_COMPLETED = "isCompleted"
        private const val JSON_KEY_IS_CUSTOM = "isCustomExercise"
        private val OBJECT_PATTERN = Regex(
            """\{"id":"((?:\\.|[^"])*)","label":"((?:\\.|[^"])*)","isCompleted":(true|false),"isCustomExercise":(true|false)\}""",
        )

        fun fromContext(context: Context): WorkoutPlannerRepository {
            val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            return WorkoutPlannerRepository(
                storage = SharedPreferencesWorkoutPlannerStorage(preferences),
            )
        }
    }
}

internal interface WorkoutPlannerStorage {
    fun getString(
        key: String,
        defaultValue: String?,
    ): String?

    fun putString(
        key: String,
        value: String,
    )
}

private class SharedPreferencesWorkoutPlannerStorage(
    private val sharedPreferences: SharedPreferences,
) : WorkoutPlannerStorage {
    override fun getString(
        key: String,
        defaultValue: String?,
    ): String? = sharedPreferences.getString(key, defaultValue)

    override fun putString(
        key: String,
        value: String,
    ) {
        sharedPreferences.edit().putString(key, value).apply()
    }
}

internal fun defaultPlannerDate(): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    formatter.timeZone = TimeZone.getDefault()
    return formatter.format(Date())
}
