package eu.kanade.tachiyomi.animeextension.en.oppaistream

import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.util.asJsoup
import keiyoushi.annotation.Source
import keiyoushi.utils.AnimeHttpLegacySource
import okhttp3.Request
import okhttp3.Response
import java.util.Locale

@Source
abstract class OppaiStream : AnimeHttpLegacySource() {
    override val supportsLatest = true
    private val blockedTerms = listOf("loli", "lolicon", "shota", "shotacon", "schoolgirl", "school girl", "underage", "minor", "child", "children", "little girl", "little boy", "young girl", "young boy", "teen")

    private fun allowed(text: String) = blockedTerms.none(text.lowercase(Locale.ROOT)::contains)

    override fun popularAnimeRequest(page: Int): Request = GET(if (page == 1) baseUrl else "$baseUrl/?page=$page", headers)
    override fun popularAnimeParse(response: Response): AnimesPage = parseListing(response)
    override fun latestAnimeRequest(page: Int): Request = GET("$baseUrl/new-releases${if (page > 1) "?page=$page" else ""}", headers)
    override fun latestAnimeParse(response: Response): AnimesPage = parseListing(response)
    override fun searchAnimeRequest(page: Int, query: String, filters: AnimeFilterList): Request =
        GET("$baseUrl/search?q=${java.net.URLEncoder.encode(query, "UTF-8")}&page=$page", headers)
    override fun searchAnimeParse(response: Response): AnimesPage = parseListing(response)

    private fun parseListing(response: Response): AnimesPage {
        val doc = response.asJsoup()
        val entries = doc.select("a[href*=/watch/], a[href*=/episode/]").mapNotNull { a ->
            val href = a.attr("abs:href").ifBlank { a.attr("href") }
            if (href.isBlank()) return@mapNotNull null
            val card = a.closest("article, .episode, .video, .item, .card, li") ?: a
            val image = card.selectFirst("img")
            val title = a.attr("title").ifBlank { image?.attr("alt").orEmpty().ifBlank { a.text() } }.trim()
            if (title.isBlank() || !allowed("$title ${card.text()}")) return@mapNotNull null
            SAnime.create().apply {
                this.title = title
                url = getUrlWithoutDomain(href)
                thumbnail_url = image?.let { it.attr("data-src").ifBlank { it.attr("data-original") }.ifBlank { it.attr("src") } }.orEmpty()
            }
        }.distinctBy { it.url }
        return AnimesPage(entries, doc.selectFirst("a[rel=next], .pagination a.next, a[aria-label*=Next]") != null)
    }

    override fun animeDetailsRequest(anime: SAnime): Request = GET("$baseUrl${anime.url}", headers)
    override fun animeDetailsParse(response: Response): SAnime {
        val doc = response.asJsoup()
        val title = doc.selectFirst("h1")?.text().orEmpty().ifBlank { doc.title() }
        val tags = doc.select(".tags a, a[href*=/category/], a[href*=/tag/]").eachText()
        require(allowed("$title ${tags.joinToString(" ")}")) { "Filtered by adult-only keyword policy" }
        return SAnime.create().apply {
            this.title = title
            description = doc.selectFirst(".description, #description, .overview")?.text().orEmpty()
            genre = tags.joinToString(", ")
            thumbnail_url = doc.selectFirst("meta[property=og:image]")?.attr("content") ?: doc.selectFirst("video[poster]")?.attr("poster").orEmpty()
            initialized = true
        }
    }

    override fun episodeListRequest(anime: SAnime): Request = GET("$baseUrl${anime.url}", headers)
    override fun episodeListParse(response: Response): List<SEpisode> = response.asJsoup()
        .select("a[href*=/watch/], a[href*=/episode/]").mapNotNull { a ->
            val href = a.attr("abs:href").ifBlank { a.attr("href") }
            val name = a.text().ifBlank { a.attr("title") }.trim()
            if (href.isBlank() || name.isBlank() || !allowed(name)) return@mapNotNull null
            SEpisode.create().apply {
                this.name = name
                url = getUrlWithoutDomain(href)
                episode_number = Regex("([0-9]+(?:\\.[0-9]+)?)$").find(name)?.groupValues?.get(1)?.toFloatOrNull() ?: 1f
            }
        }.distinctBy { it.url }.asReversed()

    override fun videoListRequest(episode: SEpisode): Request = GET("$baseUrl${episode.url}", headers)
    override fun videoListParse(response: Response): List<Video> {
        val doc = response.asJsoup()
        val urls = linkedSetOf<String>()
        doc.select("video source[src], video[src], source[src], a[href$=.mp4], a[href$=.m3u8]").forEach {
            val url = it.attr("abs:src").ifBlank { it.attr("abs:href") }
            if (url.startsWith("https://") || url.startsWith("http://")) urls += url
        }
        return urls.map { Video(it, "Direct stream", it, headers) }
    }
}
