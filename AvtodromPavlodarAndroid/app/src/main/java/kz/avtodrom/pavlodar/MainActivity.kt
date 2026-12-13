package kz.avtodrom.pavlodar

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : ComponentActivity(), LocationListener {

    private lateinit var locationManager: LocationManager
    private lateinit var info: TextView
    private lateinit var status: TextView
    private lateinit var previewView: PreviewView

    private var tracking = false
    private var points = 0

    private var currentFile: File? = null
    private var writer: FileWriter? = null

    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: androidx.camera.video.Recording? = null

    private var selectedFile: File? = null
    private var selectedVideoFile: File? = null

    private val routesDir: File
        get() = File(filesDir, "routes")

    private val videosDir: File
        get() = File(
            getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                ?: filesDir,
            "AvtodromPavlodar"
        )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        locationManager =
            getSystemService(LOCATION_SERVICE) as LocationManager

        routesDir.mkdirs()
        videosDir.mkdirs()

        recoverRoutes()

        val scroll = ScrollView(this)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(20, 20, 20, 20)
        layout.gravity = Gravity.CENTER_HORIZONTAL

        val title = TextView(this)
        title.text = "АВТОДРОМ ПАВЛОДАР"
        title.textSize = 25f
        title.gravity = Gravity.CENTER
        layout.addView(title)

        status = TextView(this)
        status.text = "Камера и GPS: ожидание"
        status.textSize = 17f
        status.setPadding(0, 20, 0, 15)
        layout.addView(status)

        previewView = PreviewView(this)
        previewView.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(260)
        )
        layout.addView(previewView)

        info = TextView(this)
        info.text =
            "Координаты: нет данных\n" +
            "Скорость: 0 км/ч\n" +
            "Точность: —\n" +
            "Записано точек: 0"

        info.textSize = 17f
        info.setPadding(0, 20, 0, 20)
        layout.addView(info)

        val start = Button(this)
        start.text = "НАЧАТЬ ВИДЕО + GPS"
        layout.addView(start)

        val stop = Button(this)
        stop.text = "ОСТАНОВИТЬ И СОХРАНИТЬ"
        layout.addView(stop)

        val routes = Button(this)
        routes.text = "МОИ МАРШРУТЫ"
        layout.addView(routes)

        val videos = Button(this)
        videos.text = "МОИ ВИДЕО"
        layout.addView(videos)

        start.setOnClickListener {
            startCombinedRecording()
        }

        stop.setOnClickListener {
            stopCombinedRecording()
        }

        routes.setOnClickListener {
            showRoutes()
        }

        videos.setOnClickListener {
            showVideos()
        }

        scroll.addView(layout)
        setContentView(scroll)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun hasPermissions(): Boolean {
        return checkSelfPermission(
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED &&
        checkSelfPermission(
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestAppPermissions() {
        requestPermissions(
            arrayOf(
                Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            100
        )
    }

    private fun startCamera() {

        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({

            try {
                val cameraProvider = future.get()

                val preview = Preview.Builder().build()

                preview.setSurfaceProvider(
                    previewView.surfaceProvider
                )

                val recorderBuilder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(Quality.HD)
                    )

                val recorder = recorderBuilder.build()

                videoCapture =
                    VideoCapture.withOutput(recorder)

                cameraProvider.unbindAll()

                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    videoCapture
                )

                status.text = "Камера готова. GPS ожидает запуска"

            } catch (e: Exception) {
                status.text = "Ошибка камеры: ${e.message}"
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun startCombinedRecording() {

        if (!hasPermissions()) {
            requestAppPermissions()
            return
        }

        if (tracking || recording != null) {
            Toast.makeText(
                this,
                "Запись уже идёт",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (videoCapture == null) {
            startCamera()

            Toast.makeText(
                this,
                "Камера запускается. Нажмите ещё раз через секунду",
                Toast.LENGTH_LONG
            ).show()

            return
        }

        try {
            points = 0

            val time = SimpleDateFormat(
                "yyyy-MM-dd_HH-mm-ss",
                Locale.US
            ).format(Date())

            currentFile = File(
                routesDir,
                "route_$time.part"
            )

            writer = FileWriter(currentFile!!)

            writer?.write(
                """<?xml version="1.0" encoding="UTF-8"?>
<gpx version="1.1"
creator="Avtodrom Pavlodar"
xmlns="http://www.topografix.com/GPX/1/1">
<trk>
<name>Маршрут автодрома $time</name>
<trkseg>
"""
            )

            writer?.flush()

            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                1f,
                this
            )

            tracking = true

            val videoFile = File(
                videosDir,
                "autodrom_$time.mp4"
            )

            val outputOptions =
                FileOutputOptions.Builder(videoFile).build()

            recording = videoCapture!!
                .output
                .prepareRecording(this, outputOptions)
                .start(
                    ContextCompat.getMainExecutor(this)
                ) { event ->

                    if (event is VideoRecordEvent.Finalize) {

                        recording = null

                        if (event.hasError()) {
                            status.text =
                                "Ошибка видео: ${event.error}"
                        } else {
                            Toast.makeText(
                                this,
                                "Видео сохранено",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }

            status.text = "ИДЁТ ЗАПИСЬ ВИДЕО И GPS"

            Toast.makeText(
                this,
                "Запись началась!",
                Toast.LENGTH_SHORT
            ).show()

        } catch (e: Exception) {

            locationManager.removeUpdates(this)
            tracking = false

            closeWriter()

            currentFile = null

            status.text = "Ошибка запуска: ${e.message}"
        }
    }

    private fun stopCombinedRecording() {

        if (!tracking && recording == null) {
            Toast.makeText(
                this,
                "Запись не запущена",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (tracking) {

            locationManager.removeUpdates(this)
            tracking = false

            try {
                writer?.write(
                    "</trkseg>\n</trk>\n</gpx>"
                )

                writer?.flush()
                writer?.close()
                writer = null

                val file = currentFile

                if (file != null) {
                    val finalFile = File(
                        routesDir,
                        file.name.removeSuffix(".part") + ".gpx"
                    )

                    if (file.renameTo(finalFile)) {
                        status.text = "GPS-маршрут сохранён"
                    }
                }

                currentFile = null

            } catch (e: Exception) {
                status.text = "Ошибка GPS: ${e.message}"
                closeWriter()
            }
        }

        recording?.stop()

        Toast.makeText(
            this,
            "Остановка записи...",
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onLocationChanged(location: Location) {

        if (!tracking) return

        points++

        val speed = if (location.hasSpeed()) {
            location.speed * 3.6f
        } else {
            0f
        }

        info.text = String.format(
            Locale.US,
            "Широта: %.6f\n" +
            "Долгота: %.6f\n" +
            "Скорость: %.1f км/ч\n" +
            "Точность: %.1f м\n" +
            "Записано точек: %d",
            location.latitude,
            location.longitude,
            speed,
            location.accuracy,
            points
        )

        try {
            val formatter = SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                Locale.US
            )

            formatter.timeZone = TimeZone.getTimeZone("UTC")

            val time = formatter.format(Date(location.time))

            writer?.write(
                String.format(
                    Locale.US,
                    "<trkpt lat=\"%.7f\" lon=\"%.7f\">" +
                    "<ele>%.2f</ele>" +
                    "<time>%s</time>" +
                    "</trkpt>\n",
                    location.latitude,
                    location.longitude,
                    location.altitude,
                    time
                )
            )

            writer?.flush()

        } catch (e: Exception) {
            status.text = "Ошибка записи GPS: ${e.message}"
        }
    }

    private fun showRoutes() {

        val files = routesDir.listFiles {
            file -> file.extension == "gpx"
        }?.sortedByDescending {
            it.lastModified()
        } ?: emptyList()

        if (files.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("Сохранённых маршрутов пока нет")
                .setPositiveButton("ОК", null)
                .show()
            return
        }

        val names = files.map {
            it.name.removePrefix("route_")
                .removeSuffix(".gpx")
                .replace("_", " ")
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("МОИ МАРШРУТЫ")
            .setItems(names) { _, which ->
                exportRoute(files[which])
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun exportRoute(file: File) {

        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)

        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "application/gpx+xml"

        intent.putExtra(
            Intent.EXTRA_TITLE,
            file.name
        )

        selectedFile = file

        startActivityForResult(intent, 200)
    }

    private fun showVideos() {

        val files = videosDir.listFiles {
            file -> file.extension == "mp4"
        }?.sortedByDescending {
            it.lastModified()
        } ?: emptyList()

        if (files.isEmpty()) {
            AlertDialog.Builder(this)
                .setMessage("Сохранённых видео пока нет")
                .setPositiveButton("ОК", null)
                .show()
            return
        }

        val names = files.map {
            it.name
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("МОИ ВИДЕО")
            .setItems(names) { _, which ->
                exportVideo(files[which])
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun exportVideo(file: File) {

        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)

        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "video/mp4"

        intent.putExtra(
            Intent.EXTRA_TITLE,
            file.name
        )

        selectedVideoFile = file

        startActivityForResult(intent, 201)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(
            requestCode,
            resultCode,
            data
        )

        if (resultCode != RESULT_OK || data?.data == null) {
            return
        }

        try {

            val source = when (requestCode) {
                200 -> selectedFile
                201 -> selectedVideoFile
                else -> null
            }

            if (source == null) return

            contentResolver.openOutputStream(data.data!!)?.use {
                output ->

                source.inputStream().use {
                    input -> input.copyTo(output)
                }
            }

            Toast.makeText(
                this,
                "Файл экспортирован!",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {

            Toast.makeText(
                this,
                "Ошибка экспорта: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun recoverRoutes() {

        routesDir.listFiles {
            file -> file.extension == "part"
        }?.forEach { file ->

            try {
                FileWriter(file, true).use {
                    it.write("</trkseg>\n</trk>\n</gpx>")
                }

                file.renameTo(
                    File(
                        routesDir,
                        file.name.removeSuffix(".part") + ".gpx"
                    )
                )

            } catch (_: Exception) {
            }
        }
    }

    private fun closeWriter() {
        try {
            writer?.close()
        } catch (_: Exception) {
        }

        writer = null
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == 100) {

            if (hasPermissions()) {
                startCamera()

                status.text =
                    "Разрешения получены. Камера запускается"
            } else {
                status.text =
                    "Необходимо разрешить камеру и точный GPS"
            }
        }
    }

    override fun onProviderDisabled(provider: String) {
        status.text = "GPS отключён"
    }

    override fun onProviderEnabled(provider: String) {
        status.text = "GPS включён"
    }

    override fun onStatusChanged(
        provider: String?,
        statusValue: Int,
        extras: Bundle?
    ) {}

    override fun onDestroy() {
        if (tracking || recording != null) {
            stopCombinedRecording()
        }

        closeWriter()

        super.onDestroy()
    }
}