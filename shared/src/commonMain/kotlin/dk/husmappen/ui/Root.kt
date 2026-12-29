@file:OptIn(ExperimentalMaterial3Api::class)

package dk.husmappen.ui

import dk.husmappen.core.tr

import dk.husmappen.platform.PlatformBackHandler
import dk.husmappen.platform.AutoBackupScreenPlatform
import dk.husmappen.platform.SyncScreenPlatform
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dk.husmappen.core.Attachment
import dk.husmappen.core.ItemType
import dk.husmappen.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Skærme der lægges oven på hovedvisningen. */
sealed interface Route {
    data class ItemDetail(val id: String) : Route
    data class ItemEdit(
        val id: String?,
        val type: ItemType = ItemType.DOKUMENT,
        val room: String = "",
        val preset: List<Attachment> = emptyList(),
    ) : Route

    data class TaskEdit(val id: String?, val room: String = "") : Route
    data object Rooms : Route
    data object Suggestions : Route
    data object AutoBackup : Route
    data object Sync : Route
    data object Language : Route
    data object Houses : Route
}

class Nav(
    private val stack: SnapshotStateList<Route>,
    val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    var tab by mutableIntStateOf(0)

    /** Rum der er valgt som filter i fanen Mappe (sættes fra rumoversigten). */
    var folderRoom by mutableStateOf<String?>(null)

    val top: Route? get() = stack.lastOrNull()
    val isOverlay: Boolean get() = stack.isNotEmpty()

    fun push(route: Route) {
        stack.add(route)
    }

    fun pop() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    fun replace(route: Route) {
        if (stack.isEmpty()) stack.add(route) else stack[stack.lastIndex] = route
    }

    /** Viser en kort besked, eventuelt med en handling som "Fortryd". */
    fun say(message: String, action: String? = null, onAction: (() -> Unit)? = null) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, action, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }
}

@Composable
fun HusRoot(store: Store) {
    val settings = store.data.settings
    HusTheme(settings) {
        androidx.compose.runtime.key(UiRefresh.epoch) {
            Box(Modifier.fillMaxSize().background(appBackground())) {
                if (settings.language.isBlank()) {
                    FirstLanguageScreen(store)
                } else if (!settings.onboarded) {
                    OnboardingScreen(store)
                } else {
                    MainFlow(store)
                }
            }
        }
    }
}

private class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private fun tabs() = listOf(
    Tab(tr("Hjem"), Icons.Outlined.Home),
    Tab(tr("Opgaver"), Icons.Outlined.Checklist),
    Tab(tr("Mappe"), Icons.Outlined.Folder),
    Tab(tr("Mere"), Icons.Outlined.MoreHoriz),
)

@Composable
private fun MainFlow(store: Store) {
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    val stack = remember { mutableStateListOf<Route>() }
    val nav = remember { Nav(stack, host, scope) }
    var showAdd by remember { mutableStateOf(false) }

    PlatformBackHandler(enabled = stack.isEmpty() && nav.tab != 0) { nav.tab = 0 }
    PlatformBackHandler(enabled = stack.isNotEmpty()) { nav.pop() }

    // Filer delt ind fra andre apps åbner straks en ny post.
    val incoming = store.incoming
    LaunchedEffect(incoming) {
        if (incoming.isNotEmpty()) {
            nav.push(Route.ItemEdit(id = null, type = ItemType.DOKUMENT, preset = incoming))
            store.incoming = emptyList()
        }
    }

    Box(Modifier.fillMaxSize()) {
        MainScaffold(store, nav, onAdd = { showAdd = true })

        AnimatedContent(
            targetState = nav.top,
            transitionSpec = {
                (fadeIn(tween(240)) + slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 8 }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 12 })
            },
            label = "overlay",
        ) { route ->
            if (route != null) {
                Surface(Modifier.fillMaxSize().background(appBackground()), color = Color.Transparent) {
                    OverlayScreen(route, store, nav)
                }
            } else {
                Spacer(Modifier.size(0.dp))
            }
        }

        SnackbarHost(
            hostState = host,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (nav.isOverlay) 12.dp else 88.dp, start = 12.dp, end = 12.dp),
        )
    }

    if (showAdd) {
        AddSheet(
            onDismiss = { showAdd = false },
            onPick = { route ->
                showAdd = false
                nav.push(route)
            },
        )
    }
}

