package com.arflix.tv.data.repository

import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.api.TmdbListResponse
import com.arflix.tv.data.api.TmdbMediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.SceneSource.Release
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class SceneSourceTest {
    private val feed = """
        <rss version="2.0"><channel>
          <item><title>Kung Fu Soccer 2026 2160p Chinese WEB-DL</title>
            <category>HD</category><category><![CDATA[Movies]]></category></item>
          <item><title>The Brokenwood Mysteries S12E06 1080p WEB</title><category>TV</category></item>
          <item><title>The.Brokenwood.Mysteries.S12E05.720p</title><category>TV</category></item>
          <item><title>Kung.Fu.Soccer.2026.720p</title><category>Movies</category></item>
          <item><title>1984 1984 BluRay</title><category>Movies</category></item>
          <item><title>The Day 2026 S01 1080p</title><category>TV</category></item>
          <item><title>Match Of The Day 2026 12 30 HDTV</title><category>TV</category></item>
          <item><title>Editor 2026 x64</title><category>Applications</category></item>
          <item><title>Unknown</title><category>Movies</category></item>
        </channel></rss>
    """.trimIndent()

    @Test fun groupsEpisodesAndEncodesInFeedOrder() {
        assertThat(SceneSource.parse(feed)).containsExactly(
            Release(MediaType.MOVIE, "Kung Fu Soccer", 2026),
            Release(MediaType.TV, "The Brokenwood Mysteries", null),
            Release(MediaType.MOVIE, "1984", 1984),
            Release(MediaType.TV, "The Day", 2026),
            Release(MediaType.TV, "Match Of The Day", null)
        ).inOrder()
        assertThat(SceneSource.parse("<html>Temporarily unavailable</html>")).isEmpty()
    }

    @Test fun matchesNamesAndPrefersTheRightYearOverPopularity() {
        val entry = Release(MediaType.MOVIE, "The Rope Curse 4 Kuntilanak", 2026)
        val movie = TmdbMediaItem(id = 1, originalTitle = "The Rope Curse 4: Kuntilanak", releaseDate = "2026-01-01")
        val wrong = listOf(movie.copy(adult = true), movie.copy(releaseDate = "1998-01-01"),
            movie.copy(originalTitle = "The Rope Curse 4"))
        assertThat(SceneSource.match(entry, wrong)).isNull()
        assertThat(SceneSource.match(entry, wrong + movie.copy(id = 2, releaseDate = "2025-12-31") + movie))
            .isEqualTo(1)
    }

    @Test fun bothRowsShareOneFetchAndReuseMatchesAcrossPages() = runBlocking {
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            assertThat(chain.request().url.toString()).isEqualTo("https://www.scnsrc.me/feed/")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(feed.toResponseBody()).build()
        }.build()
        val api = mockk<TmdbApi>()
        coEvery { api.searchMovies("key", "Kung Fu Soccer", "en-US", year = 2026) } returns
            TmdbListResponse(results = listOf(TmdbMediaItem(id = 8, title = "Kung Fu Soccer", releaseDate = "2026")))
        coEvery { api.searchMovies("key", "1984", "en-US", year = 1984) } throws java.io.IOException()
        coEvery { api.searchTv("key", "The Brokenwood Mysteries", "en-US") } returns
            TmdbListResponse(results = listOf(TmdbMediaItem(id = 9, name = "The Brokenwood Mysteries")))
        coEvery { api.searchTv("key", "The Day", "en-US", firstAirDateYear = 2026) } returns
            TmdbListResponse(results = listOf(TmdbMediaItem(id = 10, name = "The Day", firstAirDate = "2026")))
        coEvery { api.searchTv("key", "Match Of The Day", "en-US") } returns TmdbListResponse(results = emptyList())
        val source = SceneSource(client, api, "key")
        val movies = async { source.refs(SceneSource.MOVIES) }
        val shows = async { source.refs(SceneSource.TV) }
        assertThat(movies.await()).containsExactly(MediaType.MOVIE to 8)
        assertThat(shows.await()).containsExactly(MediaType.TV to 9, MediaType.TV to 10).inOrder()
        assertThat(source.refs(SceneSource.TV)).isEqualTo(shows.await())
        assertThat(calls.get()).isEqualTo(1)
        coVerify(exactly = 1) { api.searchTv("key", "The Brokenwood Mysteries", "en-US") }
    }
}
