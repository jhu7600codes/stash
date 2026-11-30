package app.stash.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.stash.data.db.ArtistStat
import app.stash.data.db.SongStat
import app.stash.data.db.StatsDao
import app.stash.data.db.TrackDao
import app.stash.data.prefs.Settings
import app.stash.ui.LocalActions
import app.stash.ui.LocalNav
import app.stash.ui.components.Artwork
import app.stash.wrapped.Wrapped
import app.stash.wrapped.WrappedKind
import app.stash.wrapped.WrappedPeriod
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

@HiltViewModel
class WrappedViewModel @Inject constructor(
    private val stats: StatsDao,
    private val tracks: TrackDao,
    private val settings: Settings,
) : ViewModel() {

    data class Data(
        val period: WrappedPeriod,
        val plays: Int,
        val minutes: Long,
        val songCount: Int,
        val artistCount: Int,
        val topSongs: List<SongStat>,
        val topArtists: List<ArtistStat>,
        /** when the history really begins, for "The Music of Your Life" */
        val since: Long?,
    )

    private val _data = MutableStateFlow<Data?>(null)
    val data = _data.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()

    fun load(id: String) {
        if (_data.value?.period?.id == id) return
        _loading.value = true
        viewModelScope.launch {
            val period = Wrapped.byId(id, settings.current().birthday)
            if (period == null) { _loading.value = false; return@launch }
            val from = period.from
            val to = if (period.isLife) System.currentTimeMillis() else period.to
            _data.value = Data(
                period = period,
                plays = stats.plays(from, to),
                minutes = stats.totalMs(from, to) / 60_000,
                songCount = stats.distinctSongs(from, to),
                artistCount = stats.distinctArtists(from, to),
                topSongs = stats.topSongs(from, to, 50),
                topArtists = stats.topArtists(from, to, 50),
                since = if (period.isLife) stats.firstPlayAt() else null,
            )
            _loading.value = false
        }
    }

    /** the real track rows for the top songs, in rank order, dropping any that are gone */
    suspend fun topTracks() = _data.value?.topSongs?.map { it.trackId }?.let { ids ->
        val byId = tracks.getAll(ids).associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }.orEmpty()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WrappedScreen(id: String) {
    val vm: WrappedViewModel = hiltViewModel()
    val nav = LocalNav.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val data by vm.data.collectAsState()
    val loading by vm.loading.collectAsState()
    LaunchedEffect(id) { vm.load(id) }

    val accent = data?.period?.accent?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Box(
            Modifier.fillMaxWidth().height(460.dp)
                .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.55f), Color.Transparent)))
        )
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "back") }
                    },
                )
            },
        ) { padding ->
            val d = data
            when {
                loading && d == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                d == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("This Wrapped isn't available.") }
                d.plays == 0 -> EmptyWrapped(d.period, padding)
                else -> LazyColumn(
                    contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    item { Header(d, accent) }

                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            StatTile(d.minutes.toString(), "minutes", accent, Modifier.weight(1f))
                            StatTile(d.plays.toString(), "plays", accent, Modifier.weight(1f))
                        }
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            StatTile(d.songCount.toString(), "songs", accent, Modifier.weight(1f))
                            StatTile(d.artistCount.toString(), "artists", accent, Modifier.weight(1f))
                        }
                    }

                    item {
                        Button(
                            onClick = {
                                scope.launch {
                                    val list = vm.topTracks()
                                    if (list.isEmpty()) actions.toast("Those songs aren't around to play")
                                    else actions.play(list)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black),
                            modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(8.dp))
                            Text("Play your top songs", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (d.topSongs.isNotEmpty()) {
                        item { RowHeader("Top songs") }
                        itemsIndexed(d.topSongs.take(10), key = { _, s -> "s-" + s.trackId }) { i, s ->
                            RankRow(i + 1, s.title, "${s.artist} · ${s.plays} plays", s.artworkUrl, round = false)
                        }
                    }
                    if (d.topArtists.isNotEmpty()) {
                        item { RowHeader("Top artists") }
                        itemsIndexed(d.topArtists.take(10), key = { _, a -> "a-" + a.artist }) { i, a ->
                            RankRow(i + 1, a.artist, "${a.plays} plays", a.artworkUrl, round = true)
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = { shareWrapped(context, d) },
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                        ) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text("Share") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(d: WrappedViewModel.Data, accent: Color) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("STASH WRAPPED", color = accent, fontWeight = FontWeight.Black, fontSize = 13.sp, letterSpacing = 3.sp)
        Spacer(Modifier.height(10.dp))
        Text(d.period.title, fontWeight = FontWeight.Black, fontSize = 34.sp, textAlign = TextAlign.Center, lineHeight = 38.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            d.since?.let { "Your soundtrack since ${monthYear(it)}" } ?: d.period.tagline,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (d.period.kind == WrappedKind.LIFE) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Every season, every mood — the songs that followed you here.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), MaterialTheme.shapes.large).padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = accent, fontWeight = FontWeight.Black, fontSize = 30.sp, maxLines = 1)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}

@Composable
private fun RowHeader(title: String) {
    Text(
        title, fontWeight = FontWeight.Bold, fontSize = 20.sp,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun RankRow(rank: Int, title: String, subtitle: String, art: String?, round: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$rank", fontWeight = FontWeight.Black, fontSize = 18.sp, modifier = Modifier.width(30.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Artwork(
            art, Modifier.size(48.dp),
            shape = if (round) androidx.compose.foundation.shape.CircleShape else MaterialTheme.shapes.small,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun EmptyWrapped(period: WrappedPeriod, padding: PaddingValues) {
    Column(
        Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(period.title, fontWeight = FontWeight.Black, fontSize = 28.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(
            "No plays yet for this one. Keep listening — Stash is counting your songs, artists and minutes, and this fills up as you go.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}

// --- small helpers -------------------------------------------------

private fun monthYear(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMMM yyyy"))

private fun shareWrapped(context: android.content.Context, d: WrappedViewModel.Data) {
    val songs = d.topSongs.take(5).mapIndexed { i, s -> "${i + 1}. ${s.title} — ${s.artist}" }.joinToString("\n")
    val artists = d.topArtists.take(5).joinToString(", ") { it.artist }
    val text = buildString {
        append("My ${d.period.title} on Stash\n\n")
        append("${d.minutes} minutes · ${d.plays} plays · ${d.artistCount} artists\n\n")
        if (songs.isNotEmpty()) append("Top songs:\n$songs\n\n")
        if (artists.isNotEmpty()) append("Top artists: $artists")
    }
    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
    context.startActivity(Intent.createChooser(send, "Share your Wrapped"))
}
