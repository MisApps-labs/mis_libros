// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ferlagod
// Mis Libros — https://github.com/MisApps-labs/mis_libros

package com.ferlagod.mislibros.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.mislibros.BuildConfig
import com.ferlagod.mislibros.R
import com.ferlagod.mislibros.data.export.AutoBackup
import com.ferlagod.mislibros.data.local.entity.GenreEntity
import com.ferlagod.mislibros.data.local.pref.AppSettingsState
import com.ferlagod.mislibros.data.local.pref.ThemeMode
import com.ferlagod.mislibros.data.metadata.BulkEnricher
import com.ferlagod.mislibros.data.metadata.GoogleBooksSource
import com.ferlagod.mislibros.data.sync.SyncState
import com.ferlagod.mislibros.ui.components.AppTopBar
import com.ferlagod.mislibros.ui.components.BackButton
import com.ferlagod.mislibros.ui.components.BookRow
import com.ferlagod.mislibros.ui.components.ConfirmDialog
import com.ferlagod.mislibros.ui.components.EmptyState
import com.ferlagod.mislibros.ui.components.SectionCard
import com.ferlagod.mislibros.ui.components.SectionTitle
import com.ferlagod.mislibros.ui.viewmodel.AccountViewModel
import com.ferlagod.mislibros.ui.viewmodel.LibraryViewModel
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: LibraryViewModel, account: AccountViewModel, onAccount: () -> Unit, onImport: () -> Unit, onGenres: () -> Unit, onTrash: () -> Unit, onDuplicates: () -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val credentials by account.credentials.collectAsStateWithLifecycle()
    val sync by viewModel.syncState.collectAsStateWithLifecycle()
    val trash by viewModel.trash.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val bulk by viewModel.bulk.collectAsStateWithLifecycle()
    val backingUp by viewModel.backingUp.collectAsStateWithLifecycle()
    var editHost by rememberSaveable { mutableStateOf(false) }
    var askRestore by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val store = viewModel.settingsStore
    val date = remember { LocalDate.now().toString() }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(viewModel::exportZip) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(viewModel::exportCsv) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::restoreZip) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(viewModel::setBackupFolder) }

    Scaffold(topBar = { AppTopBar(title = { Text(stringResource(R.string.ajustes)) }) }, contentWindowInsets = WindowInsets(0)) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            SectionTitle(stringResource(R.string.sincronizacion))
            SectionCard {
                SettingRow(stringResource(R.string.nextcloud_o_webdav), credentials?.let { stringResource(R.string.en, it.username, it.serverUrl.substringAfter("://").substringBefore('/')) } ?: stringResource(R.string.sin_conectar_tus_libros_estan), onAccount)
                if (credentials != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    SettingRow(stringResource(R.string.sincronizar_ahora), syncText(sync, account.lastSync()), viewModel::syncNow)
                    SwitchRow(stringResource(R.string.objetivos_anuales), stringResource(R.string.guardarlos_tambien_en_la_carpeta), settings.syncGoals, store::setSyncGoals)
                }
            }
            SectionTitle(stringResource(R.string.tus_datos))
            SectionCard {
                SettingRow(stringResource(R.string.importar_excel_o_csv), null, onImport)
                SettingRow(stringResource(R.string.exportar_lista_csv), stringResource(R.string.se_abre_con_excel_o), { csv.launch("Libros leídos $date.csv") })
                SettingRow(stringResource(R.string.guardar_copia_completa_zip), stringResource(R.string.libros_notas_y_portadas), { zip.launch("mislibros-$date.zip") })
                SwitchRow(stringResource(R.string.copia_automatica), stringResource(R.string.cada_24_horas_se_guardan, AutoBackup.MAX_COPIES), settings.backupFolder != null, { on -> if (on) folder.launch(null) else viewModel.stopAutoBackup() })
                if (settings.backupFolder != null) SettingRow(stringResource(R.string.carpeta_de_las_copias), backupText(settings), { folder.launch(settings.backupFolder?.toUri()) })
                if (settings.backupFolder != null) {
                    SettingRow(stringResource(R.string.hacer_copia_ahora), if (backingUp) stringResource(R.string.guardando_la_copia) else null, if (backingUp) null else viewModel::backupNow)
                    if (backingUp) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }
                SettingRow(stringResource(R.string.restaurar_una_copia), stringResource(R.string.anade_lo_que_falte_sin), { restore.launch(arrayOf("application/zip", "application/octet-stream")) })
                if (viewModel.hasSafetyCopy()) SettingRow(stringResource(R.string.restaurar_la_copia_previa_a), stringResource(R.string.la_que_se_guardo_sola), { askRestore = true })
                SettingRow(stringResource(R.string.generos), null, onGenres)
                SettingRow(stringResource(R.string.buscar_duplicados), stringResource(R.string.encuentra_libros_repetidos_y_los), onDuplicates)
                SettingRow(stringResource(R.string.papelera), if (trash.isEmpty()) stringResource(R.string.vacia) else pluralStringResource(R.plurals.libros, trash.size, trash.size), onTrash)
            }
            SectionTitle(stringResource(R.string.portadas_y_datos))
            SectionCard {
                val pending = books.orEmpty().count { BulkEnricher.needsData(it, settings.completeDetails) }
                val b = bulk
                if (b != null) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.buscando_de, (b.done + 1).coerceAtMost(b.total), b.total, b.title), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    LinearProgressIndicator({ if (b.total == 0) 0f else b.done.toFloat() / b.total }, Modifier.fillMaxWidth())
                    TextButton(viewModel::cancelBulk) { Text(stringResource(R.string.parar)) }
                } else SettingRow(
                    stringResource(R.string.completar_libros_en_internet),
                    if (!settings.anyCatalog) stringResource(R.string.activa_al_menos_un_catalogo) else if (books.isNullOrEmpty()) stringResource(R.string.cuando_tengas_libros_aqui_podras) else if (pending == 0) stringResource(R.string.todos_tienen_portada_y_sinopsis) else pluralStringResource(R.plurals.a_libros_les_falta_portada, pending, pending),
                    if (pending == 0 || !settings.anyCatalog) null else viewModel::startBulk
                )
                SwitchRow(stringResource(R.string.buscar_tambien_paginas_y_editorial), stringResource(R.string.y_el_idioma_pueden_ser_de), settings.completeDetails, store::setCompleteDetails)
                SwitchRow("BookWyrm", settings.bookWyrmHost, settings.useBookWyrm, store::setBookWyrm) { editHost = true }
                SwitchRow("Open Library", "openlibrary.org", settings.useOpenLibrary, store::setOpenLibrary)
                SwitchRow("Inventaire", "inventaire.io", settings.useInventaire, store::setInventaire)
                if (GoogleBooksSource.available) SwitchRow("Google Books", "books.google.com", settings.useGoogleBooks, store::setGoogleBooks)
                SwitchRow("Apple Books", "books.apple.com", settings.useAppleBooks, store::setAppleBooks)
            }
            SectionTitle(stringResource(R.string.aspecto))
            SectionCard {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp)) {
                    listOf(ThemeMode.SYSTEM to stringResource(R.string.sistema), ThemeMode.LIGHT to stringResource(R.string.claro), ThemeMode.DARK to stringResource(R.string.oscuro)).forEachIndexed { i, (mode, label) ->
                        SegmentedButton(settings.themeMode == mode, { store.setTheme(mode) }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                    }
                }
                SwitchRow(stringResource(R.string.negro_puro), stringResource(R.string.en_modo_oscuro_gasta_menos), settings.amoled, store::setAmoled)
            }
            SectionTitle(stringResource(R.string.acerca_de))
            SectionCard {
                SettingRow("Mis Libros ${BuildConfig.VERSION_NAME}", stringResource(R.string.software_libre_con_licencia_gplv3), { runCatching { uri.openUri("https://github.com/MisApps-labs/mis_libros") } })
                viewModel.mirrorPath?.let { SettingRow(stringResource(R.string.copia_legible_en_el_movil), it, null) }
            }
        }
    }
    if (editHost) TextDialog(stringResource(R.string.servidor_de_bookwyrm), settings.bookWyrmHost, { editHost = false }) { if (!store.setBookWyrmHost(it)) viewModel.notifyInvalidHost() }
    if (askRestore) ConfirmDialog(stringResource(R.string.restaurar_la_copia), stringResource(R.string.se_recuperan_los_libros_que), stringResource(R.string.restaurar), viewModel::restoreSafetyCopy) { askRestore = false }
}

