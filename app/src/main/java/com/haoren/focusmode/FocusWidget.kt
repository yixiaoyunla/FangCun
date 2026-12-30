package com.haoren.focusmode

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.haoren.focusmode.domain.Resolution
import com.haoren.focusmode.model.ScenarioMode
import com.haoren.focusmode.platform.ScenarioController
import com.haoren.focusmode.receiver.ScenarioActionReceiver
import org.json.JSONArray

class FocusWidgetSquare : FocusWidget()
class FocusWidgetTall : FocusWidget()
class FocusWidgetSlim : FocusWidget()

enum class WidgetSize(val label: String, val provider: Class<out FocusWidget>, val layout: Int) {
    SQUARE("2×2", FocusWidgetSquare::class.java, R.layout.focus_widget_square),
    WIDE("4×2", FocusWidget::class.java, R.layout.focus_widget),
    TALL("2×4", FocusWidgetTall::class.java, R.layout.focus_widget_tall),
    SLIM("4×1", FocusWidgetSlim::class.java, R.layout.focus_widget_slim),
}

open class FocusWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "miui.appwidget.action.APPWIDGET_UPDATE") {
            updateProvider(context, AppWidgetManager.getInstance(context))
        } else {
            super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateProvider(context, manager)
    }

    private fun updateProvider(context: Context, manager: AppWidgetManager) {
        val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
        if (ids.isEmpty()) return
        val size = WidgetSize.entries.first { it.provider == javaClass }
        val snapshot = ScenarioController.get(context).snapshot()
        val selected = favorites(context, snapshot.state.modes)
        manager.updateAppWidget(ids, render(context, size, selected, snapshot.resolution))
    }

    companion object {
        private val wideTiles = listOf(R.id.tile_0, R.id.tile_1, R.id.tile_2, R.id.tile_3)
        private val buttons = listOf(R.id.mode_0, R.id.mode_1, R.id.mode_2, R.id.mode_3)

        fun favorites(context: Context, modes: List<ScenarioMode>): List<ScenarioMode> {
            val saved = context.getSharedPreferences("focus_widget", Context.MODE_PRIVATE)
                .getString("favorites", null)
            val ids = saved?.let { JSONArray(it) }
            val selected = if (ids == null) emptyList() else (0 until ids.length()).mapNotNull { index ->
                modes.find { it.id == ids.getString(index) }
            }
            return selected.ifEmpty { modes.take(buttons.size) }
        }

        fun save(context: Context, modes: List<ScenarioMode>) {
            require(modes.size in 1..buttons.size)
            context.getSharedPreferences("focus_widget", Context.MODE_PRIVATE).edit()
                .putString("favorites", JSONArray(modes.map { it.id }).toString()).apply()
            val snapshot = ScenarioController.get(context).snapshot()
            update(context, snapshot.state.modes, snapshot.resolution)
        }

        fun update(context: Context, modes: List<ScenarioMode>, resolution: Resolution) {
            val manager = AppWidgetManager.getInstance(context)
            val selected by lazy { favorites(context, modes) }
            for (size in WidgetSize.entries) {
                val ids = manager.getAppWidgetIds(ComponentName(context, size.provider))
                if (ids.isNotEmpty()) {
                    manager.updateAppWidget(ids, render(context, size, selected, resolution))
                }
            }
        }

        fun render(context: Context, size: WidgetSize, selected: List<ScenarioMode>, resolution: Resolution): RemoteViews {
            val views = RemoteViews(context.packageName, size.layout)
            val active = resolution.mode
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            if (size == WidgetSize.SQUARE) {
                views.setViewVisibility(R.id.widget_row_1, if (selected.size > 2) View.VISIBLE else View.GONE)
            } else if (size != WidgetSize.SLIM) {
                val title = active?.name ?: "未开启"
                views.setTextViewText(R.id.widget_title, if (size == WidgetSize.WIDE) "当前 · $title" else title)
                if (size == WidgetSize.TALL) views.setTextViewText(R.id.widget_resume, "自动")
                views.setOnClickPendingIntent(R.id.widget_title, PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags
                ))
                views.setViewVisibility(R.id.widget_resume, if (resolution.overrideActive) View.VISIBLE else View.GONE)
                val resume = Intent(context, ScenarioActionReceiver::class.java).setAction(ScenarioActionReceiver.ACTION_RESUME)
                views.setOnClickPendingIntent(R.id.widget_resume, PendingIntent.getBroadcast(context, 0, resume, flags))
            }
            buttons.forEachIndexed { index, label ->
                val button = if (size == WidgetSize.WIDE) wideTiles[index] else label
                val mode = selected.getOrNull(index)
                views.setViewVisibility(button, if (mode == null) View.GONE else View.VISIBLE)
                if (mode == null) return@forEachIndexed
                val current = active?.id == mode.id
                views.setTextViewText(label, mode.name)
                views.setTextViewCompoundDrawables(label, 0, mode.focusIcon(), 0, 0)
                views.setInt(button, "setBackgroundResource", if (current) R.drawable.widget_active else R.drawable.widget_button)
                views.setContentDescription(button, (if (current) "关闭" else "开启") + mode.name)
                val toggle = Intent(context, ScenarioActionReceiver::class.java)
                    .setAction(ScenarioActionReceiver.ACTION_TOGGLE)
                    .setData(Uri.Builder().scheme("focus").authority("mode").appendPath(mode.id).build())
                views.setOnClickPendingIntent(button, PendingIntent.getBroadcast(context, 0, toggle, flags))
            }
            return views
        }
    }
}
