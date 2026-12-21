package com.vaultscope.client.ui

import android.os.Parcelable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldDestinationItem
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

/** Every screen that can appear in a detail pane. Screens carry ids only and load their own data. */
sealed interface Screen : Parcelable {
    // Services
    @Parcelize data class ServiceDetail(val id: String) : Screen
    @Parcelize data class ServerCredentials(val serviceId: String) : Screen
    @Parcelize data object OcdGroups : Screen
    @Parcelize data class OcdGroupDetail(val id: String) : Screen
    @Parcelize data object CreateGroup : Screen
    @Parcelize data object OcdNodes : Screen
    @Parcelize data object AddNode : Screen
    @Parcelize data class OcdDomains(val serviceId: String, val isGame: Boolean) : Screen
    @Parcelize data class AddDomain(val serviceId: String, val subdomainBase: String) : Screen
    @Parcelize data class OcdEnvironment(val serviceId: String) : Screen
    @Parcelize data class OcdCompose(val serviceId: String) : Screen
    @Parcelize data class OcdDatabases(val serviceId: String) : Screen
    @Parcelize data class AddDatabase(val serviceId: String) : Screen
    @Parcelize data class OcdLogs(val serviceId: String) : Screen
    @Parcelize data class OcdUpdates(val serviceId: String) : Screen
    @Parcelize data class OcdGroupPicker(val serviceId: String) : Screen
    @Parcelize data class OcdExport(val serviceId: String) : Screen

    // Support
    @Parcelize data class TicketDetail(val id: String) : Screen
    @Parcelize data object NewTicket : Screen

    // Account
    @Parcelize data object Profile : Screen
    @Parcelize data object Billing : Screen
    @Parcelize data object Invoices : Screen
    @Parcelize data class InvoiceDetail(val id: String) : Screen
    @Parcelize data class InvoicePdf(val id: String, val number: String) : Screen
    @Parcelize data object BillingEmails : Screen
    @Parcelize data object Activity : Screen
    @Parcelize data object Security : Screen
    @Parcelize data object ChangePassword : Screen
    @Parcelize data object MfaSetup : Screen
    @Parcelize data object SftpPassword : Screen
    @Parcelize data object ApiKeys : Screen
    @Parcelize data object CreateApiKey : Screen
    @Parcelize data object Discord : Screen
    @Parcelize data object Privacy : Screen
    @Parcelize data object DeleteAccount : Screen
    @Parcelize data object AppSettings : Screen
}

/** Navigation inside one tab. */
@Stable
class PaneNav(
    /** Shows a screen from the list as the root of the detail pane. */
    val open: (Screen) -> Unit,
    /** Pushes a screen onto the detail pane. */
    val push: (Screen) -> Unit,
    /** Goes back one screen (or back to the list on a single pane). */
    val back: () -> Unit,
    /** Closes the detail pane, for example after its item was deleted. */
    val close: () -> Unit,
    /** The detail pane's root selection, highlighted in the list. */
    val selected: Screen?,
    /** Whether the detail pane shows a back button. */
    val canGoBack: Boolean,
)

val LocalPaneNav = compositionLocalOf<PaneNav> { error("No PaneNav provided") }

/** A screen the current tab should open, for example from a tapped notification. */
class PendingScreen(val screen: Screen, val consume: () -> Unit)

val LocalPendingScreen = compositionLocalOf<PendingScreen?> { null }

