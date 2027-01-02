package com.nexus.agent.studio

import com.nexus.agent.Graph
import com.nexus.agent.studio.core.Coordinate
import com.nexus.agent.studio.core.Deps
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

private val http by lazy {
    OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
}

private fun JsonObject.s(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun getText(url: String): String? = http.newCall(Request.Builder().url(url).build()).execute().use {
    if (it.isSuccessful) it.body?.string() else null
}

/** Pencarian pustaka di Maven Central dan Google Maven. Panggil dari Dispatchers.IO. */
object Maven {
    fun search(query: String): List<Coordinate> {
        val exact = Coordinate.parse(query)
        if (exact != null) {
            val v = latest(exact.group, exact.artifact)
            return if (v != null) listOf(exact.copy(version = v)) else emptyList()
        }
        val url = "https://search.maven.org/solrsearch/select?rows=30&wt=json&q=" + URLEncoder.encode(query, "UTF-8")
        val body = getText(url) ?: error("Maven Central tidak menjawab")
        return Json.parseToJsonElement(body).jsonObject["response"]!!.jsonObject["docs"]!!.jsonArray.map {
            val o = it.jsonObject
            Coordinate(o.s("g"), o.s("a"), o.s("latestVersion"))
        }
    }

    /** Versi stabil terbaru, atau null bila tidak ditemukan. */
    fun latest(group: String, artifact: String): String? {
        val path = group.replace('.', '/') + "/" + artifact + "/maven-metadata.xml"
        val repos = listOf("https://dl.google.com/dl/android/maven2/", "https://repo1.maven.org/maven2/")
        for (repo in repos) {
            val xml = runCatching { getText(repo + path) }.getOrNull() ?: continue
            val versions = Regex("<version>([^<]+)</version>").findAll(xml).map { it.groupValues[1] }.toList()
            val pool = versions.filter(Deps::isStable).ifEmpty { versions }
            return pool.maxWithOrNull(Deps::compareVersions)
        }
        return null
    }
}

data class Workflow(val id: Long, val name: String, val state: String)

data class Run(val id: Long, val name: String, val status: String, val conclusion: String, val branch: String, val number: String)

data class RunJob(val id: Long, val name: String, val status: String, val conclusion: String)

data class Artifact(val id: Long, val name: String, val size: Long, val expired: Boolean)

/** GitHub Actions REST. Token hanya dikirim di header ke api.github.com. Panggil dari Dispatchers.IO. */
class GitHubActions(private val owner: String, private val repo: String) {
    private fun request(path: String): Request.Builder {
        val token = TokenVault.get() ?: error("Token GitHub belum diisi (Pengaturan Studio)")
        return Request.Builder().url("https://api.github.com/repos/$owner/$repo/$path")
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
    }

    private fun json(path: String): JsonObject = http.newCall(request(path).build()).execute().use {
        val body = it.body?.string().orEmpty()
        check(it.isSuccessful) { explain(it.code) }
        Json.parseToJsonElement(body).jsonObject
    }

    private fun explain(code: Int) = when (code) {
        401 -> "Token ditolak (401)"
        403 -> "Token tidak punya izin Actions (403)"
        404 -> "Repo/berkas tidak ditemukan atau token tidak punya akses (404)"
        422 -> "Workflow tidak mendukung workflow_dispatch di branch ini (422)"
        else -> "GitHub menjawab $code"
    }

    private fun JsonObject.items(key: String) = this[key]?.jsonArray?.map { it.jsonObject }.orEmpty()

    fun workflows() = json("actions/workflows").items("workflows").map { Workflow(it.s("id").toLong(), it.s("name"), it.s("state")) }

    fun runs() = json("actions/runs?per_page=15").items("workflow_runs").map {
        Run(it.s("id").toLong(), it.s("name"), it.s("status"), it.s("conclusion"), it.s("head_branch"), it.s("run_number"))
    }

    fun jobs(run: Long) = json("actions/runs/$run/jobs").items("jobs").map {
        RunJob(it.s("id").toLong(), it.s("name"), it.s("status"), it.s("conclusion"))
    }

    fun artifacts(run: Long) = json("actions/runs/$run/artifacts").items("artifacts").map {
        Artifact(it.s("id").toLong(), it.s("name"), it.s("size_in_bytes").toLongOrNull() ?: 0, it.s("expired") == "true")
    }

    fun dispatch(workflow: Long, ref: String) {
        val body = JsonObject(mapOf("ref" to JsonPrimitive(ref))).toString().toRequestBody("application/json".toMediaType())
        http.newCall(request("actions/workflows/$workflow/dispatches").post(body).build()).execute().use {
            check(it.isSuccessful) { explain(it.code) }
        }
    }

    fun log(job: Long): String = http.newCall(request("actions/jobs/$job/logs").build()).execute().use {
        check(it.isSuccessful) { explain(it.code) }
        it.body?.string().orEmpty().takeLast(60_000)
    }

    /** Unduh artifact (zip) dan ekstrak hanya berkas .apk; nama entri diratakan (anti zip slip). */
    fun downloadApks(artifact: Artifact, dest: File): List<File> {
        dest.mkdirs()
        val tmp = File(Graph.app.cacheDir, "artifact-${artifact.id}.zip")
        try {
            http.newCall(request("actions/artifacts/${artifact.id}/zip").build()).execute().use { r ->
                check(r.isSuccessful) { explain(r.code) }
                tmp.outputStream().use { out -> r.body!!.byteStream().copyTo(out) }
            }
            val out = mutableListOf<File>()
            ZipInputStream(tmp.inputStream().buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val name = e.name.substringAfterLast('/').substringAfterLast('\\')
                    if (e.isDirectory || !name.endsWith(".apk") || name.startsWith(".")) continue
                    val f = File(dest, name)
                    f.outputStream().use { zip.copyTo(it) }
                    out += f
                }
            }
            return out
        } finally {
            tmp.delete()
        }
    }
}
