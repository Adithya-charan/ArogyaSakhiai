package com.hc05.companion.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hc05.companion.core.data.HcRepository
import com.hc05.companion.core.model.Household
import com.hc05.companion.core.model.HouseholdMember
import com.hc05.companion.core.model.HouseholdWithMembers
import com.hc05.companion.core.model.RiskLevel
import com.hc05.companion.core.model.VisitTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class HouseholdFilter {
    ALL,
    HIGH_RISK,
    ANC,
    INFANT,
    HYPERTENSION,
    DIABETES
}

@Immutable
data class HouseholdsUiState(
    val selectedFilter: HouseholdFilter = HouseholdFilter.ALL,
    val searchQuery: String = "",
    val households: List<Household> = emptyList(),
    val totalCount: Int = 0,
    val isLoading: Boolean = true
)

class HouseholdsViewModel(
    private val repository: HcRepository
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(HouseholdFilter.ALL)
    private val searchQuery = MutableStateFlow("")

    val uiState: StateFlow<HouseholdsUiState> = combine(
        repository.observeHouseholds(),
        selectedFilter,
        searchQuery,
        repository.observeMembers()
    ) { all, filter, query, members ->
        fun familiesWith(condition: String) = members
            .filter { it.chronicConditions.contains(condition, ignoreCase = true) }
            .mapTo(HashSet()) { it.householdId }
        val trimmed = query.trim().lowercase()
        val byFilter = when (filter) {
            HouseholdFilter.ALL -> all
            HouseholdFilter.HIGH_RISK -> all.filter { it.riskLevel == RiskLevel.HIGH }
            HouseholdFilter.ANC -> all.filter { it.hasPregnantMember }
            HouseholdFilter.INFANT -> all.filter { it.hasInfantMember }
            HouseholdFilter.HYPERTENSION -> familiesWith("hypertension").let { ids -> all.filter { it.id in ids } }
            HouseholdFilter.DIABETES -> familiesWith("diabetes").let { ids -> all.filter { it.id in ids } }
        }
        val searched = if (trimmed.isEmpty()) {
            byFilter
        } else {
            byFilter.filter { hh ->
                hh.headName.lowercase().contains(trimmed) ||
                    hh.id.lowercase().contains(trimmed) ||
                    hh.hamletOrWard.lowercase().contains(trimmed) ||
                    hh.landmark.lowercase().contains(trimmed)
            }
        }
        HouseholdsUiState(
            selectedFilter = filter,
            searchQuery = query,
            households = searched,
            totalCount = all.size,
            isLoading = false
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HouseholdsUiState()
    )

    fun setFilter(filter: HouseholdFilter) {
        selectedFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun addSyntheticHousehold(
        headName: String,
        hamletOrWard: String,
        landmark: String,
        riskLevel: RiskLevel,
        hasPregnantMember: Boolean,
        hasInfantMember: Boolean,
        notes: String
    ) {
        if (headName.isBlank()) return
        viewModelScope.launch {
            repository.addSyntheticHousehold(
                headName = headName,
                hamletOrWard = hamletOrWard,
                landmark = landmark,
                riskLevel = riskLevel,
                hasPregnantMember = hasPregnantMember,
                hasInfantMember = hasInfantMember,
                notes = notes
            )
        }
    }
}

@Immutable
data class HouseholdDetailUiState(
    val detail: HouseholdWithMembers? = null,
    val visits: List<VisitTask> = emptyList(),
    val isLoading: Boolean = true
)

class HouseholdDetailViewModel(
    householdId: String,
    private val repository: HcRepository
) : ViewModel() {

    val uiState: StateFlow<HouseholdDetailUiState> = combine(
        repository.observeHouseholdWithMembers(householdId),
        repository.observeVisitsForHousehold(householdId)
    ) { detail, visits ->
        HouseholdDetailUiState(
            detail = detail,
            visits = visits,
            isLoading = false
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HouseholdDetailUiState()
    )

    fun updateHousehold(
        householdId: String,
        headName: String,
        hamletOrWard: String,
        landmark: String,
        riskLevel: RiskLevel,
        hasPregnantMember: Boolean,
        hasInfantMember: Boolean,
        notes: String
    ) {
        if (headName.isBlank()) return
        viewModelScope.launch {
            repository.updateHousehold(
                householdId = householdId,
                headName = headName,
                hamletOrWard = hamletOrWard,
                landmark = landmark,
                riskLevel = riskLevel,
                hasPregnantMember = hasPregnantMember,
                hasInfantMember = hasInfantMember,
                notes = notes
            )
        }
    }

    fun upsertMember(member: HouseholdMember) {
        if (member.fullName.isBlank()) return
        viewModelScope.launch {
            repository.upsertMember(member)
        }
    }

    fun deleteMember(memberId: String, householdId: String) {
        viewModelScope.launch {
            repository.deleteMember(memberId, householdId)
        }
    }
}
