package org.yamabell.app

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object Current : UpdateStatus
    data class Progress(val step: UpdateStep) : UpdateStatus
    data class Installed(val version: String) : UpdateStatus
    data class Failed(val network: Boolean) : UpdateStatus
}

internal data class DataUpdate(val status: UpdateStatus = UpdateStatus.Idle, val revision: Int = 0) {
    val busy get() = status is UpdateStatus.Checking || status is UpdateStatus.Progress
}

internal class ReportUpdates(private val store: BearStore) {
    private val mutable = MutableStateFlow(DataUpdate())
    val data = mutable.asStateFlow()

    suspend fun refresh() {
        val before = mutable.value
        if (before.busy || !mutable.compareAndSet(before, before.copy(status = UpdateStatus.Checking))) return
        try {
            val installed = store.update { step -> mutable.value = before.copy(status = UpdateStatus.Progress(step)) }
            mutable.value = if (installed == null) before.copy(status = UpdateStatus.Current)
            else DataUpdate(UpdateStatus.Installed(installed), before.revision + 1)
        } catch (cancelled: CancellationException) {
            mutable.value = before
            throw cancelled
        } catch (failure: Exception) {
            val network = failure is UnknownHostException || failure is SocketTimeoutException || failure is ConnectException
            mutable.value = before.copy(status = UpdateStatus.Failed(network))
        }
    }
}
