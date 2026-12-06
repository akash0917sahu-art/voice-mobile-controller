package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.domain.model.TaskRepeatRule

data class JarvisTask(
    val id: String,
    val title: String,
    val dueNote: String = "",
    val repeatRule: TaskRepeatRule = TaskRepeatRule.NONE,
    val completed: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

interface TaskMemoryStore {
    fun getTasks(): List<JarvisTask>
    fun addTask(task: JarvisTask)
    fun toggleTaskCompleted(id: String)
    fun updateTask(id: String, title: String, dueNote: String, repeatRule: TaskRepeatRule)
    fun removeTask(id: String)
    fun clearTasks()
}

class InMemoryTaskStore : TaskMemoryStore {
    private val items = mutableListOf<JarvisTask>()

    override fun getTasks(): List<JarvisTask> = items.toList()

    override fun addTask(task: JarvisTask) {
        items.removeAll { it.title.equals(task.title, ignoreCase = true) }
        items.add(0, task)
    }

    override fun toggleTaskCompleted(id: String) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx >= 0) {
            items[idx] = items[idx].copy(completed = !items[idx].completed)
        }
    }

    override fun updateTask(id: String, title: String, dueNote: String, repeatRule: TaskRepeatRule) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx >= 0) {
            items[idx] = items[idx].copy(title = title, dueNote = dueNote, repeatRule = repeatRule)
        }
    }

    override fun removeTask(id: String) {
        items.removeAll { it.id == id }
    }

    override fun clearTasks() {
        items.clear()
    }
}
