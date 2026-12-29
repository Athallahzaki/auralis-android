package me.auralis.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.auralis.client.App
import me.auralis.client.Item
import me.auralis.client.MainViewModel
import me.auralis.client.Section

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: MainViewModel,
    onOpen: (Item) -> Unit,
    onSearch: () -> Unit,
    onRelogin: () -> Unit
) {
    val app = LocalContext.current.applicationContext as App
    val state by vm.home.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    LaunchedEffect(mode) { if (state.data == null) vm.loadHome() }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Home") },
            actions = {
                IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Search") }
            }
        )
        ModeChips(mode, vm::setMode)
        PullToRefreshBox(
            isRefreshing = state.loading && state.data != null,
            onRefresh = vm::loadHome,
            modifier = Modifier.fillMaxSize()
        ) {
            StateView(state, onRetry = vm::loadHome, onRelogin = onRelogin) { sections ->
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(sections, key = { idx, sec -> "${idx}_${sec.title}" }) { secIdx, sec ->
                        Text(
                            sec.title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                        )
                        LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) {
                            itemsIndexed(sec.items, key = { i, item -> "${secIdx}_${i}_${item.id}" }) { _, item ->
                                ItemCard(item) {
                                    if (item.type == "song") app.player.playRadio(item)
                                    else onOpen(item)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchInputScreen(
    vm: MainViewModel,
    initialQuery: String = "",
    onBack: () -> Unit,
    onSubmit: (String) -> Unit
) {
    val history by vm.searchHistory.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        if (query.isNotBlank()) vm.fetchSuggestions(query)
    }

    fun submit(q: String) {
        val trimmed = q.trim()
        if (trimmed.isNotEmpty()) {
            vm.clearSuggestions()
            onSubmit(trimmed)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.clearSuggestions(); onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
            }
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    vm.fetchSuggestions(it)
                },
                placeholder = { Text("Search songs, podcasts, artists…") },
                singleLine = true,
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = ""; vm.clearSuggestions() }) {
                            Icon(Icons.Default.Close, "Clear")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(query) }),
                modifier = Modifier.weight(1f).focusRequester(focusRequester)
            )
        }

        if (query.isBlank()) {
            if (history.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Recent searches",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = vm::clearSearchHistory) { Text("Clear all") }
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(history, key = { it }) { term ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { submit(term) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(14.dp))
                            Text(term, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { vm.removeSearchHistory(term) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Close, "Remove", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(suggestions, key = { it }) { sug ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { submit(sug) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(14.dp))
                        Text(sug, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private enum class DurationFilter(val label: String) {
    ALL("Any duration"),
    SHORT("< 5m"),
    MEDIUM("5–20m"),
    LONG("> 20m"),
    CUSTOM("Custom")
}

private fun filterSections(
    sections: List<Section>,
    durFilter: DurationFilter,
    customMinSec: Int,
    customMaxSec: Int
): List<Section> {
    if (durFilter == DurationFilter.ALL) return sections
    return sections.mapNotNull { sec ->
        val filtered = sec.items.filter { item ->
            if (item.type != "song" || item.duration <= 0) true
            else when (durFilter) {
                DurationFilter.ALL -> true
                DurationFilter.SHORT -> item.duration < 5 * 60
                DurationFilter.MEDIUM -> item.duration in (5 * 60)..(20 * 60)
                DurationFilter.LONG -> item.duration > 20 * 60
                DurationFilter.CUSTOM -> {
                    val minOk = customMinSec <= 0 || item.duration >= customMinSec
                    val maxOk = customMaxSec <= 0 || item.duration <= customMaxSec
                    minOk && maxOk
                }
            }
        }
        if (filtered.isEmpty()) null else sec.copy(items = filtered)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchResultsScreen(
    vm: MainViewModel,
    query: String,
    onBack: () -> Unit,
    onEditQuery: (String) -> Unit,
    onOpen: (Item) -> Unit,
    onRelogin: () -> Unit
) {
    val state by vm.search.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    var songsOnly by rememberSaveable(mode) { mutableStateOf(mode == "music") }
    var durFilter by rememberSaveable { mutableStateOf(DurationFilter.ALL) }
    var customMinMin by rememberSaveable { mutableStateOf(0) }
    var customMaxMin by rememberSaveable { mutableStateOf(0) }
    var showCustomDialog by remember { mutableStateOf(false) }

    LaunchedEffect(query, mode, songsOnly) {
        if (query.isNotBlank()) vm.search(query, songsOnly)
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    query,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable { onEditQuery(query) }
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            },
            actions = {
                IconButton(onClick = { onEditQuery(query) }) { Icon(Icons.Default.Search, "Edit search") }
            }
        )
        ModeChips(mode) { m -> vm.setMode(m) }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = songsOnly,
                onClick = { songsOnly = !songsOnly },
                label = { Text(if (mode == "music") "Songs only" else "Videos only") }
            )
            DurationFilter.entries.forEach { df ->
                val label = if (df == DurationFilter.CUSTOM && durFilter == DurationFilter.CUSTOM && (customMinMin > 0 || customMaxMin > 0)) {
                    val minStr = if (customMinMin > 0) "${customMinMin}m" else "0m"
                    val maxStr = if (customMaxMin > 0) "${customMaxMin}m" else "∞"
                    "$minStr–$maxStr"
                } else df.label
                FilterChip(
                    selected = durFilter == df,
                    onClick = {
                        if (df == DurationFilter.CUSTOM) showCustomDialog = true
                        else durFilter = df
                    },
                    leadingIcon = if (df == DurationFilter.CUSTOM) {
                        { Icon(Icons.Default.Tune, null, Modifier.size(16.dp)) }
                    } else null,
                    label = { Text(label) }
                )
            }
        }
        StateView(state, onRetry = { vm.search(query, songsOnly) }, onRelogin = onRelogin) { sections ->
            val filtered = filterSections(sections, durFilter, customMinMin * 60, customMaxMin * 60)
            if (filtered.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No results match your current filter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) { sectionRows(filtered, vm, onOpen, radio = true) }
            }
        }
    }

    if (showCustomDialog) {
        var minText by remember { mutableStateOf(if (customMinMin > 0) customMinMin.toString() else "") }
        var maxText by remember { mutableStateOf(if (customMaxMin > 0) customMaxMin.toString() else "") }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text("Custom duration (minutes)") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = minText,
                        onValueChange = { minText = it.filter(Char::isDigit) },
                        label = { Text("Min") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxText,
                        onValueChange = { maxText = it.filter(Char::isDigit) },
                        label = { Text("Max") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    customMinMin = minText.toIntOrNull() ?: 0
                    customMaxMin = maxText.toIntOrNull() ?: 0
                    durFilter = if (customMinMin == 0 && customMaxMin == 0) DurationFilter.ALL else DurationFilter.CUSTOM
                    showCustomDialog = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { showCustomDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    vm: MainViewModel, onOpenYt: (Item) -> Unit, onOpenLocal: (Long, String) -> Unit, onRelogin: () -> Unit
) {
    val app = LocalContext.current.applicationContext as App
    var tab by rememberSaveable { mutableStateOf(0) }
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val downloads by app.downloads.items.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(tab, mode) {
        when (tab) {
            0 -> vm.loadPlaylists()
            1 -> if (library.data == null) vm.loadLibrary()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Library") })
        TabRow(selectedTabIndex = tab) {
            listOf("Playlists", "YouTube", "Downloads").forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
            }
        }
        when (tab) {
            0 -> StateView(playlists, onRetry = vm::loadPlaylists, onRelogin = onRelogin) { list ->
                LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        TextButton(onClick = { creating = true }, modifier = Modifier.padding(8.dp)) {
                            Icon(Icons.Default.Add, null); Text("  New playlist")
                        }
                    }
                    items(list, key = { it.id }) { p ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpenLocal(p.id, p.name) }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.bodyLarge)
                                Text("${p.trackCount} tracks", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { deleting = p.id }) { Icon(Icons.Default.Delete, "Delete") }
                        }
                    }
                }
            }
            1 -> StateView(library, onRetry = vm::loadLibrary, onRelogin = onRelogin) { sections ->
                LazyColumn(Modifier.fillMaxSize()) { sectionRows(sections, vm, onOpenYt) }
            }
            else -> {
                if (downloads.isEmpty()) {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
                        Text("No downloads yet. Use the ⋮ menu on a song to download it for offline playback.")
                    }
                } else LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        TextButton(onClick = { app.player.play(downloads, 0) }, modifier = Modifier.padding(8.dp)) {
                            Icon(Icons.Default.PlayArrow, null); Text("  Play all")
                        }
                    }
                    items(downloads, key = { it.id }) { item ->
                        ItemRow(item, onClick = { app.player.play(downloads, downloads.indexOf(item)) }, trailing = {
                            IconButton(onClick = { app.downloads.delete(item.id) }) { Icon(Icons.Default.Delete, "Remove") }
                        })
                    }
                }
            }
        }
    }

    if (creating) AlertDialog(
        onDismissRequest = { creating = false },
        title = { Text("New playlist") },
        text = { OutlinedTextField(newName, { newName = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = {
            TextButton(onClick = {
                if (newName.isNotBlank()) vm.createPlaylist(newName.trim())
                newName = ""; creating = false
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } }
    )
    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete playlist?") },
            confirmButton = { TextButton(onClick = { vm.deletePlaylist(id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(
    vm: MainViewModel, kind: String, id: String, title: String, seedVideoId: String? = null,
    onBack: () -> Unit, onOpen: (Item) -> Unit, onRelogin: () -> Unit
) {
    val app = LocalContext.current.applicationContext as App
    val state by vm.collection.collectAsStateWithLifecycle()
    LaunchedEffect(kind, id, seedVideoId) { vm.loadCollection(kind, id, title, seedVideoId) }
    val songs = state.data?.sections?.flatMap { it.items }?.filter { it.type == "song" }.orEmpty()
    val localId = if (kind == "local") id.toLongOrNull() else null

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    state.data?.title?.ifBlank { null } ?: title.ifBlank { "Playlist" },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = {
                if (songs.isNotEmpty()) {
                    IconButton(onClick = { app.player.play(songs, 0, state.data?.continuation) }) { Icon(Icons.Default.PlayArrow, "Play all") }
                    IconButton(onClick = { app.downloads.downloadAll(songs); vm.message.value = "Downloading ${songs.size} tracks…" }) {
                        Icon(Icons.Default.Download, "Download all")
                    }
                }
            }
        )
        StateView(state, onRetry = { vm.loadCollection(kind, id, title, seedVideoId) }, onRelogin = onRelogin) { c ->
            LazyColumn(Modifier.fillMaxSize()) {
                sectionRows(c.sections, vm, onOpen, extras = localId?.let { pid ->
                    { item: Item ->
                        listOf<Pair<String, () -> Unit>>(
                            "Move up" to { vm.moveInPlaylist(pid, item, -1) },
                            "Move down" to { vm.moveInPlaylist(pid, item, 1) },
                            "Remove from this playlist" to { vm.removeFromPlaylist(pid, item) }
                        )
                    }
                })
            }
        }
    }
}
