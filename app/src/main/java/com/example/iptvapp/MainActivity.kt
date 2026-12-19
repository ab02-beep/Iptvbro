package com.example.iptvapp

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.iptvapp.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = SessionStore(this)
        val db = IptvDatabase.get(this)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var creds by remember { mutableStateOf(session.load()) }
                    if (creds == null) {
                        LoginScreen(
                            onSuccess = { newCreds ->
                                session.save(newCreds)
                                creds = newCreds
                            }
                        )
                    } else {
                        CatalogScreen(
                            creds = creds!!,
                            dao = db.dao(),
                            onLogout = {
                                session.clear()
                                creds = null
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LoginScreen(onSuccess: (XtreamCredentials) -> Unit) {
    var host by remember { mutableStateOf("http://") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Connexion Xtream", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(host, { host = it }, label = { Text("URL du serveur (ex: http://domaine:8080)") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(user, { user = it }, label = { Text("Identifiant") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(pass, { pass = it }, label = { Text("Mot de passe") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
        }
        Button(
            enabled = !loading && host.isNotBlank() && user.isNotBlank() && pass.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                loading = true
                error = null
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { XtreamClient(host, user, pass).testLogin() }.getOrDefault(false)
                    }
                    loading = false
                    if (ok) onSuccess(XtreamCredentials(host.trim(), user.trim(), pass.trim()))
                    else error = "Connexion refusée. Vérifiez l'URL et les identifiants."
                }
            }
        ) {
            if (loading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text("Se connecter")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(
    creds: XtreamCredentials,
    dao: IptvDao,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember(creds) { XtreamClient(creds.host, creds.username, creds.password) }

    var tab by remember { mutableIntStateOf(0) } // 0=Live, 1=VOD, 2=Series, 3=Favoris
    var query by remember { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var selectedSeries by remember { mutableStateOf<SeriesEntity?>(null) }

    val lives by dao.searchLive(query).collectAsState(initial = emptyList())
    val vods by dao.searchVods(query).collectAsState(initial = emptyList())
    val series by dao.searchSeries(query).collectAsState(initial = emptyList())
    val favorites by dao.observeFavorites().collectAsState(initial = emptyList())

    fun syncAll() {
        if (syncing) return
        syncing = true
        status = "Synchronisation..."
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val l = client.getLiveStreams().map { LiveStreamEntity(it.streamId, it.num, it.name, it.streamIcon, it.categoryId) }
                    dao.clearLive(); dao.insertLive(l)
                    val v = client.getVodStreams().map { VodEntity(it.streamId, it.name, it.streamIcon, it.rating, it.categoryId, it.containerExtension) }
                    dao.clearVods(); dao.insertVods(v)
                    val s = client.getSeries().map { SeriesEntity(it.seriesId, it.name, it.cover, it.plot, it.rating, it.categoryId) }
                    dao.clearSeries(); dao.insertSeries(s)
                }
            }.onSuccess { status = null }
                .onFailure { status = "Erreur sync: ${it.message}" }
            syncing = false
        }
    }

    LaunchedEffect(Unit) {
        if (lives.isEmpty() && vods.isEmpty() && series.isEmpty()) syncAll()
    }

    fun openPlayer(url: String, fallback: String?, type: String, id: String, title: String) {
        context.startActivity(Intent(context, PlayerActivity::class.java).apply {
            putExtra("URL", url)
            putExtra("FALLBACK_URL", fallback)
            putExtra("MEDIA_TYPE", type)
            putExtra("MEDIA_ID", id)
            putExtra("TITLE", title)
        })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("IPTV Player") },
                actions = {
                    IconButton(onClick = { syncAll() }) { Icon(Icons.Default.Refresh, "Sync") }
                    IconButton(onClick = onLogout) { Icon(Icons.Default.ExitToApp, "Déconnexion") }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Tv, null) }, label = { Text("Direct") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.Movie, null) }, label = { Text("Films") })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Default.VideoLibrary, null) }, label = { Text("Séries") })
                NavigationBarItem(tab == 3, { tab = 3 }, { Icon(Icons.Default.Favorite, null) }, label = { Text("Favoris") })
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (tab != 3) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Rechercher...") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    singleLine = true
                )
            }
            if (syncing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            status?.let { Text(it, modifier = Modifier.padding(12.dp)) }

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                when (tab) {
                    0 -> items(lives, key = { it.streamId }) { item ->
                        MediaRow(
                            title = item.name,
                            iconUrl = item.streamIcon,
                            onClick = {
                                openPlayer(
                                    client.buildLiveUrl(item.streamId, "m3u8"),
                                    client.buildLiveUrl(item.streamId, "ts"),
                                    "LIVE",
                                    item.streamId.toString(),
                                    item.name
                                )
                            },
                            onFav = {
                                scope.launch {
                                    dao.addFavorite(FavoriteEntity("LIVE", item.streamId.toString(), item.name, item.streamIcon))
                                }
                            }
                        )
                    }
                    1 -> items(vods, key = { it.streamId }) { item ->
                        MediaRow(
                            title = item.name,
                            subtitle = item.rating?.let { "Note: $it" },
                            iconUrl = item.streamIcon,
                            onClick = {
                                openPlayer(
                                    client.buildVodUrl(item.streamId, item.containerExtension),
                                    null,
                                    "VOD",
                                    item.streamId.toString(),
                                    item.name
                                )
                            },
                            onFav = {
                                scope.launch {
                                    dao.addFavorite(FavoriteEntity("VOD", item.streamId.toString(), item.name, item.streamIcon))
                                }
                            }
                        )
                    }
                    2 -> items(series, key = { it.seriesId }) { item ->
                        MediaRow(
                            title = item.name,
                            subtitle = item.rating?.let { "Note: $it" },
                            iconUrl = item.cover,
                            onClick = { selectedSeries = item },
                            onFav = {
                                scope.launch {
                                    dao.addFavorite(FavoriteEntity("SERIES", item.seriesId.toString(), item.name, item.cover))
                                }
                            }
                        )
                    }
                    3 -> items(favorites, key = { "${it.mediaType}_${it.mediaId}" }) { fav ->
                        MediaRow(
                            title = "${fav.title} (${fav.mediaType})",
                            iconUrl = fav.iconUrl,
                            onClick = {
                                when (fav.mediaType) {
                                    "LIVE" -> {
                                        val id = fav.mediaId.toIntOrNull() ?: return@MediaRow
                                        openPlayer(client.buildLiveUrl(id, "m3u8"), client.buildLiveUrl(id, "ts"), "LIVE", fav.mediaId, fav.title)
                                    }
                                    "VOD" -> {
                                        val id = fav.mediaId.toIntOrNull() ?: return@MediaRow
                                        openPlayer(client.buildVodUrl(id, "mp4"), null, "VOD", fav.mediaId, fav.title)
                                    }
                                    "SERIES" -> {
                                        val id = fav.mediaId.toIntOrNull() ?: return@MediaRow
                                        selectedSeries = SeriesEntity(id, fav.title, fav.iconUrl, null, null, null)
                                    }
                                }
                            },
                            onFav = {
                                scope.launch { dao.removeFavorite(fav.mediaType, fav.mediaId) }
                            }
                        )
                    }
                }
            }
        }
    }

    selectedSeries?.let { s ->
        SeriesEpisodesDialog(
            series = s,
            client = client,
            dao = dao,
            onDismiss = { selectedSeries = null },
            onPlayEpisode = { ep ->
                selectedSeries = null
                openPlayer(
                    client.buildEpisodeUrl(ep.episodeId, ep.containerExtension),
                    null,
                    "EPISODE",
                    ep.episodeId,
                    "${s.name} - S${ep.seasonNumber}E${ep.episodeNum ?: "?"}"
                )
            }
        )
    }
}