/**
 * A tab with a list and a detail pane.
 *
 * Phones and folded foldables show one pane at a time; tablets, unfolded foldables and wide windows show both.
 * The Material adaptive scaffold reads the window's size class and folding features, so on a foldable the
 * panes sit on either side of a separating hinge.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ListDetailTab(
    defaultSelection: Screen? = null,
    placeholder: @Composable () -> Unit,
    list: @Composable () -> Unit,
) {
    // Two panes from medium width up, so unfolded foldables get list and detail side by side like tablets.
    // The directive also keeps panes off a separating hinge.
    val directive = calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(currentWindowAdaptiveInfoV2())
    val stack: SnapshotStateList<Screen> = rememberSaveable(
        saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() }),
    ) { mutableStateListOf() }
    val stateHolder = rememberSaveableStateHolder()

    // The scaffold doesn't re-lay out its panes when the partition count changes while it is shown (folding,
    // unfolding, resizing a window), so it and its navigator are rebuilt then. The detail stack lives out here
    // and is reopened in the new scaffold.
    key(directive.maxHorizontalPartitions) {
        ListDetailScaffold(directive, stack, stateHolder, defaultSelection, placeholder, list)
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun ListDetailScaffold(
    directive: PaneScaffoldDirective,
    stack: SnapshotStateList<Screen>,
    stateHolder: SaveableStateHolder,
    defaultSelection: Screen?,
    placeholder: @Composable () -> Unit,
    list: @Composable () -> Unit,
) {
    val history = remember {
        buildList {
            add(ThreePaneScaffoldDestinationItem<Screen>(ListDetailPaneScaffoldRole.List))
            stack.firstOrNull()?.let { add(ThreePaneScaffoldDestinationItem(ListDetailPaneScaffoldRole.Detail, it)) }
        }
    }
    val navigator = rememberListDetailPaneScaffoldNavigator(scaffoldDirective = directive, initialDestinationHistory = history)
    val scope = rememberCoroutineScope()

    val value = navigator.scaffoldValue
    val twoPane = value[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded &&
        value[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded

    val nav = PaneNav(
        open = { screen ->
            stack.clear()
            stack.add(screen)
            scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, screen) }
        },
        push = { screen -> stack.add(screen) },
        back = {
            if (stack.size > 1) {
                stack.removeAt(stack.lastIndex)
            } else {
                scope.launch { navigator.navigateBack() }
            }
        },
        close = {
            stack.clear()
            scope.launch { navigator.navigateBack() }
        },
        selected = stack.firstOrNull(),
        canGoBack = stack.size > 1 || !twoPane,
    )

    LaunchedEffect(twoPane) {
        if (twoPane && stack.isEmpty() && defaultSelection != null) nav.open(defaultSelection)
    }
    val pending = LocalPendingScreen.current
    LaunchedEffect(pending) {
        pending?.let {
            nav.open(it.screen)
            it.consume()
        }
    }
    // Going back from the detail on a single pane leaves the stack behind; clear it so the list
    // doesn't show a stale selection.
    val pane = navigator.currentDestination?.pane
    val lastPane = remember { arrayOf(pane) }
    LaunchedEffect(pane) {
        if (!twoPane && lastPane[0] == ListDetailPaneScaffoldRole.Detail && pane == ListDetailPaneScaffoldRole.List) {
            stack.clear()
        }
        lastPane[0] = pane
    }

    CompositionLocalProvider(LocalPaneNav provides nav) {
        NavigableListDetailPaneScaffold(
            navigator = navigator,
            listPane = { AnimatedPane { list() } },
            detailPane = {
                AnimatedPane {
                    val top = stack.lastOrNull()
                    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }
                    AnimatedContent(
                        targetState = top,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "detail",
                    ) { screen ->
                        if (screen == null) {
                            placeholder()
                        } else {
                            stateHolder.SaveableStateProvider(screen.toString()) {
                                ScreenContent(screen)
                            }
                        }
                    }
                }
            },
        )
    }
}

/** The standard screen frame: a top app bar with an optional back button, and the content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaneScaffold(
    title: String,
    isDetail: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val nav = LocalPaneNav.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (isDetail && nav.canGoBack) {
                        IconButton(onClick = nav.back) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr(R.string.back))
                        }
                    }
                },
                actions = actions,
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = floatingActionButton,
        bottomBar = bottomBar,
        content = content,
    )
}
