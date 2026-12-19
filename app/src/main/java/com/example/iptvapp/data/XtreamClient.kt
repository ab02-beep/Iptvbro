package com.example.iptvapp.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class XtreamCategory(
    @SerialName("category_id") val categoryId: String,
    @SerialName("category_name") val categoryName: String
)

@Serializable
data class XtreamStream(
    @SerialName("num") val num: Int? = null,
    @SerialName("name") val name: String,
    @SerialName("stream_id") val streamId: Int,
    @SerialName("stream_icon") val streamIcon: String? = null,
    @SerialName("category_id") val categoryId: String? = null
)

@Serializable
data class XtreamVodStream(
    @SerialName("num") val num: Int? = null,
    @SerialName("name") val name: String,
    @SerialName("stream_id") val streamId: Int,
    @SerialName("stream_icon") val streamIcon: String? = null,
    @Serializable(with = FlexibleStringSerializer::class)
    @SerialName("rating") val rating: String? = null,
    @SerialName("rating_5based") val rating5Based: Double? = null,
    @SerialName("added") val added: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("container_extension") val containerExtension: String? = null
)

@Serializable
data class XtreamSeriesStream(
    @SerialName("num") val num: Int? = null,
    @SerialName("name") val name: String,
    @SerialName("series_id") val seriesId: Int,
    @SerialName("cover") val cover: String? = null,
    @SerialName("plot") val plot: String? = null,
    @SerialName("genre") val genre: String? = null,
    @SerialName("releaseDate") val releaseDate: String? = null,
    @Serializable(with = FlexibleStringSerializer::class)
    @SerialName("rating") val rating: String? = null,
    @SerialName("rating_5based") val rating5Based: Double? = null,
    @Serializable(with = BackdropPathSerializer::class)
    @SerialName("backdrop_path") val backdropPath: List<String> = emptyList(),
    @SerialName("category_id") val categoryId: String? = null
)

@Serializable
data class XtreamSeriesInfoResponse(
    @SerialName("seasons") val seasons: List<XtreamSeason> = emptyList(),
    @Serializable(with = EpisodesMapOrEmptyListSerializer::class)
    @SerialName("episodes") val episodes: Map<String, List<XtreamEpisode>> = emptyMap()
)

@Serializable
data class XtreamSeason(
    @SerialName("season_number") val seasonNumber: Int? = null,
    @SerialName("name") val name: String? = null
)

@Serializable
data class XtreamEpisode(
    @SerialName("id") val id: String,
    @SerialName("episode_num") val episodeNum: Int? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("container_extension") val containerExtension: String? = null,
    @SerialName("info") val info: XtreamEpisodeInfo? = null,
    @SerialName("season") val season: Int? = null
)

@Serializable
data class XtreamEpisodeInfo(
    @SerialName("plot") val plot: String? = null,
    @SerialName("duration") val duration: String? = null,
    @SerialName("movie_image") val movieImage: String? = null
)

object FlexibleStringSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor = String.serializer().descriptor
    override fun deserialize(decoder: Decoder): String? {
        val el = (decoder as? JsonDecoder)?.decodeJsonElement() ?: return null
        return (el as? JsonPrimitive)?.contentOrNull
    }
    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}

object BackdropPathSerializer : KSerializer<List<String>> {
    private val listSer = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = listSer.descriptor
    override fun deserialize(decoder: Decoder): List<String> {
        val el = (decoder as? JsonDecoder)?.decodeJsonElement() ?: return emptyList()
        return when (el) {
            is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.filter { it.isNotBlank() }
            is JsonPrimitive -> el.contentOrNull?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
            else -> emptyList()
        }
    }
    override fun serialize(encoder: Encoder, value: List<String>) = listSer.serialize(encoder, value)
}

object EpisodesMapOrEmptyListSerializer : KSerializer>> {
    private val mapSer = MapSerializer(String.serializer(), ListSerializer(XtreamEpisode.serializer()))
    override val descriptor: SerialDescriptor = mapSer.descriptor
    override fun deserialize(decoder: Decoder): Map<String, List<XtreamEpisode>> {
        val dec = decoder as? JsonDecoder ?: return emptyMap()
        return when (val el = dec.decodeJsonElement()) {
            is JsonObject -> dec.json.decodeFromJsonElement(mapSer, el)
            else -> emptyMap()
        }
    }
    override fun serialize(encoder: Encoder, value: Map<String, List<XtreamEpisode>>) = mapSer.serialize(encoder, value)
}

class XtreamClient(
    rawHost: String,
    private val username: String,
    private val password: String
) {
    private val host = rawHost.trim().removeSuffix("/")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "IPTVSmartersPro").build())
        }
        .build()

    private fun apiUrl(action: String, extra: String = ""): String =
        "$host/player_api.php?username=$username&password=$password&action=$action$extra"

    fun testLogin(): Boolean {
        val req = Request.Builder().url("$host/player_api.php?username=$username&password=$password").build()
        httpClient.newCall(req).execute().use { res ->
            return res.isSuccessful && res.body?.string()?.contains("\"auth\":1") == true
        }
    }

    fun getLiveStreams(): List<XtreamStream> = json.decodeFromString(fetch(apiUrl("get_live_streams")))
    fun getVodStreams(): List<XtreamVodStream> = json.decodeFromString(fetch(apiUrl("get_vod_streams")))
    fun getSeries(): List<XtreamSeriesStream> = json.decodeFromString(fetch(apiUrl("get_series")))
    fun getSeriesInfo(seriesId: Int): XtreamSeriesInfoResponse =
        json.decodeFromString(fetch(apiUrl("get_series_info", "&series_id=$seriesId")))

    fun buildLiveUrl(streamId: Int, ext: String = "m3u8"): String = "$host/live/$username/$password/$streamId.$ext"
    fun buildVodUrl(streamId: Int, ext: String?): String = "$host/movie/$username/$password/$streamId.${ext ?: "mp4"}"
    fun buildEpisodeUrl(episodeId: String, ext: String?): String = "$host/series/$username/$password/$episodeId.${ext ?: "mkv"}"

    private fun fetch(url: String): String {
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            return res.body?.string().orEmpty()
        }
    }
}
