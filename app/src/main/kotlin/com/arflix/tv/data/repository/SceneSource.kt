package com.arflix.tv.data.repository

import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.api.TmdbMediaItem
import com.arflix.tv.data.model.MediaType
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** Only read RSS titles and categories. Cards and playback use ARVIO's usual TMDB IDs. */
internal class SceneSource(
    private val client: OkHttpClient,
    private val tmdb: TmdbApi,
    private val apiKey: String
) {
    data class Release(val type: MediaType, val title: String, val year: Int?)

    private val feedLock = Mutex()
    private val rowLocks = MediaType.values().associateWith { Mutex() }
    private val searches = Semaphore(4)
    private var expiresAt = 0L
    private var releases = emptyList<Release>()
    private val matches = mutableMapOf<Release, Int?>()

    suspend fun refs(source: String?): List<Pair<MediaType, Int>> {
        val type = when (source) {
            MOVIES -> MediaType.MOVIE
            TV -> MediaType.TV
            else -> return emptyList()
        }
        return rowLocks.getValue(type).withLock { loadRow(type) }
    }

    private suspend fun loadRow(type: MediaType): List<Pair<MediaType, Int>> {
        val entries = feedLock.withLock {
            if (System.currentTimeMillis() >= expiresAt) {
                val fresh = try {
                    fetch()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
                // Keep the previous snapshot on a transient failure, and retry sooner.
                if (fresh.isNotEmpty()) {
                    releases = fresh
                    matches.entries.removeAll { it.value == null || it.key !in fresh }
                }
                expiresAt = System.currentTimeMillis() + if (fresh.isEmpty()) 60_000L else 1_800_000L
            }
            releases.filter { it.type == type }.take(20)
        }
        return coroutineScope {
            entries.map { entry ->
                async {
                    searches.withPermit {
                        feedLock.withLock {
                            if (entry in matches) return@withPermit matches[entry]
                        }
                        val id = try {
                            resolve(entry)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            return@withPermit null
                        }
                        feedLock.withLock { if (entry in releases) matches[entry] = id }
                        id
                    }
                }
            }.awaitAll().filterNotNull().distinct().map { type to it }
        }
    }

    private suspend fun fetch() = withContext(Dispatchers.IO) {
        val call = client.newCall(Request.Builder().url(FEED_URL).build())
        call.timeout().timeout(8, TimeUnit.SECONDS)
        call.execute().use { response ->
            check(response.isSuccessful)
            val body = requireNotNull(response.body)
            check(!body.source().request(512 * 1024L + 1))
            parse(body.string())
        }
    }

    private suspend fun resolve(entry: Release): Int? {
        // Match against English release names. The normal catalog loader localizes the card.
        val results = when (entry.type) {
            MediaType.MOVIE -> tmdb.searchMovies(apiKey, entry.title, "en-US", year = entry.year)
            MediaType.TV -> tmdb.searchTv(apiKey, entry.title, "en-US", firstAirDateYear = entry.year)
        }
        return match(entry, results.results)
    }

    companion object {
        const val FEED_URL = "https://www.scnsrc.me/feed/"
        const val MOVIES = "scnsrc_movies"
        const val TV = "scnsrc_tv"
        private val year = Regex("""\s+((?:19|20)\d{2})(?=\s|$)""")
        private val episode = Regex("""(?i)\s+(?:S\d{1,3}(?:E\d{1,4})?|\d{1,3}x\d{1,4}|Season\s+\d+|(?:19|20)\d{2}\s+\d{2}\s+\d{2})\b""")
        private val spaces = Regex("""[._\s]+""")

        fun parse(xml: String): List<Release> = Jsoup.parse(xml, "", Parser.xmlParser())
            .select("rss > channel > item").mapNotNull { item ->
                val categories = item.select("category").eachText()
                val title = item.selectFirst("title")?.text()?.replace(spaces, " ")?.trim()
                    ?.takeIf { it.length in 1..300 } ?: return@mapNotNull null
                val release = when {
                    "Movies" in categories -> {
                        val marker = year.findAll(title).lastOrNull() ?: return@mapNotNull null
                        Release(MediaType.MOVIE, title.take(marker.range.first), marker.groupValues[1].toInt())
                    }
                    "TV" in categories -> {
                        val marker = episode.find(title) ?: return@mapNotNull null
                        val show = title.take(marker.range.first)
                        val premiere = year.findAll(show).lastOrNull { it.range.last == show.lastIndex }
                        Release(MediaType.TV, show.take(premiere?.range?.first ?: show.length),
                            premiere?.groupValues?.get(1)?.toInt())
                    }
                    else -> return@mapNotNull null
                }
                release.takeIf { it.title.isNotBlank() }
            }.distinctBy { Triple(it.type, it.title.lowercase(), it.year) }

        fun match(entry: Release, results: List<TmdbMediaItem>): Int? {
            val query = HomeServerMatcher.normalizeTitle(entry.title)
            if (query.isBlank()) return null
            return results.mapNotNull { candidate ->
                val date = (candidate.releaseDate ?: candidate.firstAirDate)?.take(4)?.toIntOrNull()
                val difference = if (entry.year == null) 0 else kotlin.math.abs((date ?: 0) - entry.year)
                if (difference <= 1 && candidate.id > 0 && !candidate.adult &&
                    listOfNotNull(candidate.title, candidate.name, candidate.originalTitle, candidate.originalName)
                        .any { HomeServerMatcher.normalizeTitle(it) == query }) candidate.id to difference else null
            }.minByOrNull { it.second }?.first
        }
    }
}
