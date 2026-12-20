package com.vaultscope.client.features.services

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.cancel
import com.vaultscope.client.core.deleteService
import com.vaultscope.client.core.ocdReinstall
import com.vaultscope.client.core.ocdRuntime
import com.vaultscope.client.core.power
import com.vaultscope.client.core.reinstall
import com.vaultscope.client.core.rename
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.service
import com.vaultscope.client.core.uncancel
import com.vaultscope.client.core.userMessage
import com.vaultscope.client.model.OcdRuntime
import com.vaultscope.client.model.PowerAction
import com.vaultscope.client.model.Service
import com.vaultscope.client.ui.Changes
import com.vaultscope.client.ui.LocalMessenger
import com.vaultscope.client.ui.Messenger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** State and actions for one service's screen. Shared by every kind of service. */
@Stable
class ServiceController(
    initial: Service,
    private val scope: CoroutineScope,
    private val messenger: Messenger,
    private val haptics: HapticFeedback,
) {
    var service by mutableStateOf(initial)
        private set
    var runtime by mutableStateOf<OcdRuntime?>(null)
        private set
    var busyPower by mutableStateOf<PowerAction?>(null)
        private set
    var isWorking by mutableStateOf(false)
        private set
    var deleted by mutableStateOf(false)
        private set

    private var followUp: Job? = null

    suspend fun refresh() {
        try {
            service = Api.service(service.id)
        } catch (e: Exception) {
            e.rethrowIfCancelled()
        }
        if (service.kind.isContainer) refreshRuntime()
    }

    private suspend fun refreshRuntime() {
        try {
            runtime = Api.ocdRuntime(service.id)
        } catch (e: Exception) {
            e.rethrowIfCancelled()
        }
    }

    /** Power and lifecycle actions run as jobs on the server, so check back a few times after one. */
    private fun scheduleFollowUp() {
        followUp?.cancel()
        followUp = scope.launch {
            for (seconds in listOf(2L, 5L, 10L, 20L)) {
                delay(seconds * 1000)
                refresh()
            }
        }
    }

    fun stopFollowUp() {
        followUp?.cancel()
        followUp = null
    }

    fun power(action: PowerAction) {
        if (busyPower != null) return
        scope.launch {
            busyPower = action
            try {
                Api.power(service.id, action)
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                messenger.show(action.progress)
                scheduleFollowUp()
            } catch (e: Exception) {
                e.rethrowIfCancelled()
                messenger.show(e.userMessage)
            } finally {
                busyPower = null
            }
        }
    }

    fun rename(name: String) = run("Renamed") {
        Api.rename(service.id, name)
        service = service.copy(name = name)
        Changes.services.tryEmit(Unit)
    }

    fun cancel(immediately: Boolean) = run(if (immediately) "Service cancelled" else "Service will end at the end of the billing period") {
        Api.cancel(service.id, immediately)
        refresh()
        Changes.services.tryEmit(Unit)
    }

    fun uncancel() = run("Cancellation withdrawn") {
        Api.uncancel(service.id)
        refresh()
        Changes.services.tryEmit(Unit)
    }

    fun delete() = run("Service deleted") {
        Api.deleteService(service.id)
        Changes.services.tryEmit(Unit)
        deleted = true
    }

    fun reinstall(os: String) = run("Reinstall started") {
        Api.reinstall(service.id, os)
        scheduleFollowUp()
    }

    fun reinstallContainer() = run("Reinstall started") {
        Api.ocdReinstall(service.id)
        scheduleFollowUp()
    }

    private fun run(success: String, block: suspend () -> Unit) {
        if (isWorking) return
        scope.launch {
            isWorking = true
            try {
                block()
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                messenger.show(success)
            } catch (e: Exception) {
                e.rethrowIfCancelled()
                messenger.show(e.userMessage)
            } finally {
                isWorking = false
            }
        }
    }
}

@Composable
fun rememberServiceController(service: Service): ServiceController {
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current
    val haptics = LocalHapticFeedback.current
    val controller = remember(service.id) { ServiceController(service, scope, messenger, haptics) }
    DisposableEffect(controller) { onDispose { controller.stopFollowUp() } }
    return controller
}
