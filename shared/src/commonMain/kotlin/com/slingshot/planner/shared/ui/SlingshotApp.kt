/*
 * Slingshot Organizer
 * Copyright (C) 2021-2026 Slingshot Collective
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.slingshot.planner.shared.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.slingshot.planner.shared.data.ArtworkCatalog
import com.slingshot.planner.shared.generated.resources.Res
import com.slingshot.planner.shared.generated.resources.app_name
import com.slingshot.planner.shared.generated.resources.dialog_add_no_accounts_toast
import com.slingshot.planner.shared.generated.resources.drawer_close
import com.slingshot.planner.shared.generated.resources.drawer_open
import com.slingshot.planner.shared.generated.resources.tooltip_add_event
import com.slingshot.planner.shared.generated.resources.tooltip_day_view
import com.slingshot.planner.shared.generated.resources.tooltip_month_view
import com.slingshot.planner.shared.generated.resources.tooltip_next_day
import com.slingshot.planner.shared.generated.resources.tooltip_next_month
import com.slingshot.planner.shared.generated.resources.tooltip_next_week
import com.slingshot.planner.shared.generated.resources.tooltip_prev_day
import com.slingshot.planner.shared.generated.resources.tooltip_prev_month
import com.slingshot.planner.shared.generated.resources.tooltip_prev_week
import com.slingshot.planner.shared.generated.resources.tooltip_sync
import com.slingshot.planner.shared.generated.resources.tooltip_today
import com.slingshot.planner.shared.generated.resources.tooltip_week_view
import com.slingshot.planner.shared.model.CalendarEvent
import com.slingshot.planner.shared.model.CalendarTab
import com.slingshot.planner.shared.model.LunarEvent
import com.slingshot.planner.shared.model.SimpleDate
import com.slingshot.planner.shared.model.TopBarHeight
import com.slingshot.planner.shared.platform.PlatformEnvironment
import com.slingshot.planner.shared.ui.components.HistoricalEventsDialog
import com.slingshot.planner.shared.ui.components.LunarEventDialog
import com.slingshot.planner.shared.ui.components.MenstrualCalendarDialog
import com.slingshot.planner.shared.ui.components.RepeatingHorizontalVectorDivider
import com.slingshot.planner.shared.ui.components.SlingshotTooltipBox
import com.slingshot.planner.shared.ui.components.TintedVectorImage
import com.slingshot.planner.shared.ui.components.handCursor
import com.slingshot.planner.shared.ui.components.onShiftOrHorizontalWheelStep
import com.slingshot.planner.shared.ui.navigation.AddEventKey
import com.slingshot.planner.shared.ui.navigation.CalendarKeyboardNavigator
import com.slingshot.planner.shared.ui.navigation.DayCalendarKey
import com.slingshot.planner.shared.ui.navigation.DayFocusableItem
import com.slingshot.planner.shared.ui.navigation.EditEventKey
import com.slingshot.planner.shared.ui.navigation.EventViewerKey
import com.slingshot.planner.shared.ui.navigation.MonthCalendarKey
import com.slingshot.planner.shared.ui.navigation.SlingshotNavSavedStateConfig
import com.slingshot.planner.shared.ui.navigation.WeekCalendarKey
import com.slingshot.planner.shared.ui.navigation.isDetailPaneKey
import com.slingshot.planner.shared.ui.navigation.toCalendarTabOrNull
import com.slingshot.planner.shared.ui.navigation.toNavKey
import com.slingshot.planner.shared.ui.screens.AddEditEventPane
import com.slingshot.planner.shared.ui.screens.DailyCalendarScreen
import com.slingshot.planner.shared.ui.screens.EventViewerPane
import com.slingshot.planner.shared.ui.screens.MonthlyCalendarScreen
import com.slingshot.planner.shared.ui.screens.SettingsDrawerContent
import com.slingshot.planner.shared.ui.screens.SettingsSubScreen
import com.slingshot.planner.shared.ui.screens.WeeklyCalendarScreen
import com.slingshot.planner.shared.ui.theme.LocalSlingshotColors
import com.slingshot.planner.shared.ui.theme.SlingshotTheme
import com.slingshot.planner.shared.viewmodel.SlingshotViewModel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource

/**
 * Root multiplatform Composable for Slingshot Organizer.
 *
 * Combines:
 * - Slingshot's classic top switcher bar + hand-drawn month header + stars divider + left Settings drawer
 * - Jetpack Navigation 3 (`NavDisplay`, user-owned `rememberNavBackStack`, type-safe `@Serializable` keys)
 * - Material 3 Adaptive `ListDetailSceneStrategy` multi-pane scenes for Event Details / Add / Edit
 *   across tablets, unfolded foldables, and Android/JVM Desktop
 * - Desktop & large-screen keyboard shortcuts, tooltips, and pointer hover cursors
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun SlingshotApp(
    environment: PlatformEnvironment,
    onConnectAccountClick: (() -> Unit)? = null
) {
    val vm: SlingshotViewModel = viewModel { SlingshotViewModel(environment) }

    val settings by vm.settings.collectAsState()
    val currentDate by vm.currentDate.collectAsState()
    val today by vm.today.collectAsState()
    val eventsByDate by vm.eventsByDate.collectAsState()
    val menstrualRecords by vm.menstrualRecords.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val calendarsByAccount by vm.calendarsByAccount.collectAsState()
    val isSyncing by vm.isSyncing.collectAsState()
    val assetsReady by vm.assetsReady.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(vm) {
        vm.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Navigation 3 persistent back stack starting on user's configured default tab
    val initialNavKey = remember { settings.defaultTab.toNavKey() }
    val backStack = rememberNavBackStack(SlingshotNavSavedStateConfig, initialNavKey)

    // Adaptive multi-pane scene strategy (Navigation 3 Scenes)
    val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
    val directive = remember(windowAdaptiveInfo) {
        calculatePaneScaffoldDirective(windowAdaptiveInfo)
            .copy(horizontalPartitionSpacerSize = 0.dp)
    }
    val canShowTwoPanes = directive.maxHorizontalPartitions > 1
    val hasOpenDetailPane = backStack.any { it.isDetailPaneKey() }
    val isMultiPane = canShowTwoPanes && hasOpenDetailPane
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(directive = directive)
    // Only engage two-pane ListDetailSceneStrategy while an Event Viewer / Add / Edit pane is actually open;
    // otherwise let the calendar stretch across 100% of the horizontal space in landscape/tablet/desktop!
    val activeSceneStrategies = remember(listDetailStrategy, hasOpenDetailPane) {
        if (hasOpenDetailPane) listOf(listDetailStrategy) else emptyList()
    }

    // Determine active calendar tab and whether a full-screen detail pane is covering mobile
    val backStackSnapshot = backStack.toList()
    val activeCalendarTab = remember(backStackSnapshot) {
        backStackSnapshot.lastOrNull { it.toCalendarTabOrNull() != null }?.toCalendarTabOrNull()
            ?: settings.defaultTab
    }
    val topNavKey = backStackSnapshot.lastOrNull()
    val topIsDetailPane = topNavKey?.isDetailPaneKey() == true
    val isAddOrEditOpen = topNavKey is AddEventKey || topNavKey is EditEventKey
    // Per Adaptive Skill Step 4.1: deactivate full-screen detail mode on larger multi-pane screens
    val isFullScreenMobileDetail = topIsDetailPane && !canShowTwoPanes

    // Drawer state + sub-screen reset on close (matching Slingshot.java lines 277-283)
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var settingsSubScreen by rememberSaveable { mutableStateOf(SettingsSubScreen.ROOT) }
    LaunchedEffect(drawerState.isClosed) {
        if (drawerState.isClosed) {
            settingsSubScreen = SettingsSubScreen.ROOT
        }
    }

    // Modal overlay states (preserved across config changes via rememberSaveable)
    var historicalDialogEpochDays by rememberSaveable { mutableLongStateOf(Long.MIN_VALUE) }
    var menstrualDialogEpochDays by rememberSaveable { mutableLongStateOf(Long.MIN_VALUE) }
    var activeLunarDialogEvent by remember { mutableStateOf<LunarEvent?>(null) }

    val hasModalOverlay = activeLunarDialogEvent != null ||
        historicalDialogEpochDays != Long.MIN_VALUE ||
        menstrualDialogEpochDays != Long.MIN_VALUE

    // Keyboard focus item state for Week & Day views
    var focusedItem by remember { mutableStateOf<DayFocusableItem?>(null) }
    var isViewerPaneFocused by remember { mutableStateOf(false) }

    val activeFocusableItems = remember(
        activeCalendarTab,
        currentDate,
        eventsByDate,
        assetsReady,
        settings.numHistoricalEvents
    ) {
        val visibleDates = when (activeCalendarTab) {
            CalendarTab.MONTH -> emptyList()
            CalendarTab.WEEK -> {
                val weekStart = currentDate.startOfWeekMonday()
                (0 until 7).map { weekStart.plusDays(it) }
            }
            CalendarTab.DAY -> listOf(currentDate)
        }
        if (visibleDates.isEmpty()) {
            emptyList()
        } else {
            CalendarKeyboardNavigator.buildFocusableItemsForDates(
                dates = visibleDates,
                eventsByDate = eventsByDate,
                getLunarEvent = { d -> if (assetsReady) vm.getLunarEventForDate(d) else null },
                hasHistoricalEvents = { d ->
                    assetsReady && vm.getHistoricalEventsForDate(d, all = false).isNotEmpty()
                }
            )
        }
    }

    // Clear stale item highlight if user swiped to another week/day where that item isn't present
    LaunchedEffect(activeCalendarTab, currentDate, activeFocusableItems) {
        val cur = focusedItem
        if (cur != null && activeFocusableItems.none { it.sameTarget(cur) }) {
            focusedItem = null
        }
    }

    var reselectScrollTrigger by rememberSaveable { mutableIntStateOf(0) }

    // FAB hide-on-scroll-down / show-on-scroll-up (matching legacy ScrollListener.java)
    var isFabVisible by rememberSaveable { mutableStateOf(true) }
    val fabScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -12f) {
                    isFabVisible = false
                } else if (available.y > 12f) {
                    isFabVisible = true
                }
                return Offset.Zero
            }
        }
    }

    val noAccountsMsg = stringResource(Res.string.dialog_add_no_accounts_toast)
    val rootFocusRequester = remember { FocusRequester() }

    fun restoreCalendarFocus() {
        isViewerPaneFocused = false
        runCatching { rootFocusRequester.requestFocus() }
    }

    // Ensure root calendar regains keyboard focus whenever overlays, drawer, or detail forms close
    LaunchedEffect(hasModalOverlay, drawerState.isClosed, isAddOrEditOpen, isFullScreenMobileDetail, hasOpenDetailPane) {
        if (!hasModalOverlay && drawerState.isClosed && !isAddOrEditOpen && !isFullScreenMobileDetail) {
            if (!hasOpenDetailPane) {
                isViewerPaneFocused = false
            }
            if (!isViewerPaneFocused) {
                runCatching { rootFocusRequester.requestFocus() }
            }
        }
    }

    fun switchCalendarTab(tab: CalendarTab) {
        val targetKey = tab.toNavKey()
        // Keep any open detail pane on multi-pane layouts, or switch cleanly to the calendar tab
        val existingDetail = if (isMultiPane) backStack.lastOrNull { it.isDetailPaneKey() } else null
        backStack.clear()
        backStack.add(targetKey)
        if (existingDetail != null) {
            backStack.add(existingDetail)
        }
        focusedItem = null
        isFabVisible = true
        restoreCalendarFocus()
    }

    fun openDetailRoute(detailKey: NavKey) {
        // Replace any currently open detail route so detail panes don't stack infinitely on desktop/tablet
        while (backStack.size > 1 && backStack.last().isDetailPaneKey()) {
            backStack.removeAt(backStack.lastIndex)
        }
        backStack.add(detailKey)
    }

    fun openAddEventFlow() {
        if (!vm.hasEnabledWritableAccount()) {
            vm.showMessage(noAccountsMsg)
            return
        }
        openDetailRoute(AddEventKey(currentDate.toEpochDays()))
    }

    fun goBackInNav() {
        if (drawerState.isOpen) {
            if (settingsSubScreen != SettingsSubScreen.ROOT) {
                settingsSubScreen = SettingsSubScreen.ROOT
            } else {
                coroutineScope.launch { drawerState.close() }
            }
            return
        }
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
            restoreCalendarFocus()
        }
    }

    fun stepActivePeriod(delta: Int) {
        focusedItem = null
        isFabVisible = true
        vm.stepPeriod(activeCalendarTab, delta)
        restoreCalendarFocus()
    }

    fun stepCalendarItemFocus(forward: Boolean) {
        val next = CalendarKeyboardNavigator.stepFocusedItem(
            items = activeFocusableItems,
            currentFocused = focusedItem,
            currentDate = currentDate,
            forward = forward
        )
        focusedItem = next
        if (next != null && next.date != currentDate) {
            vm.setCurrentDate(next.date)
        }
    }

    fun activateFocusedOrSelectedItem() {
        val resolved = CalendarKeyboardNavigator.resolveFocusedItem(activeFocusableItems, focusedItem)
        when (resolved) {
            is DayFocusableItem.Event -> {
                openDetailRoute(EventViewerKey(resolved.event.calendarId, resolved.event.id))
                if (canShowTwoPanes) {
                    restoreCalendarFocus()
                }
            }
            is DayFocusableItem.Lunar -> {
                activeLunarDialogEvent = resolved.lunarEvent
            }
            is DayFocusableItem.HistoricalBlock -> {
                historicalDialogEpochDays = resolved.date.toEpochDays()
            }
            is DayFocusableItem.DayHeaderOnly -> {
                if (activeCalendarTab == CalendarTab.WEEK) {
                    vm.setCurrentDate(resolved.date)
                    switchCalendarTab(CalendarTab.DAY)
                }
            }
            null -> {
                if (activeCalendarTab == CalendarTab.WEEK) {
                    switchCalendarTab(CalendarTab.DAY)
                } else if (activeCalendarTab == CalendarTab.DAY && activeFocusableItems.isNotEmpty()) {
                    val first = activeFocusableItems.first()
                    focusedItem = first
                    if (activeFocusableItems.size == 1) {
                        when (first) {
                            is DayFocusableItem.Event -> {
                                openDetailRoute(EventViewerKey(first.event.calendarId, first.event.id))
                                if (canShowTwoPanes) restoreCalendarFocus()
                            }
                            is DayFocusableItem.Lunar -> activeLunarDialogEvent = first.lunarEvent
                            is DayFocusableItem.HistoricalBlock -> historicalDialogEpochDays = first.date.toEpochDays()
                            is DayFocusableItem.DayHeaderOnly -> Unit
                        }
                    }
                }
            }
        }
    }

    val isCalendarKeyboardActive = !hasModalOverlay &&
        drawerState.isClosed &&
        !isAddOrEditOpen &&
        !isFullScreenMobileDetail &&
        !isViewerPaneFocused

    SlingshotTheme(settings = settings) {
        val colors = LocalSlingshotColors.current
        val bottomInsetsPadding = WindowInsets.navigationBars.asPaddingValues()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(rootFocusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val ctrl = event.isCtrlPressed || event.isMetaPressed
                    val shift = event.isShiftPressed
                    val alt = event.isAltPressed

                    // 1. Escape: dismiss temporary UI (dialogs -> drawer -> detail pane -> item highlight)
                    if (event.key == Key.Escape) {
                        return@onPreviewKeyEvent when {
                            activeLunarDialogEvent != null -> {
                                activeLunarDialogEvent = null
                                true
                            }
                            historicalDialogEpochDays != Long.MIN_VALUE -> {
                                historicalDialogEpochDays = Long.MIN_VALUE
                                true
                            }
                            menstrualDialogEpochDays != Long.MIN_VALUE -> {
                                menstrualDialogEpochDays = Long.MIN_VALUE
                                true
                            }
                            drawerState.isOpen -> {
                                if (settingsSubScreen != SettingsSubScreen.ROOT) {
                                    settingsSubScreen = SettingsSubScreen.ROOT
                                } else {
                                    coroutineScope.launch { drawerState.close() }
                                }
                                true
                            }
                            backStack.size > 1 && backStack.last().isDetailPaneKey() -> {
                                backStack.removeAt(backStack.lastIndex)
                                restoreCalendarFocus()
                                true
                            }
                            focusedItem != null -> {
                                focusedItem = null
                                true
                            }
                            else -> false
                        }
                    }

                    // Do not intercept keys while a modal overlay or settings drawer is open
                    if (hasModalOverlay || drawerState.isOpen) {
                        return@onPreviewKeyEvent false
                    }

                    // 2. Global Ctrl / Cmd shortcuts
                    if (ctrl && !alt) {
                        when (event.key) {
                            Key.One, Key.NumPad1 -> {
                                switchCalendarTab(CalendarTab.MONTH)
                                return@onPreviewKeyEvent true
                            }
                            Key.Two, Key.NumPad2 -> {
                                switchCalendarTab(CalendarTab.WEEK)
                                return@onPreviewKeyEvent true
                            }
                            Key.Three, Key.NumPad3 -> {
                                switchCalendarTab(CalendarTab.DAY)
                                return@onPreviewKeyEvent true
                            }
                            Key.T -> {
                                focusedItem = null
                                vm.jumpToToday()
                                reselectScrollTrigger++
                                restoreCalendarFocus()
                                return@onPreviewKeyEvent true
                            }
                            Key.N -> {
                                openAddEventFlow()
                                return@onPreviewKeyEvent true
                            }
                            Key.R -> {
                                vm.requestSync()
                                return@onPreviewKeyEvent true
                            }
                            else -> Unit
                        }
                    }

                    if (event.key == Key.F5) {
                        vm.requestSync()
                        return@onPreviewKeyEvent true
                    }

                    // 3. Calendar browsing shortcuts (disabled when typing in Add/Edit event pane)
                    if (!isCalendarKeyboardActive || ctrl) {
                        return@onPreviewKeyEvent false
                    }

                    // PageUp / PageDown or Alt+Left / Alt+Right: Step previous/next period
                    if (event.key == Key.PageUp || (alt && event.key == Key.DirectionLeft)) {
                        stepActivePeriod(-1)
                        return@onPreviewKeyEvent true
                    }
                    if (event.key == Key.PageDown || (alt && event.key == Key.DirectionRight)) {
                        stepActivePeriod(+1)
                        return@onPreviewKeyEvent true
                    }
                    if (alt) return@onPreviewKeyEvent false

                    // Spacebar: when Menstrual Calendar is enabled and a day is selected, toggle flow
                    // (Shift+Space opens the full Menstrual Calendar dialog)
                    if (event.key == Key.Spacebar && settings.menstrualEnabled) {
                        if (shift) {
                            menstrualDialogEpochDays = currentDate.toEpochDays()
                        } else {
                            vm.toggleMenstrualFlow(currentDate)
                        }
                        return@onPreviewKeyEvent true
                    }

                    val isEnterKey = event.key == Key.Enter ||
                        event.key == Key.NumPadEnter ||
                        event.key == Key.DirectionCenter

                    when (activeCalendarTab) {
                        CalendarTab.MONTH -> {
                            when {
                                // Shift + Left / Right in Month view changes month
                                shift && event.key == Key.DirectionLeft -> {
                                    stepActivePeriod(-1)
                                    true
                                }
                                shift && event.key == Key.DirectionRight -> {
                                    stepActivePeriod(+1)
                                    true
                                }
                                // Arrow keys otherwise move between days (changing months when running off month)
                                !shift && event.key == Key.DirectionLeft -> {
                                    vm.setCurrentDate(CalendarKeyboardNavigator.stepMonthGridDay(currentDate, -1))
                                    true
                                }
                                !shift && event.key == Key.DirectionRight -> {
                                    vm.setCurrentDate(CalendarKeyboardNavigator.stepMonthGridDay(currentDate, +1))
                                    true
                                }
                                !shift && event.key == Key.DirectionUp -> {
                                    vm.setCurrentDate(CalendarKeyboardNavigator.stepMonthGridDay(currentDate, -7))
                                    true
                                }
                                !shift && event.key == Key.DirectionDown -> {
                                    vm.setCurrentDate(CalendarKeyboardNavigator.stepMonthGridDay(currentDate, +7))
                                    true
                                }
                                // Tab / Shift+Tab jumps between days with events in the month
                                event.key == Key.Tab -> {
                                    val nextDay = CalendarKeyboardNavigator.stepMonthEventDay(
                                        currentDate = currentDate,
                                        eventsByDate = eventsByDate,
                                        getLunarEvent = { d -> if (assetsReady) vm.getLunarEventForDate(d) else null },
                                        forward = !shift
                                    )
                                    vm.setCurrentDate(nextDay)
                                    true
                                }
                                // Enter on selected day in Month view is the same as clicking it
                                isEnterKey -> {
                                    switchCalendarTab(CalendarTab.WEEK)
                                    true
                                }
                                else -> false
                            }
                        }

                        CalendarTab.WEEK, CalendarTab.DAY -> {
                            when {
                                // Left / Right arrows change weeks (in Week view) or days (in Day view)
                                event.key == Key.DirectionLeft -> {
                                    stepActivePeriod(-1)
                                    true
                                }
                                event.key == Key.DirectionRight -> {
                                    stepActivePeriod(+1)
                                    true
                                }
                                // Tab and Down move forward through events & items
                                event.key == Key.DirectionDown || (event.key == Key.Tab && !shift) -> {
                                    stepCalendarItemFocus(forward = true)
                                    true
                                }
                                // Shift+Tab and Up move backward through events & items
                                event.key == Key.DirectionUp || (event.key == Key.Tab && shift) -> {
                                    stepCalendarItemFocus(forward = false)
                                    true
                                }
                                // Enter activates the selected event or item just like clicking
                                isEnterKey -> {
                                    activateFocusedOrSelectedItem()
                                    true
                                }
                                else -> false
                            }
                        }
                    }
                }
        ) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = !isFullScreenMobileDetail,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerShape = RectangleShape,
                        drawerContainerColor = Color(0xFFCCCCCC),
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        modifier = Modifier.widthIn(max = 420.dp)
                    ) {
                        SettingsDrawerContent(
                            subScreen = settingsSubScreen,
                            onSubScreenChange = { settingsSubScreen = it },
                            settings = settings,
                            onUpdateSettings = vm::updateSettings,
                            accounts = accounts,
                            calendarsByAccount = calendarsByAccount,
                            onAccountEnabledChange = vm::setAccountEnabled,
                            onCalendarSelectedChange = vm::setCalendarSelected,
                            onConnectAccountClick = onConnectAccountClick,
                            onOpenMenstrualCalendar = {
                                coroutineScope.launch { drawerState.close() }
                                menstrualDialogEpochDays = currentDate.toEpochDays()
                            },
                            onOpenExternalUrl = vm::openExternalUrl
                        )
                    }
                }
            ) {
                Scaffold(
                    containerColor = colors.backgroundColor,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        AnimatedVisibility(
                            visible = isFabVisible && !isFullScreenMobileDetail,
                            enter = scaleIn() + fadeIn(),
                            exit = scaleOut() + fadeOut()
                        ) {
                            val addTooltip = stringResource(Res.string.tooltip_add_event)
                            SlingshotTooltipBox(
                                tooltip = addTooltip,
                                modifier = Modifier.windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.End)
                                )
                            ) {
                                FloatingActionButton(
                                    onClick = { openAddEventFlow() },
                                    shape = CircleShape,
                                    containerColor = colors.mainColor,
                                    contentColor = colors.onMainColor,
                                    modifier = Modifier.handCursor()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = addTooltip
                                    )
                                }
                            }
                        }
                    }
                ) { _ ->
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (!isFullScreenMobileDetail) {
                            // 1. Dark ActionBar matching legacy Theme.AppCompat.Light.DarkActionBar
                            SlingshotTopActionBar(
                                isDrawerOpen = drawerState.isOpen,
                                currentYear = currentDate.year,
                                topBarHeight = settings.topBarHeight,
                                onToggleDrawer = {
                                    if (drawerState.isOpen && settingsSubScreen != SettingsSubScreen.ROOT) {
                                        settingsSubScreen = SettingsSubScreen.ROOT
                                    } else {
                                        coroutineScope.launch {
                                            if (drawerState.isOpen) drawerState.close() else drawerState.open()
                                        }
                                    }
                                },
                                onSyncClick = { vm.requestSync() }
                            )

                            // 2. Indeterminate Sync ProgressBar (`progress_main`)
                            val progressHeight = if (settings.topBarHeight == TopBarHeight.COMPACT) 3.dp else 4.dp
                            if (isSyncing) {
                                LinearProgressIndicator(
                                    color = colors.mainColor,
                                    trackColor = colors.backgroundColor,
                                    modifier = Modifier.fillMaxWidth().height(progressHeight)
                                )
                            } else {
                                Spacer(Modifier.height(progressHeight))
                            }

                            // 3. Hand-drawn Month Artwork + Prev/Today/Next + Month / Week / Day Switcher Row
                            SlingshotArtisticSwitcherHeader(
                                currentDate = currentDate,
                                activeTab = activeCalendarTab,
                                topBarHeight = settings.topBarHeight,
                                onStepPeriod = { delta -> stepActivePeriod(delta) },
                                onTodayClick = {
                                    focusedItem = null
                                    vm.jumpToToday()
                                    reselectScrollTrigger++
                                    restoreCalendarFocus()
                                },
                                onTabSelect = { tab ->
                                    if (tab == activeCalendarTab && tab == CalendarTab.WEEK) {
                                        reselectScrollTrigger++
                                        restoreCalendarFocus()
                                    } else {
                                        switchCalendarTab(tab)
                                    }
                                }
                            )

                            // 4. Hand-drawn Stars Divider (`image_main_divider`) — capped height, tiled horizontally
                            val (dividerMinH, dividerMaxH) = when (settings.topBarHeight) {
                                TopBarHeight.LARGE -> 21.dp to 32.dp
                                TopBarHeight.NORMAL -> 14.dp to 22.dp
                                TopBarHeight.COMPACT -> 9.dp to 13.dp
                            }
                            RepeatingHorizontalVectorDivider(
                                resource = ArtworkCatalog.topHeaderDivider,
                                tint = colors.mainColor,
                                minHeight = dividerMinH,
                                maxHeight = dividerMaxH,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        } else {
                            // Full-screen mobile detail view: pad top status bar cleanly
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.Black)
                                    .statusBarsPadding()
                            )
                        }

                        // 5. Jetpack Navigation 3 NavDisplay with Adaptive ListDetailSceneStrategy
                        val decorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                            rememberViewModelStoreNavEntryDecorator<NavKey>()
                        )

                        NavDisplay(
                            backStack = backStack,
                            onBack = { goBackInNav() },
                            entryDecorators = decorators,
                            sceneStrategies = activeSceneStrategies,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                            entryProvider = entryProvider {
                                entry<MonthCalendarKey>(
                                    metadata = ListDetailSceneStrategy.listPane()
                                ) {
                                    // Trigger recomposition when historical/moon assets finish loading
                                    val ready = assetsReady
                                    MonthlyCalendarScreen(
                                        currentDate = currentDate,
                                        today = today,
                                        settings = settings,
                                        eventsByDate = eventsByDate,
                                        menstrualRecords = menstrualRecords,
                                        getLunarEvent = { d -> if (ready) vm.getLunarEventForDate(d) else null },
                                        onMonthPageChanged = { newDate -> vm.setCurrentDate(newDate) },
                                        onDayClicked = { clickedDate ->
                                            vm.setCurrentDate(clickedDate)
                                            switchCalendarTab(CalendarTab.WEEK)
                                        },
                                        fabScrollConnection = fabScrollConnection,
                                        bottomInsetPadding = bottomInsetsPadding,
                                        modifier = Modifier.onShiftOrHorizontalWheelStep { delta ->
                                            stepActivePeriod(delta)
                                        }
                                    )
                                }

                                entry<WeekCalendarKey>(
                                    metadata = ListDetailSceneStrategy.listPane()
                                ) {
                                    val ready = assetsReady
                                    WeeklyCalendarScreen(
                                        currentDate = currentDate,
                                        today = today,
                                        settings = settings,
                                        eventsByDate = eventsByDate,
                                        menstrualRecords = menstrualRecords,
                                        getSampledHistoricalEvents = { d ->
                                            if (ready) vm.getHistoricalEventsForDate(d, all = false) else emptyList()
                                        },
                                        getLunarEvent = { d -> if (ready) vm.getLunarEventForDate(d) else null },
                                        focusedItem = focusedItem,
                                        onWeekPageChanged = { newDate ->
                                            focusedItem = null
                                            isFabVisible = true
                                            vm.setCurrentDate(newDate)
                                        },
                                        onSelectDay = { dayDate ->
                                            focusedItem = null
                                            vm.setCurrentDate(dayDate)
                                            restoreCalendarFocus()
                                        },
                                        onOpenDayView = { dayDate ->
                                            vm.setCurrentDate(dayDate)
                                            switchCalendarTab(CalendarTab.DAY)
                                        },
                                        onFocusItem = { item ->
                                            focusedItem = item
                                            if (item.date != currentDate) {
                                                vm.setCurrentDate(item.date)
                                            }
                                            restoreCalendarFocus()
                                        },
                                        onEventClicked = { ev ->
                                            openDetailRoute(EventViewerKey(ev.calendarId, ev.id))
                                            if (canShowTwoPanes) restoreCalendarFocus()
                                        },
                                        onHistoricalClicked = { d -> historicalDialogEpochDays = d.toEpochDays() },
                                        onLunarClicked = { lunar -> activeLunarDialogEvent = lunar },
                                        onToggleMenstrualFlow = { d ->
                                            vm.setCurrentDate(d)
                                            vm.toggleMenstrualFlow(d)
                                            restoreCalendarFocus()
                                        },
                                        onOpenMenstrualCalendar = { d ->
                                            vm.setCurrentDate(d)
                                            menstrualDialogEpochDays = d.toEpochDays()
                                        },
                                        fabScrollConnection = fabScrollConnection,
                                        bottomInsetPadding = bottomInsetsPadding,
                                        reselectScrollTrigger = reselectScrollTrigger,
                                        modifier = Modifier.onShiftOrHorizontalWheelStep { delta ->
                                            stepActivePeriod(delta)
                                        }
                                    )
                                }

                                entry<DayCalendarKey>(
                                    metadata = ListDetailSceneStrategy.listPane()
                                ) {
                                    val ready = assetsReady
                                    DailyCalendarScreen(
                                        currentDate = currentDate,
                                        today = today,
                                        settings = settings,
                                        eventsByDate = eventsByDate,
                                        menstrualRecords = menstrualRecords,
                                        getSampledHistoricalEvents = { d ->
                                            if (ready) vm.getHistoricalEventsForDate(d, all = false) else emptyList()
                                        },
                                        getLunarEvent = { d -> if (ready) vm.getLunarEventForDate(d) else null },
                                        focusedItem = focusedItem,
                                        onDayPageChanged = { newDate ->
                                            focusedItem = null
                                            isFabVisible = true
                                            vm.setCurrentDate(newDate)
                                        },
                                        onFocusItem = { item ->
                                            focusedItem = item
                                            restoreCalendarFocus()
                                        },
                                        onEventClicked = { ev ->
                                            openDetailRoute(EventViewerKey(ev.calendarId, ev.id))
                                            if (canShowTwoPanes) restoreCalendarFocus()
                                        },
                                        onHistoricalClicked = { d -> historicalDialogEpochDays = d.toEpochDays() },
                                        onLunarClicked = { lunar -> activeLunarDialogEvent = lunar },
                                        onToggleMenstrualFlow = { d ->
                                            vm.toggleMenstrualFlow(d)
                                            restoreCalendarFocus()
                                        },
                                        onOpenMenstrualCalendar = { d -> menstrualDialogEpochDays = d.toEpochDays() },
                                        fabScrollConnection = fabScrollConnection,
                                        bottomInsetPadding = bottomInsetsPadding,
                                        modifier = Modifier.onShiftOrHorizontalWheelStep { delta ->
                                            stepActivePeriod(delta)
                                        }
                                    )
                                }

                                entry<EventViewerKey>(
                                    metadata = ListDetailSceneStrategy.detailPane()
                                ) { key ->
                                    val liveEvent: CalendarEvent? = vm.findEventById(key.calendarId, key.eventId)
                                    val calDisplayName = remember(liveEvent, calendarsByAccount) {
                                        if (liveEvent == null) ""
                                        else calendarsByAccount[liveEvent.accountName]
                                            ?.firstOrNull { it.id == liveEvent.calendarId }
                                            ?.displayTitle
                                            ?: liveEvent.calendarId
                                    }

                                    EventViewerPane(
                                        event = liveEvent,
                                        calendarDisplayName = calDisplayName,
                                        is24HourTime = settings.is24HourTime,
                                        isMultiPane = isMultiPane,
                                        onEdit = { ev ->
                                            // Replace viewer with edit pane
                                            if (backStack.lastOrNull() == key) {
                                                backStack.removeAt(backStack.lastIndex)
                                            }
                                            backStack.add(EditEventKey(ev.calendarId, ev.id))
                                        },
                                        onDelete = { ev, deleteAll ->
                                            vm.deleteEvent(ev, deleteAll)
                                            if (backStack.lastOrNull() == key) {
                                                backStack.removeAt(backStack.lastIndex)
                                            }
                                            restoreCalendarFocus()
                                        },
                                        onShowMessage = vm::showMessage,
                                        onClose = {
                                            if (backStack.size > 1) {
                                                backStack.removeAt(backStack.lastIndex)
                                            }
                                            restoreCalendarFocus()
                                        },
                                        modifier = Modifier.onFocusChanged { focusState ->
                                            isViewerPaneFocused = focusState.hasFocus
                                        }
                                    )
                                }

                                entry<AddEventKey>(
                                    metadata = ListDetailSceneStrategy.detailPane()
                                ) { key ->
                                    AddEditEventPane(
                                        existingEvent = null,
                                        defaultDate = SimpleDate.fromEpochDays(key.defaultEpochDays),
                                        accounts = accounts,
                                        calendarsByAccount = calendarsByAccount,
                                        defaultAccountAndCalendar = vm.bestDefaultAccountAndCalendar(),
                                        is24HourTime = settings.is24HourTime,
                                        isMultiPane = isMultiPane,
                                        onSave = { newEvent ->
                                            vm.addEvent(newEvent)
                                            if (backStack.lastOrNull() == key && backStack.size > 1) {
                                                backStack.removeAt(backStack.lastIndex)
                                            }
                                            restoreCalendarFocus()
                                        },
                                        onDiscard = {
                                            if (backStack.size > 1) {
                                                backStack.removeAt(backStack.lastIndex)
                                            }
                                            restoreCalendarFocus()
                                        }
                                    )
                                }

                                entry<EditEventKey>(
                                    metadata = ListDetailSceneStrategy.detailPane()
                                ) { key ->
                                    val liveEvent = vm.findEventById(key.calendarId, key.eventId)
                                    AddEditEventPane(
                                        existingEvent = liveEvent,
                                        defaultDate = currentDate,
                                        accounts = accounts,
                                        calendarsByAccount = calendarsByAccount,
                                        defaultAccountAndCalendar = vm.bestDefaultAccountAndCalendar(),
                                        is24HourTime = settings.is24HourTime,
                                        isMultiPane = isMultiPane,
                                        onSave = { edited ->
                                            vm.editEvent(edited)
                                            if (backStack.lastOrNull() == key && backStack.size > 1) {
                                                backStack.removeAt(backStack.lastIndex)
                                            }
                                            restoreCalendarFocus()
                                        },
                                        onDiscard = {
                                            if (backStack.size > 1) {
                                                backStack.removeAt(backStack.lastIndex)
                                            }
                                            restoreCalendarFocus()
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            }

            // Overlays: Historical Events Dialog, Lunar Event Dialog, Menstrual Calendar Dialog
            if (historicalDialogEpochDays != Long.MIN_VALUE) {
                val histDate = SimpleDate.fromEpochDays(historicalDialogEpochDays)
                val allHist = remember(histDate, assetsReady) {
                    vm.getHistoricalEventsForDate(histDate, all = true)
                }
                HistoricalEventsDialog(
                    date = histDate,
                    events = allHist,
                    onDismiss = { historicalDialogEpochDays = Long.MIN_VALUE }
                )
            }

            activeLunarDialogEvent?.let { lunarEv ->
                LunarEventDialog(
                    lunarEvent = lunarEv,
                    onDismiss = { activeLunarDialogEvent = null }
                )
            }

            if (menstrualDialogEpochDays != Long.MIN_VALUE) {
                val pivot = SimpleDate.fromEpochDays(menstrualDialogEpochDays)
                val stats = remember(menstrualRecords, settings.ignoreIrregularFlows) {
                    vm.calculateMenstrualStats()
                }
                MenstrualCalendarDialog(
                    pivotDate = pivot,
                    records = menstrualRecords,
                    stats = stats,
                    showOvulation = settings.predictOvulation,
                    showFertility = settings.predictFertility,
                    onToggleFlowDate = { d -> vm.toggleMenstrualFlow(d) },
                    onDismiss = { menstrualDialogEpochDays = Long.MIN_VALUE }
                )
            }
        }
    }
}

@Composable
private fun SlingshotTopActionBar(
    isDrawerOpen: Boolean,
    currentYear: Int,
    topBarHeight: TopBarHeight,
    onToggleDrawer: () -> Unit,
    onSyncClick: () -> Unit
) {
    val drawerTooltip = if (isDrawerOpen) {
        stringResource(Res.string.drawer_close)
    } else {
        stringResource(Res.string.drawer_open)
    }
    val syncTooltip = stringResource(Res.string.tooltip_sync)

    val barHeight = when (topBarHeight) {
        TopBarHeight.LARGE -> 78.dp
        TopBarHeight.NORMAL -> 52.dp
        TopBarHeight.COMPACT -> 32.dp
    }
    val buttonSize = when (topBarHeight) {
        TopBarHeight.LARGE -> 60.dp
        TopBarHeight.NORMAL -> 48.dp
        TopBarHeight.COMPACT -> 32.dp
    }
    val iconSize = when (topBarHeight) {
        TopBarHeight.LARGE -> 32.dp
        TopBarHeight.NORMAL -> 24.dp
        TopBarHeight.COMPACT -> 19.dp
    }
    val titleFontSize = when (topBarHeight) {
        TopBarHeight.LARGE -> 25.sp
        TopBarHeight.NORMAL -> 19.sp
        TopBarHeight.COMPACT -> 14.sp
    }
    val yearFontSize = when (topBarHeight) {
        TopBarHeight.LARGE -> 18.sp
        TopBarHeight.NORMAL -> 14.sp
        TopBarHeight.COMPACT -> 12.sp
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF212121))
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .height(barHeight)
            .padding(horizontal = 4.dp)
    ) {
        SlingshotTooltipBox(tooltip = drawerTooltip) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(buttonSize)
                    .handCursor()
                    .clickable(role = Role.Button, onClick = onToggleDrawer)
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = drawerTooltip,
                    tint = Color.White,
                    modifier = Modifier.size(iconSize)
                )
            }
        }

        Text(
            text = stringResource(Res.string.app_name),
            color = Color.White,
            fontSize = titleFontSize,
            lineHeight = titleFontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 8.dp)
        )

        Text(
            text = currentYear.toString(),
            color = Color.White.copy(alpha = 0.72f),
            fontSize = yearFontSize,
            lineHeight = yearFontSize,
            maxLines = 1,
            modifier = Modifier.padding(end = 4.dp)
        )

        SlingshotTooltipBox(tooltip = syncTooltip) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(buttonSize)
                    .handCursor()
                    .clickable(role = Role.Button, onClick = onSyncClick)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = syncTooltip,
                    tint = Color.White,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

/**
 * Slingshot's iconic top header row (`activity_slingshot.xml`):
 * - Left: Hand-drawn Month artwork (`month_<name>_*.xml`) tinted in Main Colour
 * - Optional hand-drawn Year artwork if any `year_<yyyy>_*.xml` vector drawable is added
 * - Right controls: (Prev / Today / Next on medium+ widths), Month (`icon_month`), Week (`icon_week`), Day (`icon_day`)
 */