@Composable
internal fun syncText(state: SyncState, lastSync: Long?): String = when (state) {
    is SyncState.Syncing -> androidx.compose.ui.res.stringResource(state.stage.labelRes)
    is SyncState.Error -> state.message
    is SyncState.Success -> listOfNotNull(
        stringResource(R.string.ultima_vez, formatTime(state.timestamp)),
        if (state.warnings > 0) pluralStringResource(R.plurals.ficheros_del_servidor_no_se, state.warnings, state.warnings) else null,
        if (state.protectedBooks > 0) pluralStringResource(R.plurals.el_servidor_queria_quitar_libros, state.protectedBooks, state.protectedBooks) else null
    ).joinToString("\n")
    SyncState.Idle -> if (lastSync == null) stringResource(R.string.aun_no_se_ha_sincronizado) else stringResource(R.string.ultima_vez, formatTime(lastSync))
}

@Composable
private fun backupText(settings: AppSettingsState): String = listOfNotNull(
    settings.backupFolderName.ifBlank { null },
    settings.lastBackup?.let { stringResource(R.string.ultima_copia, formatTime(it)) },
    if (settings.backupFailed) stringResource(R.string.la_ultima_copia_ha_fallado) else if (settings.lastBackup == null) stringResource(R.string.aun_no_hay_ninguna_copia) else null
).joinToString("\n")

