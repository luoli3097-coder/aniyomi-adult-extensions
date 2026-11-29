package eu.kanade.tachiyomi.animeextension.en.hstream

import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import keiyoushi.annotation.Source
import keiyoushi.network.get
import keiyoushi.source.AniSource
import keiyoushi.source.model.SAnimeUpdate
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.Locale

@Source
abstract class HStream : AniSource() {
    override val supportsLatest = true

    private val blockedTerms = listOf("loli", "lolicon", "shota", "shotacon", "schoolgirl", "school girl", "underage", "minor", "child", "children", "little girl", "little boy", "young girl", "young boy", "teen")

    private fun allowed(text: String): Boolean =
        blockedTerms.none(text.lowercase(Locale.ROOT)::contains)

    override suspend fun getPopularAnime(page: Int): AnimesPage =
        client.get("$baseUrl/browse${if (page > 1) "?page=$page" else ""}").use { parseListing(Jsoup.parse(it.body?.string().orEmpty(), baseUrl)) }

    override suspend fun getLatestUpdates(page: Int): AnimesPage =
        client.get("$baseUrl/?sort=recently-released${if (page > 1) "&page=$page" else ""}").use { parseListing(Jsoup.parse(it.body?.string().orEmpty(), baseUrl)) }

    override suspend fun getSearchAnime(
        page: Int,
        query: String,
        filters: AnimeFilterList,
    ): AnimesPage =
        client.get("$baseUrl/search?query=${java.net.URLEncoder.encode(query, "UTF-8")}&page=$page").use { parseListing(Jsoup.parse(it.body?.string().orEmpty(), baseUrl)) }

    private fun parseListing(doc: Document): AnimesPage {
        val entries = doc.select("a[href^=/hentai/]").mapNotNull { a ->
            val href = a.absUrl("href").ifBlank { a.attr("href") }
            if (href.isBlank()) return@mapNotNull null
            val card = a.closest("article, .episode, .video, .item, .card, li") ?: a
            val image = card.selectFirst("img")
            val title = a.attr("title")
                .ifBlank { image?.attr("alt").orEmpty().ifBlank { a.text() } }
                .trim()
            if (title.isBlank() || !allowed("$title ${card.text()}")) return@mapNotNull null
            SAnime.create().apply {
                this.title = title
                this.url = href.removePrefix(baseUrl)
                thumbnail_url = image?.let {
                    it.absUrl("data-src").ifBlank {
                        it.absUrl("data-original").ifBlank { it.absUrl("src") }
                    }
                }.orEmpty()
            }
        }.distinctBy { it.url }

        val hasNextPage = doc.selectFirst("a[rel=next], .pagination a.next, a[aria-label*=Next]") != null
        return AnimesPage(entries, hasNextPage)
    }

    override suspend fun fetchAnimeUpdate(
        anime: SAnime,
        episodes: List<SEpisode>,
        fetchDetails: Boolean,
        fetchEpisodes: Boolean,
    ): SAnimeUpdate {
        val url = if (anime.url.startsWith("http")) anime.url else baseUrl + anime.url
        val doc = client.get(url).use { Jsoup.parse(it.body?.string().orEmpty(), baseUrl) }

        val updatedAnime = if (fetchDetails) {
            val title = doc.selectFirst("h1")?.text().orEmpty().ifBlank { doc.title() }
            val tags = doc.select("a[href*=/genre/], a[href*=/tag/], .genres a").eachText()
            require(allowed("$title ${tags.joinToString(" ")}")) {
                "Filtered by adult-only keyword policy"
            }
            anime.apply {
                this.title = title
                description = doc.selectFirst(".description, #description, .overview")?.text().orEmpty()
                genre = tags.joinToString(", ")
                thumbnail_url = doc.selectFirst("meta[property=og:image]")?.attr("content")
                    ?: doc.selectFirst("video[poster]")?.attr("poster").orEmpty()
                initialized = true
            }
        } else {
            anime
        }

        val updatedEpisodes = if (fetchEpisodes) {
            doc.select("a[href^=/hentai/]").mapNotNull { a ->
                val href = a.absUrl("href").ifBlank { a.attr("href") }
                val name = a.text().ifBlank { a.attr("title") }.trim()
                if (href.isBlank() || name.isBlank() || !allowed(name)) return@mapNotNull null
                SEpisode.create().apply {
                    this.name = name
                    this.url = href.removePrefix(baseUrl)
                    episode_number = Regex("([0-9]+(?:\\.[0-9]+)?)$")
                        .find(name)?.groupValues?.get(1)?.toFloatOrNull() ?: 1f
                }
            }.distinctBy { it.url }.asReversed()
        } else {
            episodes
        }

        return SAnimeUpdate(updatedAnime, updatedEpisodes)
    }

    override suspend fun fetchHosterList(episode: SEpisode): List<Hoster> =
        listOf(Hoster(hosterUrl = episode.url, hosterName = "Direct stream"))

    override suspend fun fetchVideoList(hoster: Hoster): List<Video> {
        val url = if (hoster.hosterUrl.startsWith("http")) hoster.hosterUrl else baseUrl + hoster.hosterUrl
        val doc = client.get(url).use { Jsoup.parse(it.body?.string().orEmpty(), baseUrl) }
        val urls = linkedSetOf<String>()
        doc.select("video source[src], video[src], source[src], a[href$=.mp4], a[href$=.m3u8]").forEach { element ->
            val videoUrl = element.absUrl("src").ifBlank { element.absUrl("href") }
            if (videoUrl.startsWith("https://") || videoUrl.startsWith("http://")) urls += videoUrl
        }
        return urls.map { videoUrl ->
            Video(videoUrl = videoUrl, videoTitle = "Direct stream", headers = headers)
        }
    }
}
