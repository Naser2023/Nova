package com.addonplayer.app.core

import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/** Stremio addon protocol: URL building and response parsing. */
object Protocol {

    fun normalizeManifestUrl(input: String): String {
        var url = input.trim()
        require(url.isNotEmpty()) { "الرابط فارغ" }
        if (url.startsWith("stremio://")) url = "https://" + url.removePrefix("stremio://")
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        val query = if ('?' in url) "?" + url.substringAfter('?') else ""
        var path = url.substringBefore('?').trimEnd('/')
        path = path.removeSuffix("/configure")
        if (!path.endsWith("/manifest.json")) path += "/manifest.json"
        return path + query
    }

    fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun resourceUrl(
        addon: Addon,
        resource: String,
        type: String,
        id: String,
        extra: Map<String, String> = emptyMap(),
    ): String {
        val tail = if (extra.isEmpty()) "" else
            "/" + extra.entries.joinToString("&") { "${it.key}=${encode(it.value)}" }
        return "${addon.base}/$resource/${encode(type)}/${encode(id)}$tail.json"
    }

    fun parseManifest(url: String, body: String): Addon {
        val o = JSONObject(body)
        val id = o.str("id")
        val name = o.str("name")
        require(id.isNotEmpty() && name.isNotEmpty()) { "هذا ليس ملف إضافة صالحاً" }

        val types = o.optJSONArray("types").strings()
        val prefixes = o.optJSONArray("idPrefixes")?.strings()
        val resources = mutableListOf<ResourceDef>()
        val res = o.optJSONArray("resources")
        if (res != null) for (i in 0 until res.length()) {
            val obj = res.optJSONObject(i)
            if (obj == null) {
                resources += ResourceDef(res.optString(i), types, prefixes)
            } else {
                resources += ResourceDef(
                    obj.str("name"),
                    obj.optJSONArray("types")?.strings() ?: types,
                    obj.optJSONArray("idPrefixes")?.strings() ?: prefixes,
                )
            }
        }

        val catalogs = o.optJSONArray("catalogs").objects().map { c ->
            val extras = c.optJSONArray("extra").objects()
            val required = c.optJSONArray("extraRequired").strings() +
                extras.filter { it.optBoolean("isRequired") }.map { it.str("name") }
            val supported = c.optJSONArray("extraSupported").strings() + extras.map { it.str("name") }
            CatalogDef(
                type = c.str("type"),
                id = c.str("id"),
                name = c.str("name").ifEmpty { c.str("id") },
                required = required.distinct(),
                supported = (supported + required).distinct(),
                genres = extras.firstOrNull { it.str("name") == "genre" }
                    ?.optJSONArray("options").strings()
                    .ifEmpty { c.optJSONArray("genres").strings() },
            )
        }

        return Addon(
            url = url,
            id = id,
            name = name,
            version = o.str("version"),
            description = o.str("description"),
            logo = o.str("logo"),
            resources = resources,
            catalogs = catalogs,
            needsConfig = o.optJSONObject("behaviorHints")?.optBoolean("configurationRequired") == true,
            raw = body,
        )
    }

    fun parseMetas(body: String, fallbackType: String): List<MetaItem> =
        JSONObject(body).optJSONArray("metas").objects()
            .map { parseMetaObject(it, fallbackType) }
            .filter { it.id.isNotEmpty() }

    fun parseMeta(body: String, fallbackType: String): MetaItem? =
        JSONObject(body).optJSONObject("meta")
            ?.let { parseMetaObject(it, fallbackType) }
            ?.takeIf { it.id.isNotEmpty() }

    fun parseMetaObject(o: JSONObject, fallbackType: String): MetaItem = MetaItem(
        id = o.str("id"),
        type = o.str("type").ifEmpty { fallbackType },
        name = o.str("name"),
        poster = o.str("poster"),
        background = o.str("background"),
        description = o.str("description"),
        releaseInfo = o.str("releaseInfo").ifEmpty { o.str("year") },
        rating = o.str("imdbRating"),
        runtime = o.str("runtime"),
        genres = o.optJSONArray("genres").strings().ifEmpty { o.optJSONArray("genre").strings() },
        videos = o.optJSONArray("videos").objects().map { v ->
            Video(
                id = v.str("id"),
                title = v.str("title").ifEmpty { v.str("name") },
                season = v.optInt("season", 0),
                episode = v.optInt("episode", v.optInt("number", 0)),
                thumbnail = v.str("thumbnail"),
                overview = v.str("overview").ifEmpty { v.str("description") },
            )
        }.filter { it.id.isNotEmpty() }.sortedWith(compareBy({ it.season }, { it.episode })),
    )

    fun parseStreams(body: String, addonName: String): List<StreamItem> =
        JSONObject(body).optJSONArray("streams").objects().map { s ->
            val hints = s.optJSONObject("behaviorHints")
            val headerObj = hints?.optJSONObject("proxyHeaders")?.optJSONObject("request")
            val headers = mutableMapOf<String, String>()
            headerObj?.let { h -> h.keys().forEach { key -> headers[key] = h.str(key) } }
            StreamItem(
                addonName = addonName,
                name = s.str("name"),
                title = s.str("title").ifEmpty { s.str("description") },
                url = s.str("url"),
                ytId = s.str("ytId"),
                infoHash = s.str("infoHash"),
                fileIdx = s.optInt("fileIdx", -1),
                externalUrl = s.str("externalUrl"),
                trackers = s.optJSONArray("sources").strings()
                    .filter { it.startsWith("tracker:") }
                    .map { it.removePrefix("tracker:") },
                headers = headers,
                subtitles = parseSubtitleArray(s.optJSONArray("subtitles")),
            )
        }.filter {
            it.url.isNotEmpty() || it.ytId.isNotEmpty() ||
                it.infoHash.isNotEmpty() || it.externalUrl.isNotEmpty()
        }

    fun parseSubtitles(body: String): List<Subtitle> =
        parseSubtitleArray(JSONObject(body).optJSONArray("subtitles"))

    private fun parseSubtitleArray(a: JSONArray?): List<Subtitle> =
        a.objects().map { Subtitle(it.str("url"), it.str("lang")) }.filter { it.url.isNotEmpty() }

    /** Public trackers added to every magnet so a stream without trackers can still find peers. */
    val DEFAULT_TRACKERS = listOf(
        "udp://tracker.opentrackr.org:1337/announce",
        "udp://open.stealth.si:80/announce",
        "udp://tracker.torrent.eu.org:451/announce",
        "udp://exodus.desync.com:6969/announce",
        "udp://tracker.openbittorrent.com:6969/announce",
        "udp://tracker1.bt.moack.co.kr:80/announce",
        "http://tracker.openbittorrent.com:80/announce",
        "https://tracker.tamersunion.org:443/announce",
    )

    fun magnet(s: StreamItem): String =
        "magnet:?xt=urn:btih:${s.infoHash}" +
            (s.trackers + DEFAULT_TRACKERS).distinct().joinToString("") { "&tr=${encode(it)}" }

    fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key)

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotEmpty() }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}
