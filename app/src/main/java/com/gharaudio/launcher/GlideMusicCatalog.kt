package com.gharaudio.launcher

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder

internal data class CatalogTrack(val id: String, val title: String, val artist: String, val license: String, val download: String)
internal data class CatalogSource(val name: String, val search: URI, val resolve: URI)

internal object GlideMusicCatalog {
    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    fun json(address: URI, connect: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection }): JSONObject {
        val connection = connect(address)
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.setRequestProperty("Accept", "application/json")
            require(connection.responseCode == 200) { "Music source returned HTTP ${connection.responseCode}." }
            val bytes = java.io.ByteArrayOutputStream()
            connection.inputStream.use { MusicTransfer.copy(it, bytes, connection.contentLengthLong, 512 * 1024) {
                require(!Thread.currentThread().isInterrupted) { "Request cancelled." }
            } }
            return JSONObject(bytes.toString("UTF-8"))
        } finally { connection.disconnect() }
    }

    fun registry(address: URI, document: JSONObject): List<CatalogSource> {
        require(document.optInt("version") == 1) { "Unsupported Glide source registry version." }
        val sources = document.getJSONArray("sources")
        require(sources.length() in 1..12) { "A registry must have 1 to 12 sources." }
        fun endpoint(value: String): URI {
            val target = MusicTransfer.address(address.resolve(value).toString())
            require(target.host.equals(address.host, true) && target.port == address.port && target.rawQuery == null) {
                "Registry endpoints must stay on the registry host and have no query."
            }
            return target
        }
        return (0 until sources.length()).map { index ->
            val row = sources.getJSONObject(index)
            val name = row.getString("name").trim()
            require(name.length in 1..64) { "Invalid source name." }
            CatalogSource(name, endpoint(row.getString("search")), endpoint(row.getString("resolve")))
        }
    }

    fun tracks(document: JSONObject, jamendo: Boolean): List<CatalogTrack> {
        if (jamendo) require(document.getJSONObject("headers").optString("status") == "success") {
            "Jamendo rejected the request. Check your client ID."
        }
        val results = document.getJSONArray(if (jamendo) "results" else "tracks")
        val permission = if (jamendo) "audiodownload_allowed" else "download_allowed"
        val url = if (jamendo) "audiodownload" else "download_url"
        return (0 until minOf(results.length(), 24)).mapNotNull { index ->
            val item = results.getJSONObject(index)
            val id = item.optString("id")
            val title = item.optString(if (jamendo) "name" else "title")
            val license = item.optString(if (jamendo) "license_ccurl" else "license")
            if (!item.optBoolean(permission, false) || listOf(id, title, license).any { it.isBlank() || it == "null" }) return@mapNotNull null
            val download = item.optString(url)
            if (jamendo && !validAddress(download)) return@mapNotNull null
            CatalogTrack(id, title.take(100), item.optString(if (jamendo) "artist_name" else "artist").take(100), license.take(500), download)
        }
    }

    fun search(query: String, clientId: String, source: CatalogSource?,
               read: (URI) -> JSONObject = { json(it) }): List<CatalogTrack> {
        val address = source?.let { URI("${it.search}?q=${encode(query)}&limit=24") }
            ?: jamendo(clientId, "search=${encode(query)}")
        return tracks(read(address), source == null)
    }

    fun resolve(track: CatalogTrack, clientId: String, source: CatalogSource?,
                read: (URI) -> JSONObject = { json(it) }): String {
        val address = source?.let { URI("${it.resolve}?id=${encode(track.id)}") }
            ?: jamendo(clientId, "id=${encode(track.id)}")
        val doc = read(address)
        return if (source == null) {
            tracks(doc, true).singleOrNull { it.id == track.id }?.download ?: error("Download is no longer available.")
        } else {
            require(doc.optBoolean("download_allowed", false) && doc.optString("id") == track.id) {
                "Download is no longer available."
            }
            MusicTransfer.address(doc.getString("download_url")).toString()
        }
    }

    private fun jamendo(clientId: String, query: String): URI {
        require(clientId.isNotBlank()) { "Enter your Jamendo API client ID." }
        return URI("https://api.jamendo.com/v3.0/tracks/?client_id=${encode(clientId)}&format=json&limit=24&${query}")
    }

    private fun validAddress(url: String) = runCatching { MusicTransfer.address(url) }.isSuccess
}
