package kz.avtodrom.pavlodar

import android.app.Activity
import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.widget.*
import android.view.Gravity

class MainActivity : Activity(), LocationListener {

    private lateinit var locationManager: LocationManager
    private lateinit var info: TextView
    private lateinit var status: TextView
    private var tracking = false
    private var points = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(24, 24, 24, 24)
        layout.gravity = Gravity.CENTER_HORIZONTAL

        val title = TextView(this)
        title.text = "АВТОДРОМ ПАВЛОДАР"
        title.textSize = 25f
        title.gravity = Gravity.CENTER
        layout.addView(title)

        status = TextView(this)
        status.text = "GPS: ожидание запуска"
        status.textSize = 18f
        status.setPadding(0, 30, 0, 20)
        layout.addView(status)

        info = TextView(this)
        info.text = "Координаты: нет данных\nСкорость: 0 км/ч\nТочность: —\nЗаписано точек: 0"
        info.textSize = 18f
        info.setPadding(0, 20, 0, 30)
        layout.addView(info)

        val start = Button(this)
        start.text = "НАЧАТЬ ЗАПИСЬ GPS"
        layout.addView(start)

        val stop = Button(this)
        stop.text = "ОСТАНОВИТЬ"
        layout.addView(stop)

        start.setOnClickListener { startTracking() }
        stop.setOnClickListener { stopTracking() }

        setContentView(layout)
    }

    private fun startTracking() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ), 100
            )
            return
        }

        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                1f,
                this
            )
            tracking = true
            status.text = "GPS: запись траектории"
        } catch (e: Exception) {
            status.text = "Ошибка GPS: ${e.message}"
        }
    }

    private fun stopTracking() {
        locationManager.removeUpdates(this)
        tracking = false
        status.text = "GPS: запись остановлена"
    }

    override fun onLocationChanged(location: Location) {
        points++

        val speed = if (location.hasSpeed()) {
            location.speed * 3.6f
        } else 0f

        info.text = String.format(
            java.util.Locale.US,
            "Широта: %.6f\nДолгота: %.6f\nСкорость: %.1f км/ч\nТочность: %.1f м\nЗаписано точек: %d",
            location.latitude,
            location.longitude,
            speed,
            location.accuracy,
            points
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startTracking()
        } else {
            status.text = "Нет разрешения на GPS"
        }
    }

    override fun onProviderDisabled(provider: String) {
        status.text = "GPS отключён"
    }

    override fun onProviderEnabled(provider: String) {
        status.text = "GPS включён"
    }

    override fun onStatusChanged(provider: String?, statusValue: Int, extras: Bundle?) {}
}
