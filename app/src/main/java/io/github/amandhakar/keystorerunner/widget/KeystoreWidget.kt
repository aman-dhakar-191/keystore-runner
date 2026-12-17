package io.github.amandhakar.keystorerunner.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.amandhakar.keystorerunner.data.RunStore
import io.github.amandhakar.keystorerunner.data.RunWatcher
import io.github.amandhakar.keystorerunner.ui.MainActivity

class KeystoreWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = KeystoreWidget()
}

/** Shows the last key run and starts a new one. GitHub's token never leaves the app's encrypted store. */
class KeystoreWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { GlanceTheme { Content(context) } }
    }

    @Composable
    private fun Content(context: Context) {
        // Read on every composition so updateAll() shows the newest state.
        val record = RunStore.load(context)
        Column(
            modifier = GlanceModifier.fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(16.dp)
                .padding(12.dp),
        ) {
            Text(
                "Signing key",
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(GlanceModifier.height(4.dp))
            val openRun = record?.url?.let { url ->
                GlanceModifier.clickable(actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))
            } ?: GlanceModifier
            Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight().then(openRun)) {
                if (record == null) {
                    Text("No runs yet.", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                } else {
                    Text(
                        record.alias + (if (record.targetRepo.isNotEmpty()) " → " + record.targetRepo.substringAfter('/') else ""),
                        maxLines = 1,
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp),
                    )
                    Text(
                        record.statusText(),
                        maxLines = 2,
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                    )
                }
            }
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Button("New key", onClick = actionStartActivity(Intent(context, MainActivity::class.java)))
                if (record != null) {
                    Spacer(GlanceModifier.width(8.dp))
                    Button("Refresh", onClick = actionRunCallback<RefreshAction>())
                }
            }
        }
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        RunWatcher.start(context)
    }
}
