package io.github.amandhakar.keystorerunner.data

import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GitHubException(val code: Int, message: String) : IOException(message)

data class WorkflowRun(val id: Long, val status: String, val conclusion: String?, val url: String)

data class Artifact(val id: Long, val name: String, val sizeBytes: Long, val expired: Boolean, val downloadUrl: String)

/** The few GitHub REST calls the app needs, made with the token saved on this phone. */
class GitHub(private val token: String) {
    companion object {
        private const val API = "https://api.github.com"
        private val JSON = "application/json".toMediaType()
        private val http = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private fun request(url: String) = Request.Builder()
        .url(if (url.startsWith("http")) url else API + url)
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")

    private suspend fun call(builder: Request.Builder): String = withContext(Dispatchers.IO) {
        http.newCall(builder.build()).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) throw GitHubException(response.code, describe(response.code, body))
            body
        }
    }

    private fun describe(code: Int, body: String): String {
        val message = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
        return when (code) {
            401 -> "GitHub didn't accept the token. It may have expired: add a new one in Settings."
            403 -> "The token isn't allowed to do this. It needs Actions: Read and write on the generator repo." +
                if (message.isNotEmpty()) " ($message)" else ""
            404 -> "GitHub can't find that. Check the generator repo and workflow in Settings, and that the token covers that repo."
            422 -> "GitHub refused the inputs: ${message.ifEmpty { "unknown reason" }}"
            else -> "GitHub answered $code${if (message.isNotEmpty()) ": $message" else ""}"
        }
    }

    private suspend fun getObject(path: String) = JSONObject(call(request(path)))
    private suspend fun getArray(path: String) = JSONArray(call(request(path)))

    /** Checks the token can see the workflow. Returns its display name. */
    suspend fun checkWorkflow(repo: String, workflow: String): String =
        getObject("/repos/$repo/actions/workflows/$workflow").optString("name", workflow)

    suspend fun defaultBranch(repo: String): String = getObject("/repos/$repo").getString("default_branch")

    suspend fun latestRunId(repo: String, workflow: String): Long {
        val runs = getObject("/repos/$repo/actions/workflows/$workflow/runs?event=workflow_dispatch&per_page=1")
            .getJSONArray("workflow_runs")
        return if (runs.length() == 0) 0 else runs.getJSONObject(0).getLong("id")
    }

    /** The newest dispatched run of the workflow whose id is above [afterId], if GitHub lists one yet. */
    suspend fun runAfter(repo: String, workflow: String, afterId: Long): WorkflowRun? {
        val runs = getObject("/repos/$repo/actions/workflows/$workflow/runs?event=workflow_dispatch&per_page=10")
            .getJSONArray("workflow_runs")
        var newest: WorkflowRun? = null
        for (i in 0 until runs.length()) {
            val run = parseRun(runs.getJSONObject(i))
            if (run.id > afterId && (newest == null || run.id < newest.id)) newest = run
        }
        return newest
    }

    suspend fun run(repo: String, id: Long): WorkflowRun = parseRun(getObject("/repos/$repo/actions/runs/$id"))

    private fun parseRun(o: JSONObject) = WorkflowRun(
        id = o.getLong("id"),
        status = o.optString("status", "queued"),
        conclusion = o.optString("conclusion").takeIf { it.isNotEmpty() && it != "null" },
        url = o.optString("html_url"),
    )

    suspend fun dispatch(repo: String, workflow: String, ref: String, inputs: Map<String, String>) {
        val body = JSONObject().put("ref", ref).put("inputs", JSONObject(inputs as Map<*, *>)).toString()
        call(request("/repos/$repo/actions/workflows/$workflow/dispatches").post(body.toRequestBody(JSON)))
    }

    suspend fun artifacts(repo: String, runId: Long): List<Artifact> {
        val list = getObject("/repos/$repo/actions/runs/$runId/artifacts").getJSONArray("artifacts")
        return (0 until list.length()).map { i ->
            val a = list.getJSONObject(i)
            Artifact(
                id = a.getLong("id"),
                name = a.getString("name"),
                sizeBytes = a.optLong("size_in_bytes"),
                expired = a.optBoolean("expired"),
                downloadUrl = a.getString("archive_download_url"),
            )
        }
    }

    /**
     * Streams an artifact's zip into [out]. GitHub answers with a redirect to short-lived storage;
     * OkHttp drops the Authorization header when it follows a redirect to another host.
     */
    suspend fun download(url: String, out: OutputStream) = withContext(Dispatchers.IO) {
        http.newCall(request(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw GitHubException(response.code, describe(response.code, response.body.string()))
            response.body.byteStream().use { it.copyTo(out) }
        }
    }

    /**
     * Repos to offer as targets: the owner's public repos plus any the token can see.
     * A token limited to the generator repo can't list private ones; those are typed in.
     */
    suspend fun repoSuggestions(owner: String): List<String> {
        val names = linkedSetOf<String>()
        runCatching { getArray("/user/repos?per_page=100&sort=pushed&affiliation=owner") }
            .getOrNull()?.let { a -> for (i in 0 until a.length()) names += a.getJSONObject(i).getString("full_name") }
        runCatching { getArray("/users/$owner/repos?per_page=100&sort=pushed&type=owner") }
            .getOrNull()?.let { a -> for (i in 0 until a.length()) names += a.getJSONObject(i).getString("full_name") }
        return names.toList()
    }
}
