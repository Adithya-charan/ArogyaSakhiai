package com.hc05.companion.ui.navigation

import com.hc05.companion.ui.sakhi.SakhiButton
import com.hc05.companion.ui.sakhi.SakhiButtonStyle
import com.hc05.companion.ui.sakhi.SakhiEmergencyContactsScreen
import com.hc05.companion.ui.sakhi.SakhiPrivacyScreen
import com.hc05.companion.emergency.AttemptKind
import com.hc05.companion.emergency.AttemptOutcome
import com.hc05.companion.emergency.ContactRole
import com.hc05.companion.emergency.EmergencyMessage
import com.hc05.companion.emergency.EscGuide
import com.hc05.companion.emergency.readPhoneLink
import com.hc05.companion.network.NetworkController
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.hc05.companion.AppContainer
import com.hc05.companion.core.ai.AssistantResponse
import com.hc05.companion.core.ai.ModelAvailability
import com.hc05.companion.core.designsystem.HcBottomNavBar
import com.hc05.companion.core.designsystem.HcBottomNavItem
import com.hc05.companion.core.designsystem.HcColors
import com.hc05.companion.core.designsystem.HcIcons
import com.hc05.companion.core.designsystem.HcMotion
import com.hc05.companion.core.designsystem.LocalHcReducedMotion
import com.hc05.companion.core.designsystem.SakhiIcons
import com.hc05.companion.core.localization.R as LocR
import com.hc05.companion.core.localization.hcString
import com.hc05.companion.core.model.VisitPriority
import com.hc05.companion.core.model.VisitStatus
import com.hc05.companion.core.model.VisitType
import com.hc05.companion.ui.sakhi.HouseholdPickSheet
import com.hc05.companion.ui.sakhi.ReferInfo
import com.hc05.companion.ui.sakhi.ReferralMessageSheet
import com.hc05.companion.ui.sakhi.SakhiAskScreen
import com.hc05.companion.ui.sakhi.SakhiCalculatorsScreen
import com.hc05.companion.ui.sakhi.SakhiDeviceScreen
import com.hc05.companion.ui.sakhi.SakhiEmergencyScreen
import com.hc05.companion.ui.sakhi.SakhiHomeScreen
import com.hc05.companion.ui.sakhi.SakhiLearnScreen
import com.hc05.companion.ui.sakhi.SakhiOutboxScreen
import com.hc05.companion.ui.sakhi.SakhiReferScreen
import com.hc05.companion.ui.sakhi.SakhiResultScreen
import com.hc05.companion.ui.sakhi.SakhiTodayScreen
import com.hc05.companion.ui.sakhi.SakhiTopBar
import com.hc05.companion.ui.screens.AssistantScreen
import com.hc05.companion.ui.screens.EmergencyReferralSheet
import com.hc05.companion.ui.screens.HouseholdDetailScreen
import com.hc05.companion.ui.screens.HouseholdsScreen
import com.hc05.companion.ui.screens.LanguageSettingsScreen
import com.hc05.companion.ui.screens.ProfileScreen
import com.hc05.companion.ui.screens.ProtocolLibraryScreen
import com.hc05.companion.ui.screens.VisitsScreen
import com.hc05.companion.core.ai.runtime.voice.VaaniEngine
import com.hc05.companion.core.ai.runtime.voice.VaaniFilter
import com.hc05.companion.core.ai.runtime.voice.VaaniScreen
import com.hc05.companion.core.model.ConnectivityState
import com.hc05.companion.ui.vaani.AppVaaniHost
import com.hc05.companion.ui.vaani.VaaniButton
import com.hc05.companion.ui.vaani.VaaniController
import com.hc05.companion.ui.vaani.VaaniNavigator
import com.hc05.companion.ui.vaani.VaaniPanel
import com.hc05.companion.ui.voice.rememberWakeWord
import com.hc05.companion.ui.viewmodel.HouseholdFilter
import com.hc05.companion.ui.viewmodel.AssistantUiState
import com.hc05.companion.ui.viewmodel.AssistantViewModel
import com.hc05.companion.ui.viewmodel.HcViewModelFactory
import com.hc05.companion.ui.viewmodel.HomeViewModel
import com.hc05.companion.ui.viewmodel.HouseholdDetailViewModel
import com.hc05.companion.ui.viewmodel.HouseholdsViewModel
import com.hc05.companion.ui.viewmodel.ProfileViewModel
import com.hc05.companion.ui.viewmodel.ProtocolLibraryViewModel
import com.hc05.companion.ui.viewmodel.VisitFilter
import com.hc05.companion.ui.viewmodel.VisitsSectionMode
import com.hc05.companion.ui.viewmodel.VisitsViewModel

object HcRoutes {
    const val MAIN = "main"

    // Bottom-bar tabs, shown inside MAIN.
    const val HOME = "home"
    const val VISITS = "visits"
    const val ASK = "ask"
    const val LEARN = "learn"
    const val DEVICE = "device"