@Composable
private fun SlingshotArtisticSwitcherHeader(
    currentDate: SimpleDate,
    activeTab: CalendarTab,
    topBarHeight: TopBarHeight,
    onStepPeriod: (Int) -> Unit,
    onTodayClick: () -> Unit,
    onTabSelect: (CalendarTab) -> Unit
) {
    val colors = LocalSlingshotColors.current
    val monthDrawable = remember(currentDate.monthNameLower) {
        ArtworkCatalog.getMonthHeaderDrawable(currentDate.monthNameLower)
    }
    val yearDrawable = remember(currentDate.year) {
        ArtworkCatalog.getYearHeaderDrawableOrNull(currentDate.year)
    }

    val rowHeight = when (topBarHeight) {
        TopBarHeight.LARGE -> 94.dp
        TopBarHeight.NORMAL -> 62.dp
        TopBarHeight.COMPACT -> 38.dp
    }
    val buttonWidth = when (topBarHeight) {
        TopBarHeight.LARGE -> 54.dp
        TopBarHeight.NORMAL -> 50.dp
        TopBarHeight.COMPACT -> 38.dp
    }
    val buttonHeight = when (topBarHeight) {
        TopBarHeight.LARGE -> 84.dp
        TopBarHeight.NORMAL -> 56.dp
        TopBarHeight.COMPACT -> 34.dp
    }
    val iconHeight = when (topBarHeight) {
        TopBarHeight.LARGE -> 46.dp
        TopBarHeight.NORMAL -> 38.dp
        TopBarHeight.COMPACT -> 24.dp
    }
    val yearHeight = when (topBarHeight) {
        TopBarHeight.LARGE -> 66.dp
        TopBarHeight.NORMAL -> 44.dp
        TopBarHeight.COMPACT -> 26.dp
    }
    val indicatorWidth = when (topBarHeight) {
        TopBarHeight.LARGE -> 30.dp
        TopBarHeight.NORMAL -> 26.dp
        TopBarHeight.COMPACT -> 20.dp
    }
    val arrowButtonWidth = when (topBarHeight) {
        TopBarHeight.LARGE -> 36.dp
        TopBarHeight.NORMAL -> 32.dp
        TopBarHeight.COMPACT -> 26.dp
    }
    val arrowIconSize = when (topBarHeight) {
        TopBarHeight.LARGE -> 28.dp
        TopBarHeight.NORMAL -> 24.dp
        TopBarHeight.COMPACT -> 18.dp
    }

    val prevTooltip = when (activeTab) {
        CalendarTab.MONTH -> stringResource(Res.string.tooltip_prev_month)
        CalendarTab.WEEK -> stringResource(Res.string.tooltip_prev_week)
        CalendarTab.DAY -> stringResource(Res.string.tooltip_prev_day)
    }
    val nextTooltip = when (activeTab) {
        CalendarTab.MONTH -> stringResource(Res.string.tooltip_next_month)
        CalendarTab.WEEK -> stringResource(Res.string.tooltip_next_week)
        CalendarTab.DAY -> stringResource(Res.string.tooltip_next_day)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .height(rowHeight)
    ) {
        val showStepArrows = maxWidth >= 460.dp

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            // Left: Hand-drawn Month artwork scaling cleanly with the configured TopBarHeight
            val monthHeaderTooltip = "${currentDate.monthNameTitle} ${currentDate.year}"
            SlingshotTooltipBox(
                tooltip = monthHeaderTooltip,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(2.dp)
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.fillMaxSize()
                ) {
                    TintedVectorImage(
                        resource = monthDrawable,
                        tint = colors.mainColor,
                        contentDescription = monthHeaderTooltip,
                        alignment = Alignment.CenterStart,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (yearDrawable != null) {
                TintedVectorImage(
                    resource = yearDrawable,
                    tint = colors.mainColor,
                    contentDescription = currentDate.year.toString(),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(yearHeight).padding(horizontal = 4.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            if (showStepArrows) {
                HeaderStepArrowButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    tooltip = prevTooltip,
                    tint = colors.mainColor,
                    buttonWidth = arrowButtonWidth,
                    buttonHeight = buttonHeight,
                    iconSize = arrowIconSize,
                    onClick = { onStepPeriod(-1) }
                )
            }

            // Today Button
            HeaderVectorButton(
                resource = ArtworkCatalog.iconToday,
                tooltip = stringResource(Res.string.tooltip_today),
                isSelected = false,
                tint = colors.mainColor,
                buttonWidth = buttonWidth,
                buttonHeight = buttonHeight,
                iconHeight = iconHeight,
                indicatorWidth = indicatorWidth,
                onClick = onTodayClick
            )

            if (showStepArrows) {
                HeaderStepArrowButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    tooltip = nextTooltip,
                    tint = colors.mainColor,
                    buttonWidth = arrowButtonWidth,
                    buttonHeight = buttonHeight,
                    iconSize = arrowIconSize,
                    onClick = { onStepPeriod(+1) }
                )
            }

            Spacer(modifier = Modifier.width(if (topBarHeight == TopBarHeight.COMPACT) 4.dp else 8.dp))

            // Month / Week / Day View Switcher Buttons
            HeaderVectorButton(
                resource = ArtworkCatalog.iconMonth,
                tooltip = stringResource(Res.string.tooltip_month_view),
                isSelected = activeTab == CalendarTab.MONTH,
                tint = colors.mainColor,
                buttonWidth = buttonWidth,
                buttonHeight = buttonHeight,
                iconHeight = iconHeight,
                indicatorWidth = indicatorWidth,
                onClick = { onTabSelect(CalendarTab.MONTH) }
            )
            HeaderVectorButton(
                resource = ArtworkCatalog.iconWeek,
                tooltip = stringResource(Res.string.tooltip_week_view),
                isSelected = activeTab == CalendarTab.WEEK,
                tint = colors.mainColor,
                buttonWidth = buttonWidth,
                buttonHeight = buttonHeight,
                iconHeight = iconHeight,
                indicatorWidth = indicatorWidth,
                onClick = { onTabSelect(CalendarTab.WEEK) }
            )
            HeaderVectorButton(
                resource = ArtworkCatalog.iconDay,
                tooltip = stringResource(Res.string.tooltip_day_view),
                isSelected = activeTab == CalendarTab.DAY,
                tint = colors.mainColor,
                buttonWidth = buttonWidth,
                buttonHeight = buttonHeight,
                iconHeight = iconHeight,
                indicatorWidth = indicatorWidth,
                onClick = { onTabSelect(CalendarTab.DAY) }
            )
        }
    }
}

@Composable
private fun HeaderStepArrowButton(
    icon: ImageVector,
    tooltip: String,
    tint: Color,
    buttonWidth: Dp,
    buttonHeight: Dp,
    iconSize: Dp,
    onClick: () -> Unit
) {
    SlingshotTooltipBox(tooltip = tooltip) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = buttonWidth, height = buttonHeight)
                .handCursor()
                .clickable(role = Role.Button, onClick = onClick)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tooltip,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun HeaderVectorButton(
    resource: DrawableResource,
    tooltip: String,
    isSelected: Boolean,
    tint: Color,
    buttonWidth: Dp,
    buttonHeight: Dp,
    iconHeight: Dp,
    indicatorWidth: Dp,
    onClick: () -> Unit
) {
    SlingshotTooltipBox(tooltip = tooltip) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .size(width = buttonWidth, height = buttonHeight)
                .handCursor()
                .clickable(onClick = onClick)
                .padding(horizontal = 3.dp, vertical = 2.dp)
        ) {
            TintedVectorImage(
                resource = resource,
                tint = tint,
                contentDescription = tooltip,
                alignment = Alignment.BottomCenter,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(iconHeight)
            )
            Spacer(Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .width(indicatorWidth)
                    .height(2.dp)
                    .background(if (isSelected) tint else Color.Transparent)
            )
        }
    }
}
