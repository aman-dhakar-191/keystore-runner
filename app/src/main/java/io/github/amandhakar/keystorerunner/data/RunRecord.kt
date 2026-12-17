package io.github.amandhakar.keystorerunner.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** The last key run started from this phone. runId is 0 until GitHub shows the new run. */
data class RunRecord(
    val repo: String,
    val workflow: String,
    val alias: String,
    val targetRepo: String,
    val startedAt: Long,
    val previousRunId: Long,
    val runId: Long = 0,
    val status: String = "starting",
    val conclusion: String? = null,
    val url: String? = null,
    val error: String? = null,
) {
    val finished: Boolean get() = status == "completed" || error != null
    val succeeded: Boolean get() = status == "completed" && conclusion == "success"

    /** Artifacts are kept for one day after the run. */
    val backupExpiresAt: Long get() = startedAt + 24 * 60 * 60 * 1000L

    /** One plain line for the app and the widget. */
    fun statusText(now: Long = System.currentTimeMillis()): String = when {
        error != null -> error
        succeeded && now < backupExpiresAt -> "Key ready. Save the backup within a day."
        succeeded -> "Key made. The backup download has expired."
        status == "completed" -> "Failed (${conclusion ?: "unknown"}). Open the run to see why."
        runId == 0L -> "Starting…"
        status == "queued" || status == "waiting" || status == "pending" -> "Waiting for a GitHub runner…"
        else -> "Running…"
    }
}

object RunStore {
    private const val PREFS = "last_run"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): RunRecord? {
        val p = prefs(context)
        val repo = p.getString("repo", null) ?: return null
        return RunRecord(
            repo = repo,
            workflow = p.getString("workflow", "generate.yml")!!,
            alias = p.getString("alias", "")!!,
            targetRepo = p.getString("targetRepo", "")!!,
            startedAt = p.getLong("startedAt", 0),
            previousRunId = p.getLong("previousRunId", 0),
            runId = p.getLong("runId", 0),
            status = p.getString("status", "starting")!!,
            conclusion = p.getString("conclusion", null),
            url = p.getString("url", null),
            error = p.getString("error", null),
        )
    }

    fun save(context: Context, r: RunRecord) {
        prefs(context).edit()
            .putString("repo", r.repo)
            .putString("workflow", r.workflow)
            .putString("alias", r.alias)
            .putString("targetRepo", r.targetRepo)
            .putLong("startedAt", r.startedAt)
            .putLong("previousRunId", r.previousRunId)
            .putLong("runId", r.runId)
            .putString("status", r.status)
            .putString("conclusion", r.conclusion)
            .putString("url", r.url)
            .putString("error", r.error)
            .apply()
    }

    fun flow(context: Context): Flow<RunRecord?> = callbackFlow {
        val p = prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(load(context)) }
        p.registerOnSharedPreferenceChangeListener(listener)
        trySend(load(context))
        awaitClose { p.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}

/** Plain settings: which workflow to start, and the last form values to start from. */
object Settings {
    const val DEFAULT_REPO = "aman-dhakar-191/android-keystore-generator"
    const val DEFAULT_WORKFLOW = "generate.yml"

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun generatorRepo(context: Context): String = prefs(context).getString("repo", DEFAULT_REPO)!!
    fun workflow(context: Context): String = prefs(context).getString("workflow", DEFAULT_WORKFLOW)!!

    fun setGenerator(context: Context, repo: String, workflow: String) {
        prefs(context).edit()
            .putString("repo", repo.trim().ifEmpty { DEFAULT_REPO })
            .putString("workflow", workflow.trim().ifEmpty { DEFAULT_WORKFLOW })
            .apply()
    }

    /** Name, organization and country carry over between runs; repo and alias don't. */
    fun lastForm(context: Context): KeyForm {
        val p = prefs(context)
        return KeyForm(
            commonName = p.getString("commonName", "")!!,
            organization = p.getString("organization", "")!!,
            country = p.getString("country", "IN")!!,
            validityYears = p.getString("validityYears", "100")!!,
        )
    }

    fun rememberForm(context: Context, form: KeyForm) {
        prefs(context).edit()
            .putString("commonName", form.commonName.trim())
            .putString("organization", form.organization.trim())
            .putString("country", form.country.trim())
            .putString("validityYears", form.validityYears.trim())
            .apply()
    }
}