    // Full-screen destinations.
    const val EMERGENCY = "emergency"
    const val REFER = "refer"
    const val RESULT = "result"
    const val OUTBOX = "outbox"
    const val HOUSEHOLDS = "households"
    const val REGISTER_VISITS = "register_visits"
    const val OFFLINE_NETWORK = "offline_network"
    const val SHIFT_SYNC = "shift_sync"
    const val HUB_ASK = "hub_ask"
    const val OFFLINE_DIRECT = "offline_direct"
    const val DIRECT_LINK = "direct_link"
    const val PROFILE = "profile"
    const val CARE = "care"
    const val ASSISTANT_TOOLS = "assistant_tools"
    const val CALCULATORS = "calculators"
    const val EMERGENCY_CONTACTS = "emergency_contacts"
    const val PRIVACY = "privacy"

    const val PROTOCOLS = "protocols?expand={expand}"
    const val LANGUAGE = "language"
    const val HOUSEHOLD_DETAIL = "household/{householdId}"

    fun protocols(expandId: String? = null): String =
        if (expandId.isNullOrBlank()) "protocols" else "protocols?expand=$expandId"

    fun householdDetail(householdId: String): String = "household/$householdId"
}

/** The newest finished reply, ignoring one that is still being written. */
private fun AssistantUiState.lastReply() =
    messages.lastOrNull { !it.isFromUser && it.response != null && !it.isStreaming }

