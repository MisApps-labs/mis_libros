// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ferlagod.mislibros.data.local.entity.BookEntity
import com.ferlagod.mislibros.data.local.model.names
import com.ferlagod.mislibros.data.local.pref.ThemeMode
import com.ferlagod.mislibros.data.metadata.GoogleBooksSource
import com.ferlagod.mislibros.ui.components.ProvideCovers
import com.ferlagod.mislibros.ui.screen.AccountScreen
import com.ferlagod.mislibros.ui.screen.BatchScreen
import com.ferlagod.mislibros.ui.screen.BookScreen
import com.ferlagod.mislibros.ui.screen.DuplicatesScreen
import com.ferlagod.mislibros.ui.screen.EditorScreen
import com.ferlagod.mislibros.ui.screen.GenresScreen
import com.ferlagod.mislibros.ui.screen.ImportScreen
import com.ferlagod.mislibros.ui.screen.ReadScreen
import com.ferlagod.mislibros.ui.screen.SearchScreen
import com.ferlagod.mislibros.ui.screen.SeriesScreen
import com.ferlagod.mislibros.ui.screen.SettingsScreen
import com.ferlagod.mislibros.ui.screen.StatsScreen
import com.ferlagod.mislibros.ui.screen.TrashScreen
import com.ferlagod.mislibros.ui.screen.WishlistScreen
import com.ferlagod.mislibros.ui.theme.MisLibrosTheme
import com.ferlagod.mislibros.ui.viewmodel.AccountViewModel
import com.ferlagod.mislibros.ui.viewmodel.BatchViewModel
import com.ferlagod.mislibros.ui.viewmodel.ImportViewModel
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import com.ferlagod.mislibros.ui.viewmodel.SearchViewModel
import com.ferlagod.mislibros.ui.viewmodel.UiEvent
import com.ferlagod.mislibros.ui.widget.ReadingWidget
import com.ferlagod.mislibros.util.WebLinks
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {

    private val library: LibraryViewModel by viewModels()
    private val account: AccountViewModel by viewModels()
    private val search: SearchViewModel by viewModels()
    private val importer: ImportViewModel by viewModels()
    private val batch: BatchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        GoogleBooksSource.identify(this)
        if (savedInstanceState == null) receive(intent)
        setContent {
            val settings by library.settings.collectAsStateWithLifecycle()
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            MisLibrosTheme(darkTheme = dark, amoled = settings.amoled) {
                ProvideCovers(library.covers) { AppNavigation(library, account, search, importer, batch) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun onStart() {
        super.onStart()
        library.syncNow() // trae lo que hayas cambiado en otro dispositivo
    }

    override fun onStop() {
        super.onStop()
        library.onAppHidden()
    }

    /** Lo que llega de otras apps: hojas de cálculo (abiertas o compartidas) o el enlace de un libro. */
    private fun receive(intent: Intent?) {
        intent?.getStringExtra(ReadingWidget.EXTRA_BOOK)?.let { id ->
            library.requestOpen(LibraryViewModel.OpenRequest(id, intent.getBooleanExtra(ReadingWidget.EXTRA_PROGRESS, false)))
            intent.removeExtra(ReadingWidget.EXTRA_BOOK)
            return
        }
        val files = when (intent?.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }.filter { it.scheme == "content" } // nunca file://: otra app podría señalar ficheros privados de esta
        if (files.isEmpty()) receiveShared(intent) else {
            importer.openFromOutside(files)
            intent?.action = null
        }
    }

    /** Un enlace compartido desde el navegador pasa a ser un libro por leer, a falta de confirmarlo. */
    private fun receiveShared(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().take(4000)
        val url = WebLinks.first(text).orEmpty()
        val rest = text.replace(url, "").trim()
        val title = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()?.take(300).orEmpty().ifEmpty { rest.lineSequence().first().take(300) }
        library.setDraft(newBook(isRead = false).copy(title = title, sourceUrl = url, notes = rest.takeIf { it != title }.orEmpty()))
        intent.action = null
    }
}

private fun newBook(isRead: Boolean): BookEntity {
    val today = LocalDate.now()
    return BookEntity(
        id = UUID.randomUUID().toString(), title = "", isRead = isRead,
        readYear = today.year.takeIf { isRead }, readMonth = today.monthValue.takeIf { isRead }
    )
}

private object Routes {
    const val READ = "read"
    const val WISHLIST = "wishlist"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val BOOK = "book/{id}?progress={progress}"
    const val SERIES = "series"
    const val DUPLICATES = "duplicates"
    const val BATCH = "batch"
    const val EDIT = "edit/{id}"
    const val DRAFT = "draft"
    const val SEARCH = "search/{scan}/{read}"
    const val COMPLETE = "complete/{id}"
    const val IMPORT = "import"
    const val ACCOUNT = "account"
    const val GENRES = "genres"
    const val TRASH = "trash"
}

private class Tab(val route: String, val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppNavigation(library: LibraryViewModel, account: AccountViewModel, search: SearchViewModel, importer: ImportViewModel, batch: BatchViewModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var showAdd by rememberSaveable { mutableStateOf(false) }
    val draft by library.draft.collectAsStateWithLifecycle()

    val tabs = listOf(
        Tab(Routes.READ, stringResource(R.string.leidos), Icons.AutoMirrored.Rounded.MenuBook),
        Tab(Routes.WISHLIST, stringResource(R.string.por_leer), Icons.Rounded.Bookmark),
        Tab(Routes.STATS, stringResource(R.string.estadisticas), Icons.Rounded.BarChart),
        Tab(Routes.SETTINGS, stringResource(R.string.ajustes), Icons.Rounded.Settings)
    )

    LaunchedEffect(Unit) {
        library.events.collect { event ->
            snackbar.currentSnackbarData?.dismiss()
            when (event) {
                is UiEvent.Message -> snackbar.showSnackbar(event.text, withDismissAction = true)
                is UiEvent.Trashed -> {
                    val result = snackbar.showSnackbar(event.text, resources.getString(R.string.deshacer), duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) library.restore(event.ids)
                }
            }
        }
    }
    LaunchedEffect(Unit) { account.messages.collect { snackbar.showSnackbar(it) } }

    // Hay una ficha preparada (de la búsqueda, compartida o una relectura): se abre el editor.
    LaunchedEffect(draft?.id) { if (draft != null && route != Routes.DRAFT) nav.navigate(Routes.DRAFT) { launchSingleTop = true } }

    val filesArrived by importer.fromOutside.collectAsStateWithLifecycle()
    LaunchedEffect(filesArrived) {
        if (filesArrived) {
            importer.outsideHandled()
            nav.navigate(Routes.IMPORT) { launchSingleTop = true }
        }
    }

    // Se ha tocado el widget.
    val toOpen by library.openRequest.collectAsStateWithLifecycle()
    LaunchedEffect(toOpen) {
        toOpen?.let {
            library.requestOpen(null)
            nav.navigate("book/${Uri.encode(it.bookId)}?progress=${it.progress}") {
                launchSingleTop = true
                // Si ya se estaba viendo una ficha, se cambia por esta. Solo si está encima de todo: debajo
                // de un editor abierto no se toca, porque se perdería lo escrito.
                if (nav.currentDestination?.route == Routes.BOOK) popUpTo(Routes.BOOK) { inclusive = true }
            }
        }
    }

    fun startSearch(scan: Boolean) { search.clear(); nav.navigate("search/$scan/${route != Routes.WISHLIST}") }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (route == Routes.READ || route == Routes.WISHLIST) FloatingActionButton({ showAdd = true }, containerColor = MaterialTheme.colorScheme.primary) { Icon(Icons.Rounded.Add, stringResource(R.string.anadir_un_libro)) }
        },
        bottomBar = {
            // Con la letra muy grande los nombres no caben en un cuarto de pantalla: aquí se limita.
            val density = LocalDensity.current
            if (tabs.any { it.route == route }) CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.2f))) { NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(selected = route == tab.route, onClick = { nav.openTab(tab.route) }, icon = { Icon(tab.icon, null) }, label = { Text(tab.label, maxLines = 1) })
                }
            } }
        }
    ) { padding ->
        NavHost(
            nav, startDestination = Routes.READ,
            // En horizontal se deja libre el hueco de la cámara.
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        ) {
            val openBook = { id: String -> nav.navigate("book/$id") }
            composable(Routes.READ) { ReadScreen(library, openBook, { nav.navigate(Routes.IMPORT) }, { showAdd = true }, { nav.navigate(Routes.SERIES) }, { nav.navigate(Routes.ACCOUNT) }) }
            composable(Routes.WISHLIST) { WishlistScreen(library, openBook, { startSearch(false) }, { nav.navigate(Routes.ACCOUNT) }) }
            composable(Routes.STATS) { StatsScreen(library, openBook, { nav.navigate(Routes.SERIES) }) { filter -> library.updateFilter { filter }; nav.openTab(Routes.READ) } }
            composable(Routes.SETTINGS) { SettingsScreen(library, account, { nav.navigate(Routes.ACCOUNT) }, { nav.navigate(Routes.IMPORT) }, { nav.navigate(Routes.GENRES) }, { nav.navigate(Routes.TRASH) }, { nav.navigate(Routes.DUPLICATES) }) }
            composable(Routes.SERIES) { SeriesScreen(library, openBook) { nav.popBackStack() } }
            composable(Routes.DUPLICATES) { DuplicatesScreen(library, openBook) { nav.popBackStack() } }
            composable(Routes.BATCH) { BatchScreen(batch, library, { nav.popBackStack() }) { nav.popBackStack(Routes.READ, inclusive = false) } }

            composable(Routes.BOOK, listOf(navArgument("progress") { type = NavType.BoolType; defaultValue = false })) { e ->
                BookScreen(
                    library, e.arguments?.getString("id").orEmpty(), e.arguments?.getBoolean("progress") == true, onBack = { nav.popBackStack(Routes.BOOK, inclusive = true) }, onEdit = { nav.navigate("edit/$it") },
                    onComplete = { b -> search.clear(); search.search((b.title + " " + b.authors.take(1).names()).trim()); nav.navigate("complete/${b.id}") },
                    onReread = { b ->
                        val fresh = newBook(isRead = true)
                        library.setDraft(b.copy(id = fresh.id, readYear = fresh.readYear, readMonth = fresh.readMonth, readDay = null, rating = null, notes = "", importedFrom = "", conflictNote = "", quotes = emptyList(), startedAt = null, createdAt = fresh.createdAt, remoteEtag = null))
                    },
                    onFilter = { filter ->
                        library.updateFilter { filter }
                        // Con openTab se guardaría esta ficha como «por donde ibas» y volvería a salir encima.
                        nav.popBackStack(Routes.READ, inclusive = false)
                    }
                )
            }
            composable(Routes.EDIT) { e ->
                LoadBook(library, e.arguments?.getString("id").orEmpty()) { EditorScreen(library, it, isNew = false, onClose = { nav.popBackStack() }, onSaved = { nav.popBackStack() }) }
            }
            composable(Routes.DRAFT) {
                // Se recuerda el último borrador: al terminar se vacía y la pantalla aún se está cerrando.
                var shown by rememberSaveable { mutableStateOf(draft?.id ?: UUID.randomUUID().toString()) }
                LaunchedEffect(draft?.id) { draft?.let { shown = it.id } }
                // Si llega otro (compartes un segundo enlace), key() empieza el editor de cero con él.
                key(shown) {
                    val initial = remember { library.draft.value ?: newBook(isRead = true).copy(id = shown) }
                    EditorScreen(library, initial, isNew = true, onClose = { library.setDraft(null); nav.popBackStack() }) { saved ->
                        library.setDraft(null)
                        nav.popBackStack(Routes.READ, inclusive = false)
                        if (saved.isWishlist) nav.openTab(Routes.WISHLIST)
                    }
                }
            }
            composable(Routes.SEARCH) { e ->
                SearchScreen(search, library, null, e.arguments?.getString("scan") == "true", onBack = { nav.popBackStack() }, onManual = { library.setDraft(newBook(isRead = e.arguments?.getString("read") != "false").copy(title = search.query.value.takeIf { q -> q.any { it.isLetter() } }.orEmpty())) }, onBatch = { nav.navigate(Routes.BATCH) }, onChosen = library::setDraft)
            }
            composable(Routes.COMPLETE) { e ->
                LoadBook(library, e.arguments?.getString("id").orEmpty()) { book ->
                    SearchScreen(search, library, book, false, onBack = { nav.popBackStack() }, onManual = { nav.popBackStack(); nav.navigate("edit/${book.id}") }, onBatch = {}) { filled ->
                        library.save(filled, resources.getString(R.string.ficha_completada))
                        nav.popBackStack()
                    }
                }
            }
            composable(Routes.IMPORT) { ImportScreen(importer, library, { importer.clear(); nav.popBackStack() }) { nav.popBackStack(Routes.READ, inclusive = false) } }
            composable(Routes.ACCOUNT) { AccountScreen(account, library) { nav.popBackStack() } }
            composable(Routes.GENRES) { GenresScreen(library) { nav.popBackStack() } }
            composable(Routes.TRASH) { TrashScreen(library) { nav.popBackStack() } }
        }
    }

    if (showAdd) ModalBottomSheet({ showAdd = false }) {
        Column(Modifier.padding(bottom = 24.dp)) {
            AddOption(Icons.Rounded.Search, stringResource(R.string.buscar_en_internet), stringResource(R.string.por_titulo_autor_o_isbn)) { showAdd = false; startSearch(false) }
            AddOption(Icons.Rounded.QrCodeScanner, stringResource(R.string.escanear_el_codigo_de_barras), stringResource(R.string.el_de_la_contraportada)) { showAdd = false; startSearch(true) }
            AddOption(Icons.Rounded.LibraryAdd, stringResource(R.string.escanear_una_estanteria), stringResource(R.string.varios_libros_seguidos)) { showAdd = false; nav.navigate(Routes.BATCH) }
            AddOption(Icons.Rounded.Edit, stringResource(R.string.escribirlo_a_mano), stringResource(R.string.no_necesita_conexion)) { showAdd = false; library.setDraft(newBook(isRead = route != Routes.WISHLIST)) }
            AddOption(Icons.Rounded.UploadFile, stringResource(R.string.importar_una_lista), stringResource(R.string.excel_csv_goodreads_o_bookwyrm)) { showAdd = false; nav.navigate(Routes.IMPORT) }
        }
    }
}

/** Cambia de pestaña conservando por dónde ibas en cada una. */
private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(Routes.READ) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun AddOption(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) = androidx.compose.material3.Surface(onClick, color = Color.Transparent) {
    ListItem(headlineContent = { Text(title) }, supportingContent = { Text(detail) }, leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }, colors = ListItemDefaults.colors(containerColor = Color.Transparent))
}

/** Lee el libro una vez y, cuando lo tiene, muestra [content]. */
@Composable
private fun LoadBook(library: LibraryViewModel, id: String, content: @Composable (BookEntity) -> Unit) {
    var book by remember(id) { mutableStateOf<BookEntity?>(null) }
    LaunchedEffect(id) { book = library.getBook(id) }
    book?.let { content(it) }
}
