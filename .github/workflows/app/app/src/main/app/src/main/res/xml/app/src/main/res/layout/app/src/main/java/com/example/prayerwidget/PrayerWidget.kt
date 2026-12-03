package com.example.prayerwidget

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Prayer
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import com.google.android.gms.location.LocationServices
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Loc {
    private const val PREFS = "loc"

    fun save(ctx: Context, lat: Double, lon: Double) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("lat", lat.toString())
            .putString("lon", lon.toString())
            .apply()
    }

    fun cached(ctx: Context): Coordinates? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lat = p.getString("lat", null)?.toDoubleOrNull() ?: return null
        val lon = p.getString("lon", null)?.toDoubleOrNull() ?: return null
        return Coordinates(lat, lon)
    }

    fun fetch(ctx: Context, done: (Coordinates?) -> Unit) {
        val granted = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                ctx, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        if (!granted) { done(cached(ctx)); return }

        LocationServices.getFusedLocationProviderClient(ctx).lastLocation
            .addOnSuccessListener { l ->
                if (l != null) {
                    save(ctx, l.latitude, l.longitude)
                    done(Coordinates(l.latitude, l.longitude))
                } else done(cached(ctx))
            }
            .addOnFailureListener { done(cached(ctx)) }
    }
}

class PrayerWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Loc.fetch(ctx) { coords ->
            ids.forEach { mgr.updateAppWidget(it, buildViews(ctx, coords)) }
            pending.finish()
        }
    }

    private fun buildViews(ctx: Context, coords: Coordinates?): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_prayer)

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        v.setOnClickPendingIntent(R.id.root, open)

        if (coords == null) {
            v.setTextViewText(R.id.tv_next, "افتح التطبيق لتحديد موقعك")
            return v
        }

        val params = CalculationMethod.EGYPTIAN.parameters
        val times = PrayerTimes(coords, DateComponents.from(Date()), params)
        val fmt = SimpleDateFormat("hh:mm a", Locale("ar"))

        v.setTextViewText(R.id.tv_fajr, "الفجر: ${fmt.format(times.fajr)}")
        v.setTextViewText(R.id.tv_dhuhr, "الظهر: ${fmt.format(times.dhuhr)}")
        v.setTextViewText(R.id.tv_asr, "العصر: ${fmt.format(times.asr)}")
        v.setTextViewText(R.id.tv_maghrib, "المغرب: ${fmt.format(times.maghrib)}")
        v.setTextViewText(R.id.tv_isha, "العشاء: ${fmt.format(times.isha)}")

        val label: String
        val time: Date?
        when (times.nextPrayer()) {
            Prayer.FAJR -> { label = "الفجر"; time = times.fajr }
            Prayer.SUNRISE -> { label = "الشروق"; time = times.sunrise }
            Prayer.DHUHR -> { label = "الظهر"; time = times.dhuhr }
            Prayer.ASR -> { label = "العصر"; time = times.asr }
            Prayer.MAGHRIB -> { label = "المغرب"; time = times.maghrib }
            Prayer.ISHA -> { label = "العشاء"; time = times.isha }
            else -> { label = "الفجر"; time = null }
        }
        v.setTextViewText(
            R.id.tv_next,
            if (time != null) "القادمة: $label ${fmt.format(time)}" else "القادمة: الفجر (بكرة)"
        )
        return v
    }
}

class MainActivity : ComponentActivity() {

    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "اسمح بالموقع، وبعدها ضيف الـ widget من شاشة الفون الرئيسية."
            textSize = 18f
            setPadding(48, 96, 48, 48)
        })
        permission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun refresh() {
        Loc.fetch(this) {
            val mgr = AppWidgetManager.getInstance(this)
            val ids = mgr.getAppWidgetIds(ComponentName(this, PrayerWidget::class.java))
            sendBroadcast(
                Intent(this, PrayerWidget::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        }
    }
}
