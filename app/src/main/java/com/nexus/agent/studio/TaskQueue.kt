package com.nexus.agent.studio

import com.nexus.agent.Graph
import com.nexus.agent.linux.LinuxManager
import com.nexus.agent.linux.Sink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TaskStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

data class StudioTask(val id: Long, val name: String, val status: TaskStatus, val startedAt: Long = 0, val endedAt: Long = 0)

/**
 * Antrean build/instal/clone di atas slot tunggal [LinuxManager]: tugas kedua tidak ditolak,
 * tetapi menunggu giliran, punya status, dan bisa dibatalkan.
 */
object TaskQueue {
    private class Job(val id: Long, val block: (Sink) -> Boolean, val onDone: ((Boolean) -> Unit)?)

    val tasks = MutableStateFlow<List<StudioTask>>(emptyList())
    private val channel = Channel<Job>(Channel.UNLIMITED)
    private var counter = 0L

    init {
        Graph.scope.launch(Dispatchers.Default) {
            for (job in channel) execute(job)
        }
    }

    @Synchronized
    fun enqueue(name: String, onDone: ((Boolean) -> Unit)? = null, block: (Sink) -> Boolean): Long {
        val id = ++counter
        tasks.update { (it + StudioTask(id, name, TaskStatus.QUEUED)).takeLast(30) }
        channel.trySend(Job(id, block, onDone))
        return id
    }

    val isIdle: Boolean get() = tasks.value.none { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }

    fun cancel(id: Long) {
        val t = tasks.value.firstOrNull { it.id == id } ?: return
        when (t.status) {
            TaskStatus.QUEUED -> set(id) { it.copy(status = TaskStatus.CANCELLED) }
            TaskStatus.RUNNING -> LinuxManager.cancel()
            else -> Unit
        }
    }

    fun clearFinished() = tasks.update { l -> l.filter { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING } }

    private fun set(id: Long, block: (StudioTask) -> StudioTask) = tasks.update { l -> l.map { if (it.id == id) block(it) else it } }

    private suspend fun execute(job: Job) {
        var result: Boolean? = null
        while (true) {
            val t = tasks.value.firstOrNull { it.id == job.id } ?: return
            if (t.status == TaskStatus.CANCELLED) {
                job.onDone?.invoke(false)
                return
            }
            // Tugas dari tab lain (atau agen) mungkin sedang memakai slot.
            LinuxManager.busy.first { it == null }
            if (tasks.value.firstOrNull { it.id == job.id }?.status == TaskStatus.CANCELLED) continue
            val started = LinuxManager.runTask(t.name) { sink -> job.block(sink).also { result = it } }
            if (started) break
        }
        set(job.id) { it.copy(status = TaskStatus.RUNNING, startedAt = System.currentTimeMillis()) }
        LinuxManager.busy.first { it == null }
        val status = when (result) {
            true -> TaskStatus.DONE
            false -> TaskStatus.FAILED
            null -> TaskStatus.CANCELLED
        }
        set(job.id) { it.copy(status = status, endedAt = System.currentTimeMillis()) }
        job.onDone?.invoke(result == true)
    }
}