@Composable
fun MediaRow(
    title: String,
    subtitle: String? = null,
    iconUrl: String?,
    onClick: () -> Unit,
    onFav: () -> Unit
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            AsyncImage(
                model = iconUrl,
                contentDescription = title,
                modifier = Modifier.size(56.dp),
                contentScale = ContentScale.Crop
            )
        },
        headlineContent = { Text(title, maxLines = 1) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = {
            IconButton(onClick = onFav) {
                Icon(Icons.Default.FavoriteBorder, "Favori")
            }
        }
    )
    HorizontalDivider()
}

@Composable
fun SeriesEpisodesDialog(
    series: SeriesEntity,
    client: XtreamClient,
    dao: IptvDao,
    onDismiss: () -> Unit,
    onPlayEpisode: (EpisodeEntity) -> Unit
) {
    val episodes by dao.observeEpisodes(series.seriesId).collectAsState(initial = emptyList())
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(series.seriesId) {
        loading = true
        runCatching {
            withContext(Dispatchers.IO) {
                val info = client.getSeriesInfo(series.seriesId)
                val list = info.episodes.flatMap { (seasonKey, eps) ->
                    val sNum = seasonKey.toIntOrNull() ?: 1
                    eps.map {
                        EpisodeEntity(
                            episodeId = it.id,
                            seriesId = series.seriesId,
                            seasonNumber = it.season ?: sNum,
                            episodeNum = it.episodeNum,
                            title = it.title,
                            containerExtension = it.containerExtension,
                            imageUrl = it.info?.movieImage
                        )
                    }
                }
                dao.clearEpisodes(series.seriesId)
                dao.insertEpisodes(list)
            }
        }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(series.name) },
        text = {
            if (loading && episodes.isEmpty()) {
                CircularProgressIndicator()
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(episodes, key = { it.episodeId }) { ep ->
                        ListItem(
                            modifier = Modifier.clickable { onPlayEpisode(ep) },
                            headlineContent = { Text("S${ep.seasonNumber} E${ep.episodeNum ?: "?"} - ${ep.title.orEmpty()}") }
                        )
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
    )
}