@Composable
fun Hc05Root(
    container: AppContainer,
    homeResetSignal: Int = 0,
    onReplayDemoOnboarding: () -> Unit = {}
) {
    val navController = rememberNavController()
    val factory = remember(container) { HcViewModelFactory(container) }

    val homeViewModel: HomeViewModel = viewModel(factory = factory)
    val visitsViewModel: VisitsViewModel = viewModel(factory = factory)
    val assistantViewModel: AssistantViewModel = viewModel(factory = factory)
    val householdsViewModel: HouseholdsViewModel = viewModel(factory = factory)
    val protocolLibraryViewModel: ProtocolLibraryViewModel = viewModel(factory = factory)
    val profileViewModel: ProfileViewModel = viewModel(factory = factory)

    var selectedTab by rememberSaveable { mutableStateOf(HcRoutes.HOME) }
    val tabState = rememberSaveableStateHolder()

    // The emergency the red screen is showing, when it was raised by a button, by voice or by a calculator.
    var referEventId by rememberSaveable { mutableStateOf("") }
    var referSource by rememberSaveable { mutableStateOf("") }
    var referSeen by rememberSaveable { mutableStateOf("") }
    var referSections by rememberSaveable { mutableStateOf(EscGuide.REFER_IMMEDIATELY) }
    var referBaby by rememberSaveable { mutableStateOf(false) }
    var referRule by rememberSaveable { mutableStateOf("") }

    // A question that has been asked and not yet shown on the result screen.
    var awaitingAnswer by rememberSaveable { mutableStateOf(false) }
    var replyIdAtSubmit by rememberSaveable { mutableStateOf("") }

    fun open(route: String) {
        navController.navigate(route) { launchSingleTop = true }
    }

    fun refer(source: String, seen: String, sections: List<String>, babyHint: Boolean, rule: String) {
        referEventId = container.emergencyEvents.newId()
        referSource = source
        referSeen = seen
        referSections = sections.joinToString(",")
        referBaby = babyHint
        referRule = rule
        open(HcRoutes.REFER)
    }

    fun selectTab(route: String) {
        selectedTab = route
        if (navController.currentDestination?.route != HcRoutes.MAIN) {
            navController.popBackStack(HcRoutes.MAIN, inclusive = false)
        }
    }

    fun ask(text: String) {
        replyIdAtSubmit = assistantViewModel.uiState.value.lastReply()?.id.orEmpty()
        awaitingAnswer = true
        assistantViewModel.submitQuery(text)
    }

    LaunchedEffect(homeResetSignal) {
        if (homeResetSignal > 0) {
            selectTab(HcRoutes.HOME)
        }
    }

    val vaaniNavigator = remember(navController) {
        object : VaaniNavigator {
            override val screen: VaaniScreen
                get() = when (navController.currentDestination?.route) {
                    HcRoutes.MAIN -> when (selectedTab) {
                        HcRoutes.VISITS -> VaaniScreen.TODAY
                        HcRoutes.ASK -> VaaniScreen.ASK
                        HcRoutes.LEARN -> VaaniScreen.LEARN
                        HcRoutes.DEVICE -> VaaniScreen.DEVICE
                        else -> VaaniScreen.HOME
                    }
                    HcRoutes.EMERGENCY, HcRoutes.REFER -> VaaniScreen.EMERGENCY
                    HcRoutes.RESULT -> VaaniScreen.ASK
                    HcRoutes.OUTBOX -> VaaniScreen.OUTBOX
                    HcRoutes.HOUSEHOLDS -> VaaniScreen.FAMILIES
                    HcRoutes.HOUSEHOLD_DETAIL -> VaaniScreen.FAMILY
                    HcRoutes.PROFILE -> VaaniScreen.PROFILE
                    HcRoutes.CARE -> VaaniScreen.CARE
                    HcRoutes.ASSISTANT_TOOLS -> VaaniScreen.AI_MODEL
                    HcRoutes.CALCULATORS -> VaaniScreen.CALCULATORS
                    HcRoutes.PROTOCOLS -> VaaniScreen.PROTOCOLS
                    HcRoutes.LANGUAGE -> VaaniScreen.LANGUAGE
                    else -> VaaniScreen.HOME
                }

            override val openFamilyId: String?
                get() = navController.currentBackStackEntry
                    ?.takeIf { it.destination.route == HcRoutes.HOUSEHOLD_DETAIL }
                    ?.arguments?.getString("householdId")

            override fun open(screen: VaaniScreen) {
                when (screen) {
                    VaaniScreen.HOME -> selectTab(HcRoutes.HOME)
                    VaaniScreen.TODAY -> selectTab(HcRoutes.VISITS)
                    VaaniScreen.ASK -> selectTab(HcRoutes.ASK)
                    VaaniScreen.LEARN -> selectTab(HcRoutes.LEARN)
                    VaaniScreen.DEVICE -> selectTab(HcRoutes.DEVICE)
                    VaaniScreen.EMERGENCY -> open(HcRoutes.EMERGENCY)
                    VaaniScreen.OUTBOX -> open(HcRoutes.OUTBOX)
                    VaaniScreen.FAMILIES -> open(HcRoutes.HOUSEHOLDS)
                    VaaniScreen.PROFILE -> open(HcRoutes.PROFILE)
                    VaaniScreen.PROTOCOLS -> open(HcRoutes.protocols())
                    VaaniScreen.LANGUAGE -> open(HcRoutes.LANGUAGE)
                    VaaniScreen.CALCULATORS -> open(HcRoutes.CALCULATORS)
                    VaaniScreen.CARE -> open(HcRoutes.CARE)
                    VaaniScreen.AI_MODEL -> open(HcRoutes.ASSISTANT_TOOLS)
                    // A household is opened by id, through openFamily.
                    VaaniScreen.FAMILY -> Unit
                }
            }

            override fun back(): Boolean {
                if (navController.currentDestination?.route != HcRoutes.MAIN) return navController.popBackStack()
                if (selectedTab == HcRoutes.HOME) return false
                selectTab(HcRoutes.HOME)
                return true
            }

            override fun openFamily(familyId: String) = open(HcRoutes.householdDetail(familyId))

            override fun showVisits(filter: VaaniFilter) {
                visitsViewModel.setTodayFilter(filter)
                selectTab(HcRoutes.VISITS)
            }

            override fun showFamilies(filter: VaaniFilter, query: String) {
                householdsViewModel.setFilter(
                    when (filter) {
                        VaaniFilter.PREGNANCY -> HouseholdFilter.ANC
                        VaaniFilter.NEWBORN, VaaniFilter.IMMUNISATION -> HouseholdFilter.INFANT
                        VaaniFilter.URGENT -> HouseholdFilter.HIGH_RISK
                        VaaniFilter.HYPERTENSION -> HouseholdFilter.HYPERTENSION
                        VaaniFilter.DIABETES -> HouseholdFilter.DIABETES
                        else -> HouseholdFilter.ALL
                    }
                )
                householdsViewModel.setSearchQuery(query)
                open(HcRoutes.HOUSEHOLDS)
            }

            override fun askBook(question: String) {
                selectTab(HcRoutes.ASK)
                ask(question)
            }

            override fun showDanger(heard: String, ruleId: String) = showDanger(heard, ruleId, emptyList())

            override fun showDanger(heard: String, ruleId: String, sections: List<String>) {
                refer("voice", heard, EscGuide.citations(sections, listOf(ruleId)), ruleId.startsWith("HBNC"), ruleId)
            }
        }
    }

    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val vaani = remember(vaaniNavigator) {
        VaaniController(
            context = appContext,
            engine = VaaniEngine(AppVaaniHost(container, vaaniNavigator), container.unifiedSafetyEngine),
            scope = scope,
            appLanguage = { container.languageManager.currentLanguage.value.code }
        )
    }
    DisposableEffect(vaani) { onDispose { vaani.release() } }
    LifecycleResumeEffect(vaani) { onPauseOrDispose { vaani.pause() } }
    val wakeEnabled by container.fieldPreferences.wakeWord.collectAsStateWithLifecycle()
    val waking = rememberWakeWord(wakeEnabled, vaani::wake)

    val reducedMotion = LocalHcReducedMotion.current

    Scaffold(
        containerColor = HcColors.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            val backStackEntry by navController.currentBackStackEntryAsState()
            if (backStackEntry?.destination?.route == HcRoutes.MAIN) {
                SakhiBottomBar(selectedTab = selectedTab, onSelect = ::selectTab)
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = HcRoutes.MAIN,
                enterTransition = {
                    slideInHorizontally(HcMotion.screenSpec(reducedMotion)) { it / 8 } +
                        fadeIn(HcMotion.selectionSpec(reducedMotion))
                },
                exitTransition = { fadeOut(HcMotion.tapSpec(reducedMotion)) },
                popEnterTransition = { fadeIn(HcMotion.selectionSpec(reducedMotion)) },
                popExitTransition = {
                    slideOutHorizontally(HcMotion.screenSpec(reducedMotion)) { it / 8 } +
                        fadeOut(HcMotion.selectionSpec(reducedMotion))
                }
            ) {
                composable(HcRoutes.MAIN) {
                    BackHandler(enabled = selectedTab != HcRoutes.HOME) {
                        selectTab(HcRoutes.HOME)
                    }
                    tabState.SaveableStateProvider(selectedTab) {
                        when (selectedTab) {
                            HcRoutes.VISITS -> {
                                val state by visitsViewModel.uiState.collectAsStateWithLifecycle()
                                // The care-tracking screen shares this view model and may filter it.
                                LaunchedEffect(Unit) {
                                    visitsViewModel.setFilter(VisitFilter.ALL)
                                    visitsViewModel.setSearchQuery("")
                                }
                                val members by visitsViewModel.members.collectAsStateWithLifecycle()
                                val todayFilter by visitsViewModel.todayFilter.collectAsStateWithLifecycle()
                                SakhiTodayScreen(
                                    state = state,
                                    members = members,
                                    filter = todayFilter,
                                    onFilter = visitsViewModel::setTodayFilter,
                                    onRecord = visitsViewModel::recordVisitOutcome,
                                    onReschedule = visitsViewModel::rescheduleVisit,
                                    onOpenCare = { open(HcRoutes.CARE) }
                                )
                            }
                            HcRoutes.ASK -> {
                                val state by assistantViewModel.uiState.collectAsStateWithLifecycle()
                                val reply = state.lastReply()
                                LaunchedEffect(reply?.id, awaitingAnswer) {
                                    if (awaitingAnswer && reply != null && reply.id != replyIdAtSubmit) {
                                        awaitingAnswer = false
                                        open(HcRoutes.RESULT)
                                    }
                                }
                                SakhiAskScreen(
                                    isProcessing = state.isProcessing,
                                    onSubmit = ::ask,
                                    onCancel = {
                                        awaitingAnswer = false
                                        assistantViewModel.cancelGeneration()
                                    }
                                )
                            }
                            HcRoutes.LEARN -> {
                                val streak by container.fieldPreferences.practiceStreak
                                    .collectAsStateWithLifecycle()
                                SakhiLearnScreen(
                                    safetyEngine = container.safetyEngine,
                                    streak = streak,
                                    onAnswered = container.fieldPreferences::recordPracticeAnswer,
                                    reviews = container.fieldPreferences.practiceReviews,
                                    onReviewsChange = { container.fieldPreferences.practiceReviews = it }
                                )
                            }
                            HcRoutes.DEVICE -> {
                                val state by assistantViewModel.uiState.collectAsStateWithLifecycle()
                                val batterySaver by container.fieldPreferences.batterySaver
                                    .collectAsStateWithLifecycle()
                                val bigText by container.fieldPreferences.bigText
                                    .collectAsStateWithLifecycle()
                                SakhiDeviceScreen(
                                    modelState = state.modelInstallState,
                                    lastAnswerMillis = state.lastAnswerMillis,
                                    usingDevComputer = state.isDebugProviderConfigurable &&
                                        state.debugConfig?.enabled == true &&
                                        !state.isStandaloneNativeReady,
                                    safetyEngine = container.safetyEngine,
                                    batterySaver = batterySaver,
                                    onBatterySaver = container.fieldPreferences::setBatterySaver,
                                    bigText = bigText,
                                    onBigText = container.fieldPreferences::setBigText,
                                    onHouseholds = { open(HcRoutes.HOUSEHOLDS) },
                                    onProtocols = { open(HcRoutes.protocols()) },
                                    onProfile = { open(HcRoutes.PROFILE) },
                                    onAiModel = { open(HcRoutes.ASSISTANT_TOOLS) },
                                    onCare = { open(HcRoutes.CARE) },
                                    onRegisterVisits = { open(HcRoutes.REGISTER_VISITS) },
                                    onOfflineNetwork = { open(HcRoutes.OFFLINE_NETWORK) },
                                    onShiftSync = { open(HcRoutes.SHIFT_SYNC) },
                                    onHubAsk = { open(HcRoutes.HUB_ASK) },
                                    onEmergencyContacts = { open(HcRoutes.EMERGENCY_CONTACTS) },
                                    onPrivacy = { open(HcRoutes.PRIVACY) }
                                )
                            }
                            else -> {
                                val state by homeViewModel.uiState.collectAsStateWithLifecycle()
                                SakhiHomeScreen(
                                    state = state,
                                    onAsk = { selectTab(HcRoutes.ASK) },
                                    onEmergency = { open(HcRoutes.EMERGENCY) },
                                    onVisits = { selectTab(HcRoutes.VISITS) },
                                    onLearn = { selectTab(HcRoutes.LEARN) },
                                    onOutbox = { open(HcRoutes.OUTBOX) },
                                    onProfile = { open(HcRoutes.PROFILE) },
                                    onCalculators = { open(HcRoutes.CALCULATORS) }
                                )
                            }
                        }
                    }
                }

                composable(HcRoutes.CALCULATORS) {
                    SakhiCalculatorsScreen(
                        safetyEngine = container.safetyEngine,
                        onBack = { navController.popBackStack() },
                        onDanger = { seen, sign ->
                            refer("calculator", seen, EscGuide.citations(listOf(sign.recommendedProtocolId), listOf(sign.ruleId)), sign.ruleId.startsWith("HBNC"), sign.ruleId)
                        }
                    )
                }

                composable(HcRoutes.EMERGENCY) {
                    SakhiEmergencyScreen(
                        onBack = { navController.popBackStack() },
                        onPick = { tile, label -> refer("button", label, tile.sections, babyHint = false, rule = "") },
                        onContacts = { open(HcRoutes.EMERGENCY_CONTACTS) }
                    )
                }

                composable(HcRoutes.REFER) {
                    ReferDestination(
                        info = ReferInfo(
                            eventId = referEventId,
                            source = referSource,
                            seen = referSeen,
                            sections = referSections.split(','),
                            babyHint = referBaby,
                            ruleText = referRule
                        ),
                        container = container,
                        homeViewModel = homeViewModel,
                        visitsViewModel = visitsViewModel,
                        onBack = { navController.popBackStack() },
                        onQueued = { open(HcRoutes.OUTBOX) },
                        onContacts = { open(HcRoutes.EMERGENCY_CONTACTS) }
                    )
                }

                composable(HcRoutes.EMERGENCY_CONTACTS) {
                    SakhiEmergencyContactsScreen(
                        contactsStore = container.emergencyContacts,
                        eventStore = container.emergencyEvents,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(HcRoutes.PRIVACY) {
                    SakhiPrivacyScreen(onBack = { navController.popBackStack() })
                }

                composable(HcRoutes.RESULT) {
                    val state by assistantViewModel.uiState.collectAsStateWithLifecycle()
                    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
                    val response = state.lastReply()?.response
                    val question = state.messages.lastOrNull { it.isFromUser }?.userText.orEmpty()
                    var pickingHousehold by remember { mutableStateOf(false) }
                    val context = LocalContext.current
                    val addedText = hcString(LocR.string.sk_added_visit)

                    if (response is AssistantResponse.EmergencyReferral) {
                        val replyId = state.lastReply()?.id.orEmpty()
                        val eventId = rememberSaveable(replyId) { container.emergencyEvents.newId() }
                        val ruleIds = response.dangerSigns.map { it.ruleId }
                        ReferDestination(
                            info = ReferInfo(
                                eventId = eventId,
                                source = "typed",
                                seen = question,
                                sections = EscGuide.citations(response.dangerSigns.map { it.recommendedProtocolId } + response.citations.map { it.sectionId }, ruleIds),
                                babyHint = ruleIds.any { it.startsWith("HBNC") },
                                ruleText = response.dangerSigns.firstOrNull()?.let { "${it.ruleId} · ${it.label}" } ?: response.headline
                            ),
                            container = container,
                            homeViewModel = homeViewModel,
                            visitsViewModel = visitsViewModel,
                            onBack = { navController.popBackStack() },
                            onQueued = { open(HcRoutes.OUTBOX) },
                            onContacts = { open(HcRoutes.EMERGENCY_CONTACTS) }
                        )
                    } else {
                        val contacts by container.emergencyContacts.contacts.collectAsStateWithLifecycle()
                        SakhiResultScreen(
                            question = question,
                            response = response,
                            onBack = { navController.popBackStack() },
                            onAskAgain = { navController.popBackStack() },
                            onAddToVisit = { pickingHousehold = true },
                            onCheckDanger = { open(HcRoutes.EMERGENCY) },
                            onOption = { option ->
                                ask(option)
                                selectTab(HcRoutes.ASK)
                            },
                            onOpenProtocol = { protocolId -> open(HcRoutes.protocols(protocolId)) },
                            onOpenPrivacy = { open(HcRoutes.PRIVACY) },
                            onOpenFamilies = {
                                householdsViewModel.setSearchQuery("")
                                open(HcRoutes.HOUSEHOLDS)
                            },
                            phcNumber = contacts.firstOrNull { it.role == ContactRole.PHC }?.number.orEmpty()
                        )
                    }

                    if (pickingHousehold) {
                        HouseholdPickSheet(
                            households = homeState.households,
                            onDismiss = { pickingHousehold = false },
                            onPick = { household ->
                                visitsViewModel.scheduleNewVisit(
                                    household,
                                    household.headName,
                                    VisitType.GENERAL_FOLLOWUP,
                                    VisitPriority.SCHEDULED,
                                    question
                                )
                                pickingHousehold = false
                                android.widget.Toast
                                    .makeText(context, addedText, android.widget.Toast.LENGTH_SHORT)
                                    .show()
                            }
                        )
                    }
                }

                composable(HcRoutes.OFFLINE_DIRECT) {
                    com.hc05.companion.ui.sakhi.OfflineNetworkScreen(onBack = { navController.popBackStack() })
                }
                composable(HcRoutes.HUB_ASK) {
                    DetailShell(onBack = { navController.popBackStack() }) { com.hc05.companion.shift.HubAskScreen() }
                }
                composable(HcRoutes.SHIFT_SYNC) {
                    DetailShell(onBack = { navController.popBackStack() }) { com.hc05.companion.shift.ShiftScreen(isAnm = false) }
                }
                composable(HcRoutes.DIRECT_LINK) {
                    com.hc05.companion.anm.DirectLinkScreen(isAnm = false)
                }
                composable(HcRoutes.OFFLINE_NETWORK) {
                    com.hc05.companion.ui.sakhi.LocalWifiScreen(onBack = { navController.popBackStack() }, onAdvancedDirect = { navController.navigate(HcRoutes.DIRECT_LINK) })
                }

                composable(HcRoutes.REGISTER_VISITS) {
                    com.hc05.companion.ui.sakhi.RegisterVisitsScreen(onBack = { navController.popBackStack() })
                }

                composable(HcRoutes.OUTBOX) {
                    val state by homeViewModel.uiState.collectAsStateWithLifecycle()
                    SakhiOutboxScreen(
                        messages = state.pendingSmsList,
                        onBack = { navController.popBackStack() },
                        onStatus = homeViewModel::updateSmsStatus,
                        onDelete = homeViewModel::deleteSms
                    )
                }

                composable(HcRoutes.CARE) {
                    val state by visitsViewModel.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) {
                        visitsViewModel.setSectionMode(VisitsSectionMode.CARE_TRACKING)
                    }
                    DetailShell(onBack = { navController.popBackStack() }) {
                        VisitsScreen(
                            uiState = state,
                            onSectionModeChange = visitsViewModel::setSectionMode,
                            onFilterChange = visitsViewModel::setFilter,
                            onCareCategoryChange = visitsViewModel::setCareCategory,
                            onSearchChange = visitsViewModel::setSearchQuery,
                            onRecordVisit = visitsViewModel::recordVisitOutcome,
                            onUndoVisit = visitsViewModel::restoreVisitSnapshot,
                            onScheduleVisit = visitsViewModel::scheduleNewVisit,
                            onToggleCareCompleted = visitsViewModel::toggleCareAppointment,
                            onAddCareMilestone = visitsViewModel::addCareAppointment,
                            onOpenHouseholdDetail = { householdId ->
                                open(HcRoutes.householdDetail(householdId))
                            }
                        )
                    }
                }

                composable(HcRoutes.HOUSEHOLDS) {
                    val state by householdsViewModel.uiState.collectAsStateWithLifecycle()
                    DetailShell(onBack = { navController.popBackStack() }) {
                        HouseholdsScreen(
                            uiState = state,
                            onFilterChange = householdsViewModel::setFilter,
                            onSearchChange = householdsViewModel::setSearchQuery,
                            onOpenHouseholdDetail = { householdId ->
                                open(HcRoutes.householdDetail(householdId))
                            },
                            onAddHousehold = householdsViewModel::addSyntheticHousehold
                        )
                    }
                }

                composable(HcRoutes.PROFILE) {
                    val state by profileViewModel.uiState.collectAsStateWithLifecycle()
                    DetailShell(onBack = { navController.popBackStack() }) {
                        ProfileScreen(
                            uiState = state,
                            onOpenProtocolLibrary = { open(HcRoutes.protocols()) },
                            onOpenLanguageSettings = { open(HcRoutes.LANGUAGE) },
                            onSelectTheme = profileViewModel::selectTheme,
                            onUpdateWorkerProfile = profileViewModel::updateWorkerProfile,
                            onUpdateSmsStatus = profileViewModel::updateSmsStatus,
                            onDeleteSms = profileViewModel::deleteSms,
                            onResetDemoData = profileViewModel::resetDemoData,
                            onReplayDemoOnboarding = onReplayDemoOnboarding
                        )
                    }
                }

                composable(HcRoutes.ASSISTANT_TOOLS) {
                    val state by assistantViewModel.uiState.collectAsStateWithLifecycle()
                    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
                    var showReferralSheet by remember { mutableStateOf(false) }
                    LaunchedEffect(state.engineStatus.modelAvailability) {
                        if (state.isDebugProviderConfigurable &&
                            state.engineStatus.modelAvailability == ModelAvailability.ERROR
                        ) {
                            assistantViewModel.retryConnection()
                        }
                    }
                    DetailShell(onBack = { navController.popBackStack() }) {
                        AssistantScreen(
                            uiState = state,
                            onDraftChange = assistantViewModel::updateDraft,
                            onSubmitQuery = assistantViewModel::submitQuery,
                            onCancelGeneration = assistantViewModel::cancelGeneration,
                            onRetryConnection = assistantViewModel::retryConnection,
                            onUpdateDebugConfig = assistantViewModel::updateDebugOllamaConfig,
                            onImportModelUri = assistantViewModel::installModelFromUri,
                            onRemoveInstalledModel = assistantViewModel::removeInstalledModel,
                            onClearMessages = assistantViewModel::clearConversation,
                            onOpenProtocolLibrary = { protocolId -> open(HcRoutes.protocols(protocolId)) },
                            onOpenEmergencyReferralWorkflow = { showReferralSheet = true }
                        )
                    }
                    if (showReferralSheet) {
                        EmergencyReferralSheet(
                            pendingSmsList = homeState.pendingSmsList,
                            onDismiss = { showReferralSheet = false },
                            onSaveReferral = { patientName, reason, facility, transport, recipient ->
                                homeViewModel.saveEmergencyReferral(
                                    householdId = "",
                                    patientName = patientName,
                                    reason = reason,
                                    facility = facility,
                                    transportType = transport,
                                    recipientNumber = recipient
                                )
                            },
                            onUpdateSmsStatus = homeViewModel::updateSmsStatus,
                            onDeleteSms = homeViewModel::deleteSms
                        )
                    }
                }

                composable(
                    route = HcRoutes.PROTOCOLS,
                    arguments = listOf(
                        navArgument("expand") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    val protoState by protocolLibraryViewModel.uiState.collectAsStateWithLifecycle()
                    ProtocolLibraryScreen(
                        uiState = protoState,
                        initialExpandedProtocolId = entry.arguments?.getString("expand"),
                        onImportProtocol = protocolLibraryViewModel::importProtocol,
                        onDeleteImportedProtocol = protocolLibraryViewModel::deleteImportedProtocol,
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(HcRoutes.LANGUAGE) {
                    val state by profileViewModel.uiState.collectAsStateWithLifecycle()
                    LanguageSettingsScreen(
                        selectedLanguage = state.currentLanguage,
                        onSelectLanguage = profileViewModel::selectLanguage,
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(
                    route = HcRoutes.HOUSEHOLD_DETAIL,
                    arguments = listOf(
                        navArgument("householdId") { type = NavType.StringType }
                    )
                ) { entry ->
                    val householdId = entry.arguments?.getString("householdId") ?: return@composable
                    val detailVm: HouseholdDetailViewModel = viewModel(
                        key = "hh_$householdId",
                        factory = HcViewModelFactory(container, householdId = householdId)
                    )
                    val detailState by detailVm.uiState.collectAsStateWithLifecycle()
                    HouseholdDetailScreen(
                        uiState = detailState,
                        onBackClick = { navController.popBackStack() },
                        onUpdateHousehold = detailVm::updateHousehold,
                        onUpsertMember = detailVm::upsertMember,
                        onDeleteMember = detailVm::deleteMember,
                        onRecordVisit = visitsViewModel::recordVisitOutcome
                    )
                }
            }

            val route = navController.currentBackStackEntryAsState().value?.destination?.route
            val showFace by container.fieldPreferences.showSakhiFace.collectAsStateWithLifecycle()
            if (vaani.isOpen) {
                val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
                VaaniPanel(
                    controller = vaani,
                    online = homeState.connectivityState != ConnectivityState.OFFLINE,
                    showFace = showFace,
                    onShowFace = container.fieldPreferences::setShowSakhiFace,
                    wakeEnabled = wakeEnabled,
                    onWakeEnabled = container.fieldPreferences::setWakeWord,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            } else {
                // Bottom corner on the tabs; top corner where full-width buttons sit at the bottom.
                val atBottom = route == HcRoutes.MAIN && selectedTab != HcRoutes.ASK
                VaaniButton(
                    showFace = showFace,
                    urgent = route == HcRoutes.REFER || route == HcRoutes.EMERGENCY,
                    waking = waking,
                    onClick = vaani::open,
                    modifier = if (atBottom) {
                        Modifier.align(Alignment.BottomEnd).padding(14.dp)
                    } else {
                        Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 6.dp, end = 12.dp)
                    }
                )
            }
        }
    }
}

/** The red screen, with its saved record, the sheet that queues a referral SMS and the choice of a paired phone. */
@Composable
private fun ReferDestination(
    info: ReferInfo,
    container: AppContainer,
    homeViewModel: HomeViewModel,
    visitsViewModel: VisitsViewModel,
    onBack: () -> Unit,
    onQueued: () -> Unit,
    onContacts: () -> Unit
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val visitsState by visitsViewModel.uiState.collectAsStateWithLifecycle()
    val defaultFacility = hcString(LocR.string.referral_facility_default)
    val followUp = hcString(LocR.string.sk_followup)
    val context = LocalContext.current
    val store = container.emergencyEvents
    val events by store.events.collectAsStateWithLifecycle()
    val contacts by container.emergencyContacts.contacts.collectAsStateWithLifecycle()

    // Saved before anything else can happen: the next tap may leave the app for the dialler.
    remember(info.eventId) { store.begin(info.eventId, info.source, info.sections, context.readPhoneLink()) }

    var link by remember { mutableStateOf(context.readPhoneLink()) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        val watching = scope.launch {
            while (true) {
                link = context.readPhoneLink()
                delay(4_000)
            }
        }
        onPauseOrDispose { watching.cancel() }
    }

    var network by remember { mutableStateOf<NetworkController?>(null) }
    var pairedPhones by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var syncFailed by remember { mutableStateOf(false) }
    val syncFailedText = hcString(LocR.string.sk_em_sync_failed)
    LaunchedEffect(syncFailed) {
        if (syncFailed) {
            android.widget.Toast.makeText(context, syncFailedText, android.widget.Toast.LENGTH_LONG).show()
            syncFailed = false
        }
    }

    SakhiReferScreen(
        info = info,
        link = link,
        contacts = contacts,
        event = events.firstOrNull { it.id == info.eventId },
        workerCode = homeState.worker?.workerCode.orEmpty(),
        sectionText = { id -> runCatching { container.h5Engine.section(id)?.let { it.title to it.clean } }.getOrNull() },
        onAttempt = { kind, target, outcome -> store.record(info.eventId, kind, target, outcome) },
        onBack = onBack,
        onSendSms = {
            visitsViewModel.setFilter(VisitFilter.ALL)
            visitsViewModel.setSearchQuery("")
            choosing = true
        },
        onContacts = onContacts,
        onSaveForPairedPhone = {
            val controller = network ?: NetworkController(context.applicationContext).also { network = it }
            controller.pairedPhones { pairedPhones = it }
        }
    )

    pairedPhones?.let { phones ->
        AlertDialog(
            onDismissRequest = { pairedPhones = null },
            title = { Text(hcString(LocR.string.sk_em_sync_btn)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (phones.isEmpty()) {
                        Text(hcString(LocR.string.sk_em_sync_none))
                    } else {
                        Text(hcString(LocR.string.sk_em_sync_pick))
                        Text(hcString(LocR.string.sk_em_sync_what, info.eventId), style = MaterialTheme.typography.bodySmall)
                        phones.forEach { (deviceId, name) ->
                            SakhiButton(
                                text = name,
                                onClick = {
                                    pairedPhones = null
                                    network?.queueEmergencyReferral(deviceId, info.eventId, EmergencyMessage.reason(info.sections), info.sections.first()) { referralId ->
                                        if (referralId == null) syncFailed = true
                                        else store.record(info.eventId, AttemptKind.PAIRED_PHONE, "PAIRED", AttemptOutcome.QUEUED_FOR_SYNC, referralId)
                                    }
                                },
                                style = SakhiButtonStyle.Secondary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pairedPhones = null }) { Text(hcString(LocR.string.action_cancel)) }
            }
        )
    }

    if (choosing) {
        ReferralMessageSheet(
            visits = visitsState.visits.filter {
                it.status == VisitStatus.PENDING || it.status == VisitStatus.RESCHEDULED
            },
            initialNumber = contacts.firstOrNull { it.role == ContactRole.ANM }?.number.orEmpty(),
            onDismiss = { choosing = false },
            onQueue = { householdId, patientName, number ->
                homeViewModel.saveEmergencyReferral(
                    householdId = householdId,
                    patientName = patientName,
                    reason = "${EmergencyMessage.reason(info.sections)}. Ref ${info.eventId}",
                    // Only a facility entered under Emergency contacts. The profile's PHC name starts out as demo data.
                    facility = contacts.firstOrNull { it.role == ContactRole.PHC }?.name?.takeIf { it.isNotBlank() } ?: defaultFacility,
                    transportType = "108 Ambulance",
                    recipientNumber = number
                )
                // Put the family back on the list so someone checks that they arrived.
                homeState.households.firstOrNull { it.id == householdId }?.let { household ->
                    visitsViewModel.scheduleNewVisit(
                        household,
                        patientName,
                        VisitType.GENERAL_FOLLOWUP,
                        VisitPriority.URGENT,
                        followUp
                    )
                }
                choosing = false
                onQueued()
            }
        )
    }
}

/** Gives an older screen a visible back button. */
@Composable
private fun DetailShell(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(HcColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        SakhiTopBar(onBack = onBack)
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun SakhiBottomBar(selectedTab: String, onSelect: (String) -> Unit) {
    val home = hcString(LocR.string.sk_nav_home)
    val visits = hcString(LocR.string.sk_nav_visits)
    val ask = hcString(LocR.string.sk_nav_ask)
    val learn = hcString(LocR.string.sk_nav_learn)
    val device = hcString(LocR.string.sk_nav_device)

    val items = remember(home, visits, ask, learn, device) {
        listOf(
            HcBottomNavItem(HcRoutes.HOME, home, HcIcons.HomeWorkspace, HcIcons.HomeWorkspace),
            HcBottomNavItem(HcRoutes.VISITS, visits, HcIcons.VisitsClipboard, HcIcons.VisitsClipboard),
            HcBottomNavItem(HcRoutes.ASK, ask, SakhiIcons.Mic, SakhiIcons.Mic),
            HcBottomNavItem(HcRoutes.LEARN, learn, SakhiIcons.Cap, SakhiIcons.Cap),
            HcBottomNavItem(HcRoutes.DEVICE, device, SakhiIcons.Gauge, SakhiIcons.Gauge)
        )
    }
    HcBottomNavBar(items = items, selectedRoute = selectedTab, onItemSelected = onSelect)
}
