package com.inkleaf.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import coil.Coil
import coil.ImageLoader
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.inkleaf.ui.catalog.uitype.LocalUiType
import com.inkleaf.ui.catalog.uitype.ProvideUiType
import com.inkleaf.ui.catalog.uitype.UiType
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import com.inkleaf.data.external.ExternalBookOpener
import com.inkleaf.data.external.ExternalOpenTarget
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.i18n.resolveStrings
import com.inkleaf.app.ui.components.EinkConfirmDialog
import com.inkleaf.app.ui.components.EinkModal
import com.inkleaf.app.ui.components.LocalColorProfile
import com.inkleaf.app.ui.components.LocalDisplayBehavior
import com.inkleaf.app.ui.components.LocalEinkMode
import com.inkleaf.app.ui.components.LocalImageFilter
import com.inkleaf.app.ui.components.LocalOnHome
import com.inkleaf.app.ui.components.toColorFilterOrNull
import com.inkleaf.app.ui.groups.GroupBrowseRoute
import com.inkleaf.app.ui.home.HomeScreen
import com.inkleaf.app.ui.pack.toIconPack
import com.inkleaf.app.ui.pack.tokenOverride
import com.inkleaf.app.ui.pack.toUiPackOrNull
import com.inkleaf.app.ui.reader.ReaderRoute
import com.inkleaf.app.ui.series.SeriesDetailScreen
import com.inkleaf.app.ui.settings.SettingsRoute
import com.inkleaf.app.ui.settings.SettingsViewModel
import com.inkleaf.app.ui.theme.KomgaReaderTheme
import com.inkleaf.app.ui.theme.ThemeMode
import com.inkleaf.domain.eink.EinkController
import com.inkleaf.domain.model.DisplayMode
import com.inkleaf.domain.model.ExternalOpenBehavior
import com.inkleaf.domain.model.displayBehaviorFor
import com.inkleaf.app.ui.components.AuroraSeriesTile
import com.inkleaf.ui.icons.ActiveIconPack
import com.inkleaf.ui.icons.DefaultIconPack
import com.inkleaf.ui.slots.UiSlotPack
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var buttonBus: HardwareButtonBus

    /** Device seam (Boox vs. no-op) — provides the [com.inkleaf.domain.eink.EinkCapabilities]. */
    @Inject lateinit var einkController: EinkController

    /**
     * The [coil.ImageLoader] built by Hilt with the source-seam fetchers
     * ([com.inkleaf.app.data.coil.SourcePageFetcher]/[com.inkleaf.app.data.coil.SourceCoverFetcher]).
     * Set as Coil's process-wide loader in [onCreate] — otherwise the Compose `AsyncImage`s use
     * Coil's default singleton, which does NOT resolve `SourceImage`/`SourceCover` (cover blank, pages black).
     */
    @Inject lateinit var imageLoader: ImageLoader

    @Inject lateinit var syncCoordinator: com.inkleaf.app.data.SyncCoordinator

    /** Wires an externally-opened book file into the reader (ephemeral open + optional import). */
    @Inject lateinit var externalOpener: ExternalBookOpener

    /**
     * The content:// URI of a VIEW intent waiting to be handled. Compose-observable so the
     * ephemeral-open driver in [setContent] reacts whether the intent arrived at cold start
     * ([onCreate]) or while the activity was already running ([onNewIntent]).
     */
    private val pendingExternalUri = mutableStateOf<Uri?>(null)

    private fun captureViewIntent(intent: android.content.Intent?) {
        if (intent?.action == android.content.Intent.ACTION_VIEW) {
            intent.data?.let { pendingExternalUri.value = it }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        captureViewIntent(intent)
    }

    /**
     * Lets us post the "update installed — tap to open" notification (the reliable relaunch path,
     * since background-activity-launch is blocked). On API 33+ POST_NOTIFICATIONS must be granted at
     * runtime, otherwise the notification is silently dropped.
     */
    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Volume keys page-turn only. Long-press / double-press shortcuts were removed: the Onyx Boox Go
    // Color 7 Gen2 firmware intercepts volume keys in its own policy layer before the app, so a held
    // press collapses to a tap and never reaches app KeyEvents nor an AccessibilityService key filter
    // (both verified on device). Only system apps reading /dev/input directly can use the hold, which a
    // sideloaded app cannot. We consume the key on down and emit the page turn on up.
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> true // consume; emit on key-up
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> {
                com.inkleaf.app.eink.volumeButtonEvent(keyCode)?.let { buttonBus.emit(it) }
                true
            }
            else -> super.onKeyUp(keyCode, event)
        }
    }

    /** Permanently hides the status AND navigation bars → true fullscreen without white system stripes. */
    private fun enterFullscreen() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterFullscreen()
    }

    /**
     * Navigates to the reader route and clears an already-open reader from the back stack
     * (including its entry) — otherwise the old book stays in the back stack (Back lands in the old
     * book instead of the library) and its composable/ViewModel keeps living (#45).
     */
    private fun NavController.navigateToReader(route: String) {
        val current = currentBackStackEntry?.destination?.route
        navigate(route) {
            if (current != null && current.startsWith("reader/")) {
                popUpTo(current) { inclusive = true }
            }
        }
    }

    /** Reader route with the viewer mode path arg + optional contentType query arg. */
    private fun readerRoute(
        bookId: String,
        sourceId: Long,
        pageCount: Int,
        format: String,
        stream: Boolean,
        viewerMode: String,
        contentType: String?,
    ): String = "reader/$bookId/$sourceId/$pageCount/$format/$stream/$viewerMode" +
        (contentType?.let { "?contentType=$it" } ?: "")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Set the seam-capable ImageLoader as Coil's process-wide loader BEFORE any
        // AsyncImage composes — otherwise Coil's default singleton won't load SourceImage/SourceCover.
        Coil.setImageLoader(imageLoader)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        enterFullscreen()
        ensureNotificationPermission()
        captureViewIntent(intent)
        setContent {
            val settingsViewModel: SettingsViewModel = hiltViewModel()
            val themeModeStr by settingsViewModel.themeMode.collectAsState()
            val languageStr by settingsViewModel.language.collectAsState()
            val displayModeStr by settingsViewModel.displayMode.collectAsState()
            val activeColorProfile by settingsViewModel.activeColorProfile.collectAsState()

            val themeMode = runCatching { ThemeMode.valueOf(themeModeStr) }.getOrDefault(ThemeMode.SYSTEM)
            val installedLanguages by settingsViewModel.availableLanguages.collectAsState()

            // External UI pack (L2): resolve the active pack. Icons (process-global) + theme tokens
            // are applied centrally here (like resolveStrings); HomeScreen does the shell override itself.
            val activeUiPackId by settingsViewModel.activeUiPack.collectAsState()
            val uiPacks by settingsViewModel.availableUiPacks.collectAsState()
            val activeUiPack = remember(activeUiPackId, uiPacks) {
                uiPacks.firstOrNull { it.packageName == activeUiPackId }
            }
            // ActiveIconPack is process-global (I1) and NOT recomposition-reactive: at app start with a
            // persisted pack it applies before the screens compose; a LIVE-switched pack only takes effect
            // when the icon-reading screens recompose (tab switch) or after a restart.
            LaunchedEffect(activeUiPack) {
                ActiveIconPack.current = activeUiPack?.toIconPack() ?: DefaultIconPack
            }
            val tokenOverride = remember(activeUiPack) { activeUiPack?.tokenOverride() }
            val externalPack = remember(activeUiPack) { activeUiPack?.toUiPackOrNull() }
            // remember: LocalStrings is a staticCompositionLocalOf (no equality check) — without
            // remember, resolveStrings allocates a new MapBackedStrings instance on every recomposition
            // (e.g. color-profile change) and recomposes the whole tree when a language plugin is active.
            val activeStrings = remember(languageStr, installedLanguages) {
                resolveStrings(languageStr, installedLanguages)
            }
            // Derive the device class on two orthogonal axes (motion ⟂ accent color):
            // motion follows the user's choice, accent color the hardware (Kaleido). LocalEinkMode
            // remains the derived bridge (!allowsMotion) for existing animation gates.
            val displayMode = runCatching { DisplayMode.valueOf(displayModeStr) }.getOrDefault(DisplayMode.EINK)
            val displayBehavior = displayBehaviorFor(displayMode, einkController.capabilities)
            val uiType = UiType.fromDisplayMode(displayMode)

            ProvideUiType(
                value = remember(uiType) { mutableStateOf(uiType) },
            ) {
                CompositionLocalProvider(
                    LocalStrings provides activeStrings,
                    LocalDisplayBehavior provides displayBehavior,
                    LocalEinkMode provides !displayBehavior.allowsMotion,
                    LocalImageFilter provides activeColorProfile.toColorFilterOrNull(),
                    LocalColorProfile provides activeColorProfile,
                ) {
                    // Aurora card tiles only in smartphone mode (LCD); E-Ink keeps the default tile.
                    val slotPack = remember(displayMode) {
                        if (displayMode == DisplayMode.SMARTPHONE) {
                            UiSlotPack(tiles = { s, m -> AuroraSeriesTile(s, m) })
                        } else {
                            UiSlotPack()
                        }
                    }
                    KomgaReaderTheme(themeMode = themeMode, slotPack = slotPack, tokenOverride = tokenOverride, externalPack = externalPack) {
                        val nav = rememberNavController()
                        LaunchedEffect(Unit) { syncCoordinator.onAppStart() }
                        // "Go to library" available app-wide (home button in the detail header, among others):
                        // pops up to the graph root so Home is on top again instead of stacking.
                        val onHome: () -> Unit = {
                            nav.navigate("home") {
                                popUpTo(nav.graph.startDestinationId) { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                        CompositionLocalProvider(LocalOnHome provides onHome) {
                            NavHost(navController = nav, startDestination = "home") {
                                composable("home") {
                                    HomeScreen(
                                        onOpenSeries = { seriesId, sourceId -> nav.navigate("series/$seriesId/$sourceId") },
                                        onOpenGroup = { shelfId -> nav.navigate("group/$shelfId") },
                                    )
                                }
                                composable(
                                    route = "series/{seriesId}/{sourceId}",
                                    arguments = listOf(
                                        navArgument("seriesId") { type = NavType.StringType },
                                        navArgument("sourceId") { type = NavType.LongType },
                                    ),
                                ) {
                                    SeriesDetailScreen(
                                        onBack = { nav.popBackStack() },
                                        onOpenBook = { bookId, sourceId, pageCount, format, forceStream, viewerMode, contentType ->
                                            nav.navigateToReader(readerRoute(bookId, sourceId, pageCount, format, forceStream, viewerMode, contentType))
                                        },
                                    )
                                }
                                composable(
                                    route = "group/{shelfId}",
                                    arguments = listOf(navArgument("shelfId") { type = NavType.LongType }),
                                ) { backEntry ->
                                    val shelfId = backEntry.arguments?.getLong("shelfId") ?: return@composable
                                    GroupBrowseRoute(
                                        shelfId = shelfId,
                                        onBack = { nav.popBackStack() },
                                        onOpenSeries = { seriesId, sourceId ->
                                            nav.navigate("series_vm/$seriesId/$shelfId/$sourceId")
                                        },
                                    )
                                }
                                composable(
                                    route = "series_vm/{seriesId}/{shelfId}/{sourceId}",
                                    arguments = listOf(
                                        navArgument("seriesId") { type = NavType.StringType },
                                        navArgument("shelfId") { type = NavType.LongType },
                                        navArgument("sourceId") { type = NavType.LongType },
                                    ),
                                ) {
                                    SeriesDetailScreen(
                                        onBack = { nav.popBackStack() },
                                        onOpenBook = { bookId, sourceId, pageCount, format, forceStream, viewerMode, contentType ->
                                            nav.navigateToReader(readerRoute(bookId, sourceId, pageCount, format, forceStream, viewerMode, contentType))
                                        },
                                    )
                                }
                                composable(
                                    route = "reader/{bookId}/{sourceId}/{pageCount}/{format}/{stream}?contentType={contentType}",
                                    arguments = listOf(
                                        navArgument("bookId") { type = NavType.StringType },
                                        navArgument("sourceId") { type = NavType.LongType },
                                        navArgument("pageCount") { type = NavType.IntType },
                                        navArgument("format") { type = NavType.StringType },
                                        navArgument("stream") { type = NavType.BoolType; defaultValue = false },
                                        // Optional query arg: must be nullable, otherwise the nav graph
                                        // fails to build when no contentType is present (a null defaultValue
                                        // on a non-nullable StringType throws at NavHost creation).
                                        navArgument("contentType") { type = NavType.StringType; nullable = true; defaultValue = null },
                                    ),
                                ) { backStackEntry ->
                                    ReaderRoute(
                                        onAdvanceToBook = { bookId, pageCount, format ->
                                            // Read the composable's OWN back stack entry, not
                                            // nav.currentBackStackEntry: the callback fires asynchronously from
                                            // the advanceToNext collector and can run after the reader
                                            // was already left (e.g. via "Settings") — then
                                            // currentBackStackEntry would already be the new entry.
                                            val entry = backStackEntry
                                            // sourceId is a mandatory path parameter of the reader route — if it's
                                            // missing, that's a bug and must not silently fall back to source 0.
                                            val src = entry.arguments?.getLong("sourceId")
                                                ?: error("no sourceId on reader entry")
                                            // Carry over the current reader's viewer mode + stream flag
                                            // instead of silently falling back to PAGED/false.
                                            val mode = entry.arguments?.getString("viewerMode") ?: "PAGED"
                                            val stream = entry.arguments?.getBoolean("stream") ?: false
                                            val contentType = entry.arguments?.getString("contentType")
                                            nav.navigateToReader(readerRoute(bookId, src, pageCount, format, stream, mode, contentType))
                                        },
                                        onBack = { nav.popBackStack() },
                                        // Go to library: clear the reader stack up to 'home' (inclusive=false),
                                        // so the library is on top again instead of stacking.
                                        onHome = {
                                            nav.navigate("home") {
                                                // Pop to the graph root instead of the "home" string:
                                                // robust in case the reader is ever reached without home underneath
                                                // (deep link/notification) — popUpTo("home") would then be a no-op.
                                                popUpTo(nav.graph.startDestinationId) { inclusive = false }
                                                launchSingleTop = true
                                            }
                                        },
                                        // Settings: push ON TOP of the current reader — the back stack keeps
                                        // the reader underneath, so SettingsRoute.onBack returns exactly there.
                                        onSettings = { nav.navigate("settings") },
                                    )
                                }
                                composable(
                                    route = "reader/{bookId}/{sourceId}/{pageCount}/{format}/{stream}/{viewerMode}?contentType={contentType}",
                                    arguments = listOf(
                                        navArgument("bookId") { type = NavType.StringType },
                                        navArgument("sourceId") { type = NavType.LongType },
                                        navArgument("pageCount") { type = NavType.IntType },
                                        navArgument("format") { type = NavType.StringType },
                                        navArgument("stream") { type = NavType.BoolType; defaultValue = false },
                                        navArgument("viewerMode") { type = NavType.StringType; defaultValue = "PAGED" },
                                        // Optional query arg: must be nullable, otherwise the nav graph
                                        // fails to build when no contentType is present (a null defaultValue
                                        // on a non-nullable StringType throws at NavHost creation).
                                        navArgument("contentType") { type = NavType.StringType; nullable = true; defaultValue = null },
                                    ),
                                ) { backStackEntry ->
                                    ReaderRoute(
                                        onAdvanceToBook = { bookId, pageCount, format ->
                                            // Read the composable's OWN back stack entry, not
                                            // nav.currentBackStackEntry: the callback fires asynchronously from
                                            // the advanceToNext collector and can run after the reader
                                            // was already left (e.g. via "Settings") — then
                                            // currentBackStackEntry would already be the new entry.
                                            val entry = backStackEntry
                                            // sourceId is a mandatory path parameter of the reader route — if it's
                                            // missing, that's a bug and must not silently fall back to source 0.
                                            val src = entry.arguments?.getLong("sourceId")
                                                ?: error("no sourceId on reader entry")
                                            // Carry over the current reader's viewer mode + stream flag
                                            // instead of silently falling back to PAGED/false.
                                            val mode = entry.arguments?.getString("viewerMode") ?: "PAGED"
                                            val stream = entry.arguments?.getBoolean("stream") ?: false
                                            val contentType = entry.arguments?.getString("contentType")
                                            nav.navigateToReader(readerRoute(bookId, src, pageCount, format, stream, mode, contentType))
                                        },
                                        onBack = { nav.popBackStack() },
                                        // Go to library: clear the reader stack up to 'home' (inclusive=false),
                                        // so the library is on top again instead of stacking.
                                        onHome = {
                                            nav.navigate("home") {
                                                // Pop to the graph root instead of the "home" string:
                                                // robust in case the reader is ever reached without home underneath
                                                // (deep link/notification) — popUpTo("home") would then be a no-op.
                                                popUpTo(nav.graph.startDestinationId) { inclusive = false }
                                                launchSingleTop = true
                                            }
                                        },
                                        // Settings: push ON TOP of the current reader — the back stack keeps
                                        // the reader underneath, so SettingsRoute.onBack returns exactly there.
                                        onSettings = { nav.navigate("settings") },
                                    )
                                }
                                // Settings as a full page above the reader (DRY: same SettingsScreen as the
                                // library tab). Pushed above the reader → Back lands in the same reader.
                                composable("settings") {
                                    SettingsRoute(onBack = { nav.popBackStack() })
                                }
                            }

                            // --- Exit confirmation ------------------------------------------------------
                            // At the library root, the system Back gesture would finish the activity. Catch
                            // it and confirm via the shared EinkModal before leaving the app.
                            val currentRoute = nav.currentBackStackEntryAsState().value?.destination?.route
                            var showExit by remember { mutableStateOf(false) }
                            BackHandler(enabled = currentRoute == "home") { showExit = true }
                            if (showExit) {
                                val exitStrings = LocalStrings.current
                                EinkConfirmDialog(
                                    title = exitStrings.exitConfirmTitle,
                                    confirmLabel = exitStrings.exitConfirmLeave,
                                    onConfirm = {
                                        showExit = false
                                        this@MainActivity.finish()
                                    },
                                    dismissLabel = exitStrings.cancel,
                                    onDismiss = { showExit = false },
                                )
                            }

                            // --- External book open (VIEW intent) driver -------------------------------
                            // Captured by captureViewIntent; here we prepare the ephemeral reader route,
                            // navigate, and then honour the configured behaviour (read-only / import /
                            // ask). The prompt is the shared EinkModal.
                            val externalBehavior by settingsViewModel.externalOpenBehavior.collectAsState()
                            var promptTarget by remember { mutableStateOf<ExternalOpenTarget?>(null) }
                            var promptUri by remember { mutableStateOf<Uri?>(null) }
                            val externalScope = rememberCoroutineScope()
                            val externalStrings = LocalStrings.current

                            // Fallback when no folder is configured yet: let the user pick one, then import.
                            // The picked tree becomes both the download and local folder (setBothFolders).
                            val importPicker = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.OpenDocumentTree(),
                            ) { tree: Uri? ->
                                val uri = promptUri
                                if (tree != null && uri != null) {
                                    contentResolver.takePersistableUriPermission(
                                        tree,
                                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                                    )
                                    settingsViewModel.setBothFolders(
                                        tree.lastPathSegment?.substringAfterLast('/') ?: "Folder", tree.toString(),
                                    )
                                    val fileName = promptTarget?.fileName ?: "book"
                                    promptTarget = null
                                    promptUri = null
                                    externalScope.launch {
                                        externalOpener.importToFolder(uri, tree, fileName)
                                        syncCoordinator.onManualReload()
                                    }
                                }
                            }

                            LaunchedEffect(pendingExternalUri.value) {
                                val uri = pendingExternalUri.value ?: return@LaunchedEffect
                                pendingExternalUri.value = null
                                val target = externalOpener.prepareEphemeral(uri)
                                if (target == null) return@LaunchedEffect // unsupported file: silently ignore
                                nav.navigate(target.route)
                                when (runCatching { ExternalOpenBehavior.valueOf(externalBehavior) }
                                    .getOrDefault(ExternalOpenBehavior.ASK)) {
                                    ExternalOpenBehavior.READ_ONLY -> {}
                                    ExternalOpenBehavior.IMPORT -> {
                                        val folder = externalOpener.configuredFolder()
                                        if (folder != null) {
                                            externalOpener.importToFolder(uri, folder, target.fileName)
                                            syncCoordinator.onManualReload()
                                        } else {
                                            promptUri = uri
                                            promptTarget = target
                                        }
                                    }
                                    ExternalOpenBehavior.ASK -> {
                                        promptUri = uri
                                        promptTarget = target
                                    }
                                }
                            }

                            promptTarget?.let { target ->
                                var rememberChoice by remember(target) { mutableStateOf(false) }
                                EinkModal(
                                    title = externalStrings.externalOpenTitle,
                                    onDismiss = {
                                        if (rememberChoice) {
                                            settingsViewModel.setExternalOpenBehavior(ExternalOpenBehavior.READ_ONLY.name)
                                        }
                                        promptTarget = null
                                        promptUri = null
                                    },
                                    onConfirm = {
                                        if (rememberChoice) {
                                            settingsViewModel.setExternalOpenBehavior(ExternalOpenBehavior.IMPORT.name)
                                        }
                                        val uri = promptUri
                                        val fileName = target.fileName
                                        promptTarget = null
                                        if (uri != null) externalScope.launch {
                                            val folder = externalOpener.configuredFolder()
                                            if (folder != null) {
                                                externalOpener.importToFolder(uri, folder, fileName)
                                                syncCoordinator.onManualReload()
                                                promptUri = null
                                            } else {
                                                // No folder yet: keep promptUri for the picker callback.
                                                importPicker.launch(null)
                                            }
                                        }
                                    },
                                    confirmLabel = externalStrings.externalOpenImport,
                                    dismissLabel = externalStrings.externalOpenReadOnly,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                                        Text(externalStrings.externalOpenRemember)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
