package com.hc05.companion.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hc05.companion.core.data.ConnectivityObserver
import com.hc05.companion.core.data.HcRepository
import com.hc05.companion.core.model.ActivityLog
import com.hc05.companion.core.model.AppointmentItem
import com.hc05.companion.core.model.ConnectivityState
import com.hc05.companion.core.model.HealthWorker
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.LocalStorageStatus
import com.hc05.companion.core.model.PendingSms
import com.hc05.companion.core.model.SmsDispatchStatus
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.ui.sakhi.isUpcoming
import com.hc05.companion.core.model.VisitTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class TimePeriod {
    MORNING,
    AFTERNOON,
    EVENING
}

@Immutable
data class HomeUiState(
    val worker: HealthWorker? = null,
    val timePeriod: TimePeriod = TimePeriod.MORNING,
    val formattedDate: String = "",
    val connectivityState: ConnectivityState = ConnectivityState.OFFLINE,
    val completedCount: Int = 0,
    val totalTodayCount: Int = 0,
    val remainingCount: Int = 0,
    val urgentCount: Int = 0,
    val completionFraction: Float = 0f,
    val urgentFraction: Float = 0f,
    val prioritisedVisits: List<VisitTask> = emptyList(),
    val upcomingAppointments: List<AppointmentItem> = emptyList(),
    val recentActivity: List<ActivityLog> = emptyList(),
    val households: List<Household> = emptyList(),
    val pendingSmsList: List<PendingSms> = emptyList(),
    val queuedSmsCount: Int = 0,
    val storageStatus: LocalStorageStatus = LocalStorageStatus(),
    val isLoading: Boolean = true
)

class HomeViewModel(
    private val repository: HcRepository,
    connectivityObserver: ConnectivityObserver
) : ViewModel() {

    private data class CoreDashboardInputs(
        val worker: HealthWorker?,
        val visits: List<VisitTask>,
        val appointments: List<AppointmentItem>,
        val activity: List<ActivityLog>,
        val households: List<Household>
    )

    private val coreInputs = combine(
        repository.observeWorkerProfile(),
        repository.observeVisits(),
        repository.observeAppointments(),
        repository.observeRecentActivity(),
        repository.observeHouseholds()
    ) { worker, visits, appointments, activity, households ->
        CoreDashboardInputs(worker, visits, appointments, activity, households)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        coreInputs,
        connectivityObserver.state,
        repository.observePendingSms()
    ) { inputs, connectivity, smsQueue ->
        val visits = inputs.visits.filterNot { it.status == VisitStatus.RESCHEDULED && it.isUpcoming() }
        val total = visits.size
        val completed = visits.count { it.status == VisitStatus.COMPLETED || it.status == VisitStatus.REFERRED }
        val remaining = visits.count { it.status == VisitStatus.PENDING || it.status == VisitStatus.RESCHEDULED }
        val urgentPending = visits.count { it.priority == VisitPriority.URGENT && it.status == VisitStatus.PENDING }

        val prioritised = visits
            .filter { it.status == VisitStatus.PENDING || it.status == VisitStatus.RESCHEDULED }
            .sortedWith(
                compareBy<VisitTask> {
                    when (it.priority) {
                        VisitPriority.URGENT -> 0
                        VisitPriority.SCHEDULED -> 1
                        VisitPriority.ROUTINE -> 2
                    }
                }.thenBy { it.dueOrder }
            )
            .take(4)

        val now = Date()
        val hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val period = when {
            hourOfDay < 12 -> TimePeriod.MORNING
            hourOfDay < 17 -> TimePeriod.AFTERNOON
            else -> TimePeriod.EVENING
        }
        val dateLabel = SimpleDateFormat("EEE, dd MMM yyyy", Locale.ENGLISH).format(now)

        HomeUiState(
            worker = inputs.worker,
            timePeriod = period,
            formattedDate = dateLabel,
            connectivityState = connectivity,
            completedCount = completed,
            totalTodayCount = total,
            remainingCount = remaining,
            urgentCount = urgentPending,
            completionFraction = if (total > 0) completed.toFloat() / total.toFloat() else 0f,
            urgentFraction = if (total > 0) urgentPending.toFloat() / total.toFloat() else 0f,
            prioritisedVisits = prioritised,
            upcomingAppointments = inputs.appointments.filter { !it.isCompleted }.take(5),
            recentActivity = inputs.activity.take(4),
            households = inputs.households,
            pendingSmsList = smsQueue,
            queuedSmsCount = smsQueue.count { it.status != SmsDispatchStatus.CONFIRMED_SENT },
            storageStatus = LocalStorageStatus(
                isOfflineMode = connectivity != ConnectivityState.ONLINE_LOCAL_FIRST,
                databaseReady = true,
                pendingLocalRecords = remaining,
                totalHouseholds = inputs.households.size,
                totalVisits = total
            ),
            isLoading = false
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    fun saveEmergencyReferral(
        householdId: String,
        patientName: String,
        reason: String,
        facility: String,
        transportType: String,
        recipientNumber: String
    ) {
        if (patientName.isBlank() || reason.isBlank()) return
        viewModelScope.launch {
            repository.logEmergencyReferral(
                householdId = householdId,
                patientName = patientName,
                reason = reason,
                destinationFacility = facility,
                transportType = transportType,
                notes = "Logged via HC-05 Emergency Shortcut",
                recipientNumber = recipientNumber.trim()
            )
        }
    }

    fun updateSmsStatus(smsId: String, status: SmsDispatchStatus) {
        viewModelScope.launch {
            repository.updateSmsStatus(smsId, status)
        }
    }

    fun deleteSms(smsId: String) {
        viewModelScope.launch {
            repository.deleteSms(smsId)
        }
    }

    fun toggleAppointmentCompleted(appointmentId: String) {
        viewModelScope.launch {
            repository.toggleAppointmentCompleted(appointmentId)
        }
    }

    fun recordVisitUpdate(
        visitId: String,
        status: VisitStatus,
        bp: String,
        tempC: String,
        notes: String
    ) {
        viewModelScope.launch {
            repository.completeOrUpdateVisit(visitId, status, bp, tempC, notes)
        }
    }

    fun restoreVisitSnapshot(snapshot: VisitTask) {
        viewModelScope.launch {
            repository.completeOrUpdateVisit(
                visitId = snapshot.id,
                status = snapshot.status,
                bp = snapshot.recordedBp,
                tempC = snapshot.recordedTempC,
                notes = snapshot.clinicalNotes
            )
        }
    }
}
