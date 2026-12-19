package com.hc05.companion.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hc05.companion.core.ai.runtime.voice.VaaniFilter
import com.hc05.companion.core.model.HouseholdMember
import com.hc05.companion.core.model.localEpochDay
import com.hc05.companion.ui.sakhi.dueDateLabel
import com.hc05.companion.core.data.HcRepository
import com.hc05.companion.core.model.AppointmentCategory
import com.hc05.companion.core.model.AppointmentItem
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.VisitTask
import com.hc05.companion.core.model.VisitType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class VisitFilter {
    ALL,
    PENDING,
    URGENT,
    COMPLETED
}

enum class VisitsSectionMode {
    DAILY_VISITS,
    CARE_TRACKING
}

@Immutable
data class VisitsUiState(
    val sectionMode: VisitsSectionMode = VisitsSectionMode.DAILY_VISITS,
    val selectedFilter: VisitFilter = VisitFilter.ALL,
    val searchQuery: String = "",
    val visits: List<VisitTask> = emptyList(),
    val appointments: List<AppointmentItem> = emptyList(),
    val selectedCareCategory: AppointmentCategory? = null,
    val households: List<Household> = emptyList(),
    val totalCount: Int = 0,
    val pendingCount: Int = 0,
    val urgentCount: Int = 0,
    val completedCount: Int = 0,
    val isLoading: Boolean = true
)

class VisitsViewModel(
    private val repository: HcRepository
) : ViewModel() {

    private val sectionMode = MutableStateFlow(VisitsSectionMode.DAILY_VISITS)
    private val selectedFilter = MutableStateFlow(VisitFilter.ALL)
    private val selectedCareCategory = MutableStateFlow<AppointmentCategory?>(null)
    private val searchQuery = MutableStateFlow("")

    private val _todayFilter = MutableStateFlow(VaaniFilter.ALL)

    /** The chip chosen on the Today screen, by touch or by voice. */
    val todayFilter: StateFlow<VaaniFilter> = _todayFilter.asStateFlow()

    val members: StateFlow<List<HouseholdMember>> = repository.observeMembers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setTodayFilter(filter: VaaniFilter) {
        _todayFilter.value = filter
    }

    private val filterControls = combine(
        sectionMode,
        selectedFilter,
        selectedCareCategory,
        searchQuery
    ) { mode, filter, careCat, query ->
        FilterControls(mode, filter, careCat, query)
    }

    private data class FilterControls(
        val mode: VisitsSectionMode,
        val filter: VisitFilter,
        val careCat: AppointmentCategory?,
        val query: String
    )

    val uiState: StateFlow<VisitsUiState> = combine(
        repository.observeVisits(),
        repository.observeAppointments(),
        repository.observeHouseholds(),
        filterControls
    ) { allVisits, allAppointments, households, controls ->
        val trimmed = controls.query.trim().lowercase()
        val filteredByTab = when (controls.filter) {
            VisitFilter.ALL -> allVisits
            VisitFilter.PENDING -> allVisits.filter {
                it.status == VisitStatus.PENDING || it.status == VisitStatus.RESCHEDULED
            }
            VisitFilter.URGENT -> allVisits.filter {
                it.priority == VisitPriority.URGENT && it.status == VisitStatus.PENDING
            }
            VisitFilter.COMPLETED -> allVisits.filter {
                it.status == VisitStatus.COMPLETED || it.status == VisitStatus.REFERRED
            }
        }
        val searchedVisits = if (trimmed.isEmpty()) {
            filteredByTab
        } else {
            filteredByTab.filter { v ->
                v.memberName.lowercase().contains(trimmed) ||
                    v.householdId.lowercase().contains(trimmed) ||
                    v.householdHeadName.lowercase().contains(trimmed) ||
                    v.reasonSummary.lowercase().contains(trimmed)
            }
        }

        val filteredCare = allAppointments.filter { apt ->
            val catMatch = controls.careCat == null || apt.category == controls.careCat
            val qMatch = trimmed.isEmpty() ||
                apt.beneficiaryName.lowercase().contains(trimmed) ||
                apt.title.lowercase().contains(trimmed) ||
                apt.householdId.lowercase().contains(trimmed)
            catMatch && qMatch
        }

        VisitsUiState(
            sectionMode = controls.mode,
            selectedFilter = controls.filter,
            searchQuery = controls.query,
            visits = searchedVisits,
            appointments = filteredCare,
            selectedCareCategory = controls.careCat,
            households = households,
            totalCount = allVisits.size,
            pendingCount = allVisits.count { it.status == VisitStatus.PENDING || it.status == VisitStatus.RESCHEDULED },
            urgentCount = allVisits.count { it.priority == VisitPriority.URGENT && it.status == VisitStatus.PENDING },
            completedCount = allVisits.count { it.status == VisitStatus.COMPLETED || it.status == VisitStatus.REFERRED },
            isLoading = false
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = VisitsUiState()
    )

    fun setSectionMode(mode: VisitsSectionMode) {
        sectionMode.value = mode
    }

    fun setFilter(filter: VisitFilter) {
        selectedFilter.value = filter
    }

    fun setCareCategory(category: AppointmentCategory?) {
        selectedCareCategory.value = category
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun recordVisitOutcome(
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

    fun rescheduleVisit(visitId: String, daysAhead: Int, reason: String) {
        viewModelScope.launch {
            val millis = System.currentTimeMillis() + daysAhead * 86_400_000L
            repository.rescheduleVisit(visitId, localEpochDay() + daysAhead, dueDateLabel(millis), reason)
        }
    }

    fun scheduleNewVisit(
        household: Household,
        memberName: String,
        visitType: VisitType,
        priority: VisitPriority,
        reasonSummary: String
    ) {
        viewModelScope.launch {
            repository.createVisit(
                householdId = household.id,
                householdHeadName = household.headName,
                memberName = memberName,
                visitType = visitType,
                priority = priority,
                reasonSummary = reasonSummary
            )
        }
    }

    fun toggleCareAppointment(appointmentId: String) {
        viewModelScope.launch {
            repository.toggleAppointmentCompleted(appointmentId)
        }
    }

    fun addCareAppointment(
        householdId: String,
        beneficiaryName: String,
        category: AppointmentCategory,
        title: String,
        dueDateLabel: String,
        dueTimeLabel: String,
        locationLabel: String,
        notes: String
    ) {
        viewModelScope.launch {
            repository.createCareAppointment(
                householdId = householdId,
                beneficiaryName = beneficiaryName,
                category = category,
                title = title,
                dueDateLabel = dueDateLabel,
                dueTimeLabel = dueTimeLabel,
                locationLabel = locationLabel,
                notes = notes
            )
        }
    }
}