@Composable
private fun OverlayScreen(route: Route, store: Store, nav: Nav) {
    when (route) {
        is Route.ItemDetail -> ItemDetailScreen(store, nav, route.id)
        is Route.ItemEdit -> ItemEditScreen(store, nav, route)
        is Route.TaskEdit -> TaskEditScreen(store, nav, route)
        Route.Rooms -> RoomsScreen(store, nav)
        Route.Suggestions -> SuggestionsScreen(store, nav)
        Route.AutoBackup -> AutoBackupScreenPlatform(store, nav)
        Route.Sync -> SyncScreenPlatform(store, nav)
        Route.Language -> LanguageScreen(store, nav)
        Route.Houses -> HousesScreen(store, nav)
    }
}

@Composable
private fun MainScaffold(store: Store, nav: Nav, onAdd: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val dark = isDarkUi()
    val animate = LocalAnimations.current
    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            NavigationBar(
                containerColor = c.surface,
                modifier = Modifier.drawBehind {
                    drawLine(c.outlineVariant, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                },
            ) {
                tabs().forEachIndexed { index, tab ->
                    val selected = nav.tab == index
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected && animate) 1.18f else 1f,
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                        label = "tabIcon",
                    )
                    NavigationBarItem(
                        selected = selected,
                        onClick = { nav.tab = index },
                        icon = {
                            Box(
                                Modifier
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                    .then(if (selected && dark) Modifier.glowBehind(c.primary, alpha = 0.4f) else Modifier),
                            ) {
                                Icon(tab.icon, contentDescription = null)
                            }
                        },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = if (dark) c.primary else c.onPrimaryContainer,
                            selectedTextColor = if (dark) c.primary else c.onSurface,
                            indicatorColor = if (dark) c.primary.copy(alpha = 0.16f) else c.primaryContainer,
                            unselectedIconColor = c.onSurfaceVariant,
                            unselectedTextColor = c.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
        floatingActionButton = {
            if (nav.tab != 3) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (nav.tab == 1) nav.push(Route.TaskEdit(null)) else onAdd()
                    },
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text(if (nav.tab == 1) tr("Ny opgave") else tr("Tilføj")) },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = if (dark) Modifier.glowBehind(c.primary, alpha = 0.28f, spread = 0.6f) else Modifier,
                )
            }
        },
    ) { pad ->
        Crossfade(
            targetState = nav.tab,
            animationSpec = tween(if (animate) 220 else 0),
            label = "tabs",
        ) { tab ->
            when (tab) {
                0 -> HomeScreen(store, nav, pad)
                1 -> TasksScreen(store, nav, pad)
                2 -> FolderScreen(store, nav, pad)
                else -> MoreScreen(store, nav, pad)
            }
        }
    }
}

@Composable
private fun AddSheet(onDismiss: () -> Unit, onPick: (Route) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            Text(tr("Hvad vil du tilføje?"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            AddRow(ItemType.DOKUMENT, tr("Dokument"), tr("Forsikring, skøde, tilladelse, tegning eller kvittering")) {
                onPick(Route.ItemEdit(null, ItemType.DOKUMENT))
            }
            AddRow(ItemType.UDSTYR, tr("Udstyr"), tr("Maskine eller installation med garanti og manual")) {
                onPick(Route.ItemEdit(null, ItemType.UDSTYR))
            }
            AddRow(ItemType.VAERDIER, tr("Faste værdier"), tr("Indreguleringer, filterstørrelser, farvekoder og lignende")) {
                onPick(Route.ItemEdit(null, ItemType.VAERDIER))
            }
        }
    }
}

@Composable
private fun AddRow(type: ItemType, title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeBadge(type, 48.dp)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
