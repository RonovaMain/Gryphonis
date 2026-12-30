/*
 * Copyright (c) 2026 Ronova
 * WebDavBackend.kt is part of Gryphonis.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.ronova.gryphonis.ftp

import android.net.Uri
import android.util.Xml
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * WebDAV (Nextcloud, ownCloud, Synology, Яндекс.Диск и др.) поверх HTTP(S) с обычной (Basic) авторизацией.
 * [rawUrl] — адрес корня, например https://cloud.example.com/remote.php/dav/files/user/
 */
class WebDavBackend(
    rawUrl: String,
    user: String,
    pass: String,
) : RemoteBackend {

    private val base: HttpUrl = run {
        var s = rawUrl.trim()
        if (!s.contains("://")) s = "https://$s"
        s.toHttpUrlOrNull() ?: throw IOException("Invalid address")
    }

    private val auth: String? = if (user.isNotEmpty()) Credentials.basic(user, pass, Charsets.UTF_8) else null

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .retryOnConnectionFailure(false)
        .build()

    private fun url(path: String, dir: Boolean = false): HttpUrl {
        val b = base.newBuilder()
        for (seg in path.trim('/').split('/')) if (seg.isNotEmpty()) b.addPathSegment(seg)
        if (dir) b.addPathSegment("")
        return b.build()
    }

    private fun req(url: HttpUrl): Request.Builder {
        val b = Request.Builder().url(url).header("User-Agent", "Gryphonis")
        auth?.let { b.header("Authorization", it) }
        return b
    }

    private fun expect(resp: Response, vararg ok: Int) {
        if (resp.code in ok) return
        throw IOException(
            when (resp.code) {
                401 -> "Authentication failed"
                403 -> "Access denied"
                404 -> "Not found"
                405 -> "Not allowed by the server (HTTP 405)"
                409 -> "Conflict (is the parent folder missing?)"
                423 -> "Locked"
                507 -> "Not enough space on the server"
                else -> "HTTP ${resp.code} ${resp.message}"
            }
        )
    }

    override fun connect() {
        list("/")
    }

    override fun ensureConnected() {}

    override fun home(): String = "/"

    override fun list(path: String): List<RemoteItem> {
        val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?><d:propfind xmlns:d=\"DAV:\"><d:prop>" +
            "<d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"
        val body = xml.toRequestBody("application/xml; charset=utf-8".toMediaType())
        val r = req(url(path, true)).method("PROPFIND", body).header("Depth", "1").build()
        return client.newCall(r).execute().use { resp ->
            expect(resp, 207)
            val stream = resp.body?.byteStream()
            if (stream == null) emptyList() else parse(stream, path)
        }
    }

    private fun parseDate(s: String): Long = try {
        SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(s)?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    private fun parse(input: InputStream, requested: String): List<RemoteItem> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        p.setInput(input, null)
        val out = ArrayList<RemoteItem>()
        val requestedNorm = requested.trim('/')
        val basePath = Uri.decode(base.encodedPath).trimEnd('/')

        var inResponse = false
        var href: String? = null
        var len = 0L
        var modified = 0L
        var isDir = false

        fun finish() {
            val h = href ?: return
            val rawPath = try {
                if (h.contains("://")) java.net.URI(h).rawPath else h
            } catch (e: Exception) {
                h
            }
            var rel = Uri.decode(rawPath)
            if (basePath.isNotEmpty() && (rel == basePath || rel.startsWith("$basePath/"))) rel = rel.removePrefix(basePath)
            val norm = rel.trim('/')
            if (norm == requestedNorm) return
            val name = norm.substringAfterLast('/')
            if (name.isEmpty()) return
            out.add(RemoteItem(name, "/$norm", isDir, len, modified))
        }

        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "response" -> {
                        inResponse = true
                        href = null
                        len = 0L
                        modified = 0L
                        isDir = false
                    }
                    "href" -> {
                        val t = p.nextText()
                        if (inResponse && href == null) href = t.trim()
                    }
                    "getcontentlength" -> len = p.nextText().trim().toLongOrNull() ?: 0L
                    "getlastmodified" -> modified = parseDate(p.nextText().trim())
                    "collection" -> isDir = true
                }
            } else if (ev == XmlPullParser.END_TAG && p.name == "response" && inResponse) {
                inResponse = false
                finish()
            }
            ev = p.next()
        }
        return out
    }

    override fun mkdir(path: String) {
        val r = req(url(path, true)).method("MKCOL", null).build()
        client.newCall(r).execute().use { expect(it, 200, 201, 204) }
    }

    override fun rename(from: String, to: String) {
        val r = req(url(from))
            .method("MOVE", null)
            .header("Destination", url(to).toString())
            .header("Overwrite", "F")
            .build()
        client.newCall(r).execute().use { expect(it, 200, 201, 204) }
    }

    override fun deleteFile(path: String) {
        client.newCall(req(url(path)).delete().build()).execute().use { expect(it, 200, 202, 204) }
    }

    override fun deleteDir(path: String) {
        client.newCall(req(url(path, true)).delete().build()).execute().use { expect(it, 200, 202, 204) }
    }

    override fun openRead(path: String, offset: Long): InputStream {
        val b = req(url(path)).get()
        if (offset > 0) b.header("Range", "bytes=$offset-")
        val resp = client.newCall(b.build()).execute()
        try {
            expect(resp, 200, 206)
            val stream = resp.body?.byteStream() ?: throw IOException("Empty response")
            if (offset > 0 && resp.code == 200) {
                // сервер не умеет Range: читаем с начала и пропускаем лишнее
                var left = offset
                while (left > 0) {
                    val n = stream.skip(left)
                    if (n > 0) {
                        left -= n
                    } else {
                        if (stream.read() < 0) break
                        left--
                    }
                }
            }
            return stream
        } catch (e: Exception) {
            resp.close()
            throw e
        }
    }

    override fun write(path: String, input: InputStream, size: Long) {
        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength(): Long = size
            override fun writeTo(sink: BufferedSink) {
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    sink.write(buf, 0, n)
                }
            }
        }
        client.newCall(req(url(path)).put(body).build()).execute().use { expect(it, 200, 201, 204) }
    }

    override fun close() {
        try {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        } catch (_: Exception) {
        }
    }
}