private fun formatTime(t: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

@Composable
internal fun SettingRow(title: String, detail: String?, onClick: (() -> Unit)?) = Column(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 56.dp).padding(16.dp, 10.dp), Arrangement.Center
) {
    Text(title, style = MaterialTheme.typography.bodyLarge)
    if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit, onEdit: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (onEdit != null) IconButton(onEdit) { Icon(Icons.Rounded.Edit, stringResource(R.string.cambiar_servidor), Modifier.size(20.dp)) }
    Switch(checked, null, Modifier.padding(start = 8.dp))
}

/** Conectar, probar o quitar la cuenta de Nextcloud. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(account: AccountViewModel, viewModel: LibraryViewModel, onBack: () -> Unit) {
    val credentials by account.credentials.collectAsStateWithLifecycle()
    val login by account.loginFlow.collectAsStateWithLifecycle()
    val diagnostics by account.diagnostics.collectAsStateWithLifecycle()
    val certs by account.trustedCerts.collectAsStateWithLifecycle()
    val sync by viewModel.syncState.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    var askDisconnect by remember { mutableStateOf(false) }
    val actions = remember(account) {
        AccountActions(
            startLogin = { url -> account.startLogin(url) { runCatching { uri.openUri(it) } } }, cancelLogin = account::cancelLogin,
            test = account::testConnection, dismissDiagnostics = account::dismissDiagnostics,
            trustCertificate = account::trustCertificate, importCertificate = account::importCertificate,
            removeCertificate = account::removeCertificate, submit = account::connect
        )
    }
    Scaffold(topBar = { AppTopBar(title = { Text(stringResource(R.string.nextcloud)) }, navigationIcon = { BackButton(onBack) }) }, contentWindowInsets = WindowInsets(0)) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).imePadding().navigationBarsPadding().padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val c = credentials
            if (c != null) SectionCard {
                SettingRow(c.username, c.serverUrl, null)
                SettingRow(stringResource(R.string.sincronizar_ahora), syncText(sync, account.lastSync()), viewModel::syncNow)
                TextButton({ askDisconnect = true }, Modifier.padding(horizontal = 4.dp)) { Text(stringResource(R.string.desconectar), color = MaterialTheme.colorScheme.error) }
            } else Text(stringResource(R.string.tus_libros_se_guardan_en), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionCard { Box(Modifier.padding(16.dp)) {
                androidx.compose.runtime.key(c) { AccountForm(c, login, diagnostics, certs, if (c == null) stringResource(R.string.conectar) else stringResource(R.string.guardar_cambios), actions, onBack) }
            } }
        }
    }
    if (askDisconnect) ConfirmDialog(stringResource(R.string.desconectar_la_cuenta), stringResource(R.string.los_libros_se_quedan_en), stringResource(R.string.desconectar), account::disconnect) { askDisconnect = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenresScreen(viewModel: LibraryViewModel, onBack: () -> Unit) {
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) } // id del género
    var deleting by remember { mutableStateOf<GenreEntity?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = { AppTopBar(title = { Text(stringResource(R.string.generos)) }, navigationIcon = { BackButton(onBack) }, actions = { IconButton({ adding = true }) { Icon(Icons.Rounded.Add, stringResource(R.string.nuevo_genero_2)) } }) },
        contentWindowInsets = WindowInsets(0)
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).navigationBarsPadding()) {
            SectionCard {
                genres.forEach { g ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SettingRow(g.name, pluralStringResource(R.plurals.libros, books.orEmpty().count { it.genre == g.name }, books.orEmpty().count { it.genre == g.name })) { editing = g.id } }
                        IconButton({ deleting = g }) { Icon(Icons.Rounded.Delete, stringResource(R.string.borrar, g.name)) }
                    }
                }
            }
        }
    }
    if (adding) TextDialog(stringResource(R.string.nuevo_genero_2), "", { adding = false }, onAccept = viewModel::addGenre)
    genres.firstOrNull { it.id == editing }?.let { g -> TextDialog(stringResource(R.string.cambiar_nombre), g.name, { editing = null }) { viewModel.renameGenre(g, it) } }
    deleting?.let { g -> ConfirmDialog(stringResource(R.string.borrar_2, g.name), stringResource(R.string.los_libros_que_ya_lo), stringResource(R.string.borrar_3), { viewModel.deleteGenre(g) }) { deleting = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(viewModel: LibraryViewModel, onBack: () -> Unit) {
    val trash by viewModel.trash.collectAsStateWithLifecycle()
    var ask by remember { mutableStateOf(false) }
    Scaffold(
        topBar = { AppTopBar(title = { Text(stringResource(R.string.papelera)) }, navigationIcon = { BackButton(onBack) }, actions = { if (trash.isNotEmpty()) TextButton({ ask = true }) { Text(stringResource(R.string.vaciar)) } }) },
        contentWindowInsets = WindowInsets(0)
    ) { padding ->
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (trash.isEmpty()) item { EmptyState(Icons.Rounded.Delete, stringResource(R.string.la_papelera_esta_vacia), Modifier.padding(top = 48.dp)) }
            items(trash, key = { it.id }) { b -> BookRow(b, { viewModel.restore(listOf(b.id)) }) { IconButton({ viewModel.restore(listOf(b.id)) }) { Icon(Icons.Rounded.Restore, stringResource(R.string.recuperar)) } } }
        }
    }
    if (ask) ConfirmDialog(stringResource(R.string.vaciar_la_papelera), stringResource(R.string.estos_libros_se_borraran_para), stringResource(R.string.vaciar), viewModel::emptyTrash) { ask = false }
}
