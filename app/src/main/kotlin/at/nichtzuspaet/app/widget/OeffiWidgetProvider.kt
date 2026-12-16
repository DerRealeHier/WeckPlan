package at.nichtzuspaet.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import at.nichtzuspaet.app.MainActivity
import at.nichtzuspaet.app.NichtZuSpaetApp
import at.nichtzuspaet.app.R
import at.nichtzuspaet.app.alarm.AlarmReceiver
import at.nichtzuspaet.app.domain.AlarmCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class OeffiWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                for (widgetId in appWidgetIds) {
                    updateSingleWidget(context, appWidgetManager, widgetId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun updateAll(context: Context) {
            val appCtx = context.applicationContext
            widgetScope.launch {
                val mgr = AppWidgetManager.getInstance(appCtx)
                val ids = mgr.getAppWidgetIds(ComponentName(appCtx, OeffiWidgetProvider::class.java))
                for (id in ids) {
                    updateSingleWidget(appCtx, mgr, id)
                }
            }
        }

        private suspend fun updateSingleWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_oeffi_wecker)
            val app = context.applicationContext as? NichtZuSpaetApp

            val openPi = PendingIntent.getActivity(
                context,
                6001,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPi)

            if (app != null) {
                val settings = runCatching { app.container.settingsStore.settings.first() }.getOrNull()
                val active = settings?.activeCountdown

                if (active != null && settings.liveCompanionFeatureEnabled) {
                    views.setTextViewText(R.id.widget_badge, "LIVE-BEGLEITER · ${active.destinationName}")
                    views.setTextViewText(
                        R.id.widget_primary,
                        active.nextStepTitle.ifBlank { "Losgehen ${AlarmCalculator.formatTime(active.leaveEpochMillis)}" },
                    )
                    val sub = active.alternativeSuggestion ?: active.nextStepSubtitle
                    views.setTextViewText(R.id.widget_secondary, sub)
                    views.setViewVisibility(R.id.widget_reroute_btn, View.VISIBLE)
                    val reroutePi = PendingIntent.getBroadcast(
                        context,
                        6002,
                        Intent(context, AlarmReceiver::class.java).apply {
                            action = if (active.alternativeItinerary != null) {
                                AlarmReceiver.ACTION_ACCEPT_ALTERNATIVE
                            } else {
                                AlarmReceiver.ACTION_REROUTE_NOW
                            }
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setTextViewText(
                        R.id.widget_reroute_btn,
                        if (active.alternativeItinerary != null) "Neue Route" else "Neu planen",
                    )
                    views.setOnClickPendingIntent(R.id.widget_reroute_btn, reroutePi)
                } else {
                    val nextAlarm = app.container.database.getAllAlarmsSnapshot()
                        .filter { it.enabled && it.scheduledWakeEpochMillis != null }
                        .minByOrNull { it.scheduledWakeEpochMillis ?: Long.MAX_VALUE }
                    views.setViewVisibility(R.id.widget_reroute_btn, View.GONE)
                    if (nextAlarm != null && nextAlarm.scheduledWakeEpochMillis != null) {
                        val wake = AlarmCalculator.formatTime(nextAlarm.scheduledWakeEpochMillis)
                        val leave = nextAlarm.scheduledLeaveEpochMillis?.let { AlarmCalculator.formatTime(it) } ?: "--:--"
                        val lines = nextAlarm.selectedItinerary?.transitLegs
                            ?.mapNotNull { it.lineName }
                            ?.joinToString(" → ")
                            .orEmpty()
                        views.setTextViewText(R.id.widget_badge, "NÄCHSTER WECKER · ${nextAlarm.destinationPlace.label}")
                        views.setTextViewText(R.id.widget_primary, wake)
                        views.setTextViewText(R.id.widget_secondary, "Losgehen $leave · $lines")
                    } else {
                        views.setTextViewText(R.id.widget_badge, "WECKPLAN")
                        views.setTextViewText(R.id.widget_primary, "Kein Wecker aktiv")
                        views.setTextViewText(R.id.widget_secondary, "Tippen zum Planen")
                    }
                }
            }

            mgr.updateAppWidget(widgetId, views)
        }
    }
}
