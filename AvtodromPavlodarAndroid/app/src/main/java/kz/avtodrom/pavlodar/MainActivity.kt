package kz.avtodrom.pavlodar
import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.xmlpull.v1.XmlPullParser
import android.util.Xml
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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity :
    ComponentActivity(),
    LocationListener,
    SensorEventListener {
    private lateinit var locationManager: LocationManager
    private lateinit var projectStore: AutodromProjectStore
    private lateinit var examSessionStore: ExamSessionStore
    private var activeAutodromProject: AutodromProject? = null
    private lateinit var info: TextView
    private lateinit var status: TextView
    private lateinit var previewView: PreviewView
    private lateinit var screenContainer: FrameLayout
    private lateinit var mainMenuView: View
    private lateinit var recordingView: View
    private lateinit var autodromMenuView: View
    private var activeProjectText: TextView? = null
    private lateinit var archiveMenuView: View
    private lateinit var practiceArchiveView: View
    private lateinit var examMenuView: View

    // Отдельный экран и камера практического экзамена
    private lateinit var examView: View
    private lateinit var examPreviewView: PreviewView
    private lateinit var examStatus: TextView
    private lateinit var examInfo: TextView
    private var examTimerText: TextView? = null
    private var examStageText: TextView? = null
    private var examScreenVisible = false
    private var recordingScreenVisible = false
    private var pendingRecordingStart = false
    private var onRecordingStarted: (() -> Unit)? = null
    private var autodromView: AutodromView? = null
    private var mapGpsActive = false
    private var gpsUpdatesActive = false
    private var tracking = false
    private var points = 0
    private var startRecordingButton: Button? = null
    private var stopRecordingButton: Button? = null

    // Таймер обычной записи занятия
    private val recordingTimerHandler = Handler(Looper.getMainLooper())
    private var recordingStartElapsed = 0L
    private var recordingTimerText: TextView? = null
    private var recordingTimerRunnable: Runnable? = null

    // Состояние практического экзамена
    private var examRunning = false
    private val examViolations = mutableListOf<ExamViolation>()
    private val examStageResults = mutableListOf<ExamStageResult>()
    private var examStartedAtEpochMs = 0L
    private var examStartElapsedMs = 0L
    private var examVideoStartElapsedMs = 0L
    private var examVideoPath: String? = null
    private var pendingExamSession: ExamSession? = null
    private var examGpxPath: String? = null
    private var currentStageStartElapsedMs = 0L
    private var currentExercise = 0
    private var examSeconds = 0
    private var exerciseStartTime = 0L
    private val exerciseTimes = mutableListOf<String>()
    private var exerciseTimingActive = false
    private var examErrors = 0
    private var examEducationalErrors = 0
    private var examOfficialErrors = 0
    private var examPenaltyPoints = 0
    private val activeOfficialExclusiveRules =
        mutableMapOf<String, Pair<Int, String>>()
    private val examErrorLog = mutableListOf<String>()
    private var examErrorText: TextView? = null
    private var examSpeedText: TextView? = null
    private var examStartButton: Button? = null
    private var examNextButton: Button? = null
    private var examErrorButton: Button? = null
    private var examOfficialViolationButton: Button? = null
    private var examFinishButton: Button? = null

    // Контроль превышения скорости
    private val speedLimit = 20f
    private val speedViolationDelay = 2000L
    private var speedOverLimitSince = 0L
    private var speedWarningPlayed = false
    private var speedViolationRegistered = false
    private var speedPenaltyIntervalsRegistered = 0

    // Звуковые сигналы
    private var toneGenerator: ToneGenerator? = null
    private lateinit var sensorManager: SensorManager
    private lateinit var gyroText: TextView
    private lateinit var accelText: TextView
    private var sensorDialog: AlertDialog? = null

    private fun getSensorStatus(): String {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        val sensors =
            listOf(
                Sensor.TYPE_GYROSCOPE to "Гироскоп",
                Sensor.TYPE_ACCELEROMETER to "Акселерометр",
                Sensor.TYPE_MAGNETIC_FIELD to "Магнитометр",
            )

        return sensors.joinToString("\n") { (type, name) ->
            val available = sensorManager.getDefaultSensor(type) != null
            "$name: ${if (available) "Доступен" else "Нет"}"
        }
    }

    private fun showSensorMonitor() {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        gyroText =
            TextView(this).apply {
                textSize = 18f
                text = "Гироскоп:\nX: 0.00\nY: 0.00\nZ: 0.00"
            }

        accelText =
            TextView(this).apply {
                textSize = 18f
                text = "Акселерометр:\nX: 0.00\nY: 0.00\nZ: 0.00"
            }

        val content =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(40, 30, 40, 20)
                addView(gyroText)
                addView(accelText)
            }

        sensorDialog =
            AlertDialog
                .Builder(this)
                .setTitle("МОНИТОР ДАТЧИКОВ")
                .setView(content)
                .setPositiveButton("ЗАКРЫТЬ", null)
                .create()

        sensorDialog?.setOnDismissListener {
            if (!tracking) {
                sensorManager.unregisterListener(this)
            }
        }

        sensorDialog?.show()

        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
            sensorManager.registerListener(
                this,
                it,
                SensorManager.SENSOR_DELAY_UI,
            )
        }

        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager.registerListener(
                this,
                it,
                SensorManager.SENSOR_DELAY_UI,
            )
        }
    }

    private var previousLocation: Location? = null
    private var latestLocation: Location? = null
    private val surveyLocations = mutableListOf<Location>()
    private var surveyPointName: String? = null
    private var surveyProgressText: TextView? = null
    private var surveyDialog: AlertDialog? = null
    private var surveyProgressBar: ProgressBar? = null
    private val boundaryPoints =
        arrayOf(
            "Северо-западный угол",
            "Северо-восточный угол",
            "Юго-восточный угол",
            "Юго-западный угол",
        )

    private val roadControlPoints =
        arrayOf(
            "ДОРОГА — Верхний левый поворот",
            "ДОРОГА — Верхний правый поворот",
            "ДОРОГА — Нижний правый поворот",
            "ДОРОГА — Нижний левый поворот",
        )

    private val markingPoints =
        arrayOf(
            "Старт — начало",
            "Старт — конец",
            "Железнодорожный переезд — начало",
            "Железнодорожный переезд — конец",
            "Эстакада — начало",
            "Эстакада — конец",
            "Повороты на 90° — начало",
            "Повороты на 90° — конец",
            "Змейка — начало",
            "Змейка — конец",
            "Перекрёсток со светофором — начало",
            "Перекрёсток со светофором — конец",
            "Заезд задним ходом — начало",
            "Заезд задним ходом — конец",
            "Параллельная парковка — начало",
            "Параллельная парковка — конец",
            "Пешеходный переход — начало",
            "Пешеходный переход — конец",
        )

    private val objectPoints =
        arrayOf(
            "Железнодорожный путь — край 1",
            "Железнодорожный путь — край 2",
            "Светофор — автомобильный",
            "Светофор — пешеходный",
            "Пешеходный переход — линия 1",
            "Пешеходный переход — линия 2",
            "Дорожная разметка — дополнительная точка",
        )
    private var calculatedSpeed = 0f
    private var currentFile: File? = null
    private var writer: FileWriter? = null
    private var sensorFile: File? = null
    private var sensorWriter: FileWriter? = null

    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: androidx.camera.video.Recording? = null

    private var selectedFile: File? = null
    private var selectedVideoFile: File? = null
    private var selectedSensorFile: File? = null

    // Отдельная запись и анализ дорожного полотна
    private var roadRecordingActive = false
    private var pendingRoadRecordingStart = false
    private var roadRecordingDirectory: File? = null
    private var roadTrackFile: File? = null
    private var roadTrackWriter: FileWriter? = null
    private var roadVideoFile: File? = null
    private var roadStopRequested = false
    private var roadGpsSaved = false
    private var roadVideoSaved = false

    private val routesDir: File
        get() = File(filesDir, "routes")

    private val videosDir: File
        get() =
            File(
                getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                    ?: filesDir,
                "AvtodromPavlodar",
            )

    private val examRoutesDir: File
        get() = File(filesDir, "Exams/routes")

    private val examSensorsDir: File
        get() = File(filesDir, "Exams/sensors")

    private val examVideosDir: File
        get() =
            File(
                getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                    ?: filesDir,
                "Exams/videos",
            )

    private fun showMainMenu() {
        recordingScreenVisible = false
        examScreenVisible = false
        screenContainer.removeAllViews()
        screenContainer.addView(mainMenuView)
    }

    private fun handleAppBack() {
        if (examRunning || tracking || recording != null || roadRecordingActive ||
            pendingRecordingStart || pendingRoadRecordingStart
        ) {
            Toast.makeText(
                this,
                "Сначала остановите запись и сохраните данные",
                Toast.LENGTH_LONG,
            ).show()
            return
        }

        if (recordingScreenVisible ||
            screenContainer.childCount > 0 &&
            screenContainer.getChildAt(0) !== mainMenuView
        ) {
            showMainMenu()
        } else {
            finish()
        }
    }

    @Deprecated("Используется для совместимости с системной кнопкой Назад")
    override fun onBackPressed() {
        handleAppBack()
    }

    private fun showRecordingScreen() {
        examScreenVisible = false
        recordingScreenVisible = true
        screenContainer.removeAllViews()
        screenContainer.addView(recordingView)

        if (hasPermissions()) {
            status.text = "Камера запускается. GPS ожидает начала записи"
            startCamera()
        } else {
            status.text = "Для предварительного просмотра разрешите доступ к камере и GPS"
            requestAppPermissions()
        }
    }

    private fun updateActiveProjectText() {
        activeProjectText?.text =
            activeAutodromProject?.let { "Активный автодром: ${it.name}" }
                ?: "Активный автодром: не выбран"
    }

    private fun showRoadRecordingDialog() {
        val project = activeAutodromProject

        if (project == null) {
            Toast.makeText(
                this,
                "Сначала выберите автодром",
                Toast.LENGTH_LONG,
            ).show()
            showAutodromProjectsDialog()
            return
        }

        val message =
            TextView(this).apply {
                text =
                    "Автодром: ${project.name}\\n\\n" +
                    "Запись сохранит GPS-трек и видео " +
                    "в отдельной папке этого автодрома."
                textSize = 16f
                setPadding(24, 20, 24, 20)
            }

        AlertDialog.Builder(this)
            .setTitle("ЗАПИСЬ И АНАЛИЗ ДОРОГИ")
            .setView(message)
            .setPositiveButton("НАЧАТЬ ЗАПИСЬ ДОРОГИ") { _, _ ->
                startRoadRecording()
            }
            .setNegativeButton("ОСТАНОВИТЬ И СОХРАНИТЬ") { _, _ ->
                stopRoadRecording()
            }
            .setNeutralButton("ЗАКРЫТЬ", null)
            .show()
    }

    private fun showAutodromMenu() {
        recordingScreenVisible = false
        updateActiveProjectText()
        screenContainer.removeAllViews()
        screenContainer.addView(autodromMenuView)
    }

    private fun showArchiveMenu() {
        recordingScreenVisible = false
        screenContainer.removeAllViews()
        screenContainer.addView(archiveMenuView)
    }

    private fun showExamMenu() {
        examScreenVisible = false
        recordingScreenVisible = false
        screenContainer.removeAllViews()
        screenContainer.addView(examMenuView)
    }

    private fun showExamScreen() {
        recordingScreenVisible = false
        examScreenVisible = true
        screenContainer.removeAllViews()
        screenContainer.addView(examView)

        if (hasPermissions()) {
            examStatus.text = "● КАМЕРА: ЗАПУСКАЕТСЯ     ● GPS: ОЖИДАНИЕ"
            videoCapture = null
            startCamera()
        } else {
            examStatus.text = "Разрешите доступ к камере и GPS"
            requestAppPermissions()
        }
    }

    private fun showPracticeArchiveMenu() {
        recordingScreenVisible = false
        screenContainer.removeAllViews()
        screenContainer.addView(practiceArchiveView)
    }

    private fun createSectionLayout(titleText: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.rgb(243, 246, 250))

            val header =
                LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(18), dp(24), dp(18), dp(24))
                    background =
                        android.graphics.drawable.GradientDrawable().apply {
                            setColor(Color.rgb(23, 45, 70))
                            cornerRadius = dp(20).toFloat()
                        }
                }

            val title =
                TextView(this@MainActivity).apply {
                    text = titleText
                    textSize = if (titleText == "DrivePro") 30f else 23f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
            header.addView(
                title,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )

            val subtitle =
                TextView(this@MainActivity).apply {
                    text =
                        if (titleText == "DrivePro") {
                            "СИСТЕМА ОБУЧЕНИЯ И КОНТРОЛЯ ВОЖДЕНИЯ"
                        } else {
                            "DRIVEPRO"
                        }
                    textSize = 12f
                    setTextColor(Color.rgb(205, 220, 235))
                    gravity = Gravity.CENTER
                    setPadding(0, dp(8), 0, 0)
                }
            header.addView(subtitle)

            addView(
                header,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(24)
                },
            )
        }
    }

    private fun addMenuButton(
        layout: LinearLayout,
        text: String,
        onClick: () -> Unit,
    ): Button {
        val button =
            Button(this).apply {
                this.text = text
                textSize = 16f
                setTextColor(Color.WHITE)
                isAllCaps = false
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                minHeight = dp(58)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.rgb(36, 91, 145))
                        cornerRadius = dp(14).toFloat()
                    }
                setOnClickListener { onClick() }
            }

        layout.addView(
            button,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(12)
            },
        )
        return button
    }

    private fun addMenuCard(
        parent: LinearLayout,
        symbol: String,
        titleText: String,
        subtitleText: String,
        onClick: () -> Unit,
    ) {
        val card =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(14), dp(10), dp(14))
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = dp(18).toFloat()
                        setStroke(dp(1), Color.rgb(220, 230, 240))
                    }
                isClickable = true
                isFocusable = true
                contentDescription = "$titleText. $subtitleText"
                setOnClickListener { onClick() }
            }

        val icon =
            TextView(this).apply {
                text = symbol
                textSize = 34f
                gravity = Gravity.CENTER
            }
        card.addView(icon)

        val title =
            TextView(this).apply {
                text = titleText
                textSize = 15f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(23, 45, 70))
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(4))
            }
        card.addView(title)

        val subtitle =
            TextView(this).apply {
                text = subtitleText
                textSize = 12f
                setTextColor(Color.rgb(90, 105, 120))
                gravity = Gravity.CENTER
            }
        card.addView(subtitle)

        parent.addView(
            card,
            LinearLayout.LayoutParams(
                0,
                dp(145),
                1f,
            ).apply {
                marginStart = dp(5)
                marginEnd = dp(5)
                bottomMargin = dp(10)
            },
        )
    }

    private fun addMenuCardRow(parent: LinearLayout) {
        // Используется для построения строк карточек.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        locationManager =
            getSystemService(LOCATION_SERVICE) as LocationManager

        projectStore = AutodromProjectStore(this)
        examSessionStore = ExamSessionStore(this)
        val savedProjectId = projectStore.loadActiveProjectId()
        activeAutodromProject =
            projectStore.loadAll().firstOrNull { it.id == savedProjectId }

        routesDir.mkdirs()
        videosDir.mkdirs()
        recoverRoutes()

        screenContainer = FrameLayout(this)

        // Главный экран DrivePro
        val mainLayout = createSectionLayout("DrivePro")

        val firstRow = LinearLayout(this)
        firstRow.orientation = LinearLayout.HORIZONTAL
        addMenuCard(
            firstRow,
            "🎥",
            "ЗАПИСЬ ЗАНЯТИЯ",
            "Видео и GPS-маршрут",
        ) {
            showRecordingScreen()
        }
        addMenuCard(
            firstRow,
            "🗺️",
            "АВТОДРОМ",
            "Схема и разметка",
        ) {
            showAutodromMenu()
        }
        mainLayout.addView(firstRow)

        val secondRow = LinearLayout(this)
        secondRow.orientation = LinearLayout.HORIZONTAL
        addMenuCard(
            secondRow,
            "✓",
            "ЭКЗАМЕН",
            "Проверка упражнений",
        ) {
            showExamMenu()
        }
        addMenuCard(
            secondRow,
            "📁",
            "АРХИВ",
            "Видео и маршруты",
        ) {
            showArchiveMenu()
        }
        mainLayout.addView(secondRow)

        mainMenuView =
            ScrollView(this).apply {
                addView(mainLayout)
            }

        // Экран записи занятия DrivePro
        val recordingLayout = createSectionLayout("ЗАПИСЬ ЗАНЯТИЯ")

        addMenuButton(recordingLayout, "← НАЗАД") {
            if (tracking || recording != null) {
                Toast.makeText(
                    this,
                    "Сначала остановите запись",
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                showMainMenu()
            }
        }

        status =
            TextView(this).apply {
                text = "● КАМЕРА: ОЖИДАНИЕ     ● GPS: ОЖИДАНИЕ"
                textSize = 15f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(23, 45, 70))
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(14), dp(12), dp(14))
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = dp(14).toFloat()
                    }
            }
        recordingLayout.addView(
            status,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(12)
            },
        )

        previewView =
            PreviewView(this).apply {
                layoutParams =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(260),
                    )
                clipToOutline = true
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.BLACK)
                        cornerRadius = dp(18).toFloat()
                    }
            }
        recordingLayout.addView(previewView)

        recordingTimerText =
            TextView(this).apply {
                text = "00:00:00"
                textSize = 30f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(23, 45, 70))
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(14), dp(12), dp(14))
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = dp(16).toFloat()
                    }
            }
        recordingLayout.addView(
            recordingTimerText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(12)
            },
        )

        info =
            TextView(this).apply {
                text = "Координаты: нет данных\\n" +
                    "Скорость: 0 км/ч\\n" +
                    "Точность: —\\n" +
                    "Записано точек: 0"
                textSize = 16f
                setTextColor(Color.rgb(23, 45, 70))
                setPadding(dp(16), dp(18), dp(16), dp(18))
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = dp(16).toFloat()
                    }
            }
        recordingLayout.addView(
            info,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            },
        )

        startRecordingButton =
            addMenuButton(recordingLayout, "▶  НАЧАТЬ ВИДЕО + GPS") {
                startCombinedRecording()
            }

        stopRecordingButton =
            addMenuButton(recordingLayout, "■  ОСТАНОВИТЬ И СОХРАНИТЬ") {
                stopCombinedRecording()
            }.apply {
                visibility = View.GONE
            }

        addMenuButton(recordingLayout, "ДИАГНОСТИКА УСТРОЙСТВА") {
            showSensorMonitor()
        }

        recordingView =
            ScrollView(this).apply {
                addView(recordingLayout)
            }

        // Самостоятельный раздел «Экзамен»
        val examLayout = createSectionLayout("ЭКЗАМЕН")

        addMenuButton(examLayout, "← НАЗАД") {
            showMainMenu()
        }

        addMenuButton(examLayout, "НОВЫЙ ЭКЗАМЕН") {
            showExamDialog()
        }

        addMenuButton(examLayout, "ИСТОРИЯ ЭКЗАМЕНОВ") {
            showExamHistory()
        }

        examMenuView =
            ScrollView(this).apply {
                addView(examLayout)
            }

        // Самостоятельный экран прохождения экзамена
        val examRunLayout = createSectionLayout("ПРАКТИЧЕСКИЙ ЭКЗАМЕН")

        addMenuButton(examRunLayout, "← В МЕНЮ ЭКЗАМЕНА") {
            if (examRunning || tracking || recording != null) {
                Toast.makeText(
                    this,
                    "Сначала завершите экзамен",
                    Toast.LENGTH_LONG,
                ).show()
            } else {
                showExamMenu()
            }
        }

        examStatus = TextView(this).apply {
            text = "● КАМЕРА: ОЖИДАНИЕ     ● GPS: ОЖИДАНИЕ"
            textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(23, 45, 70))
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(14), dp(12), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(14).toFloat()
            }
        }
        examRunLayout.addView(examStatus)

        examPreviewView = PreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(240),
            ).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(18).toFloat()
            }
        }
        examRunLayout.addView(examPreviewView)

        examTimerText = TextView(this).apply {
            text = "Время экзамена: 00:00"
            textSize = 26f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(23, 45, 70))
            setPadding(dp(12), dp(14), dp(12), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(16).toFloat()
            }
        }
        examRunLayout.addView(examTimerText)

        examStageText = TextView(this).apply {
            text = "Этап 1 из 12"
            textSize = 21f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(23, 45, 70))
            setPadding(dp(12), dp(16), dp(12), dp(16))
        }
        examRunLayout.addView(examStageText)

        examSpeedText = TextView(this).apply {
            text = "НОРМА | Скорость: 0 км/ч | Лимит: 20 км/ч"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(0, 140, 0))
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        examRunLayout.addView(examSpeedText)

        examErrorText = TextView(this).apply {
            text = "Ошибки: 0"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(23, 45, 70))
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        examRunLayout.addView(examErrorText)

        examInfo = TextView(this).apply {
            text = "Широта: —\nДолгота: —\nТочность GPS: —\nЗаписано точек: 0"
            textSize = 15f
            setTextColor(Color.rgb(23, 45, 70))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(16).toFloat()
            }
        }
        examRunLayout.addView(examInfo)

        fun createExamActionButton(label: String): Button {
            return Button(this).apply {
                text = label
                textSize = 15f
                setTextColor(Color.WHITE)
                isAllCaps = false
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                minHeight = dp(58)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.rgb(36, 91, 145))
                    cornerRadius = dp(14).toFloat()
                }
                examRunLayout.addView(
                    this,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = dp(10)
                    },
                )
            }
        }

        examStartButton = createExamActionButton("▶ НАЧАТЬ ЭКЗАМЕН")
        examNextButton = createExamActionButton("СЛЕДУЮЩЕЕ УПРАЖНЕНИЕ").apply {
            isEnabled = false
        }
        examErrorButton = createExamActionButton("ЗАФИКСИРОВАТЬ ОШИБКУ").apply {
            isEnabled = false
        }
        examOfficialViolationButton =
            createExamActionButton("ОФИЦИАЛЬНОЕ НАРУШЕНИЕ").apply {
                isEnabled = false
            }
        examFinishButton = createExamActionButton("■ ЗАВЕРШИТЬ ЭКЗАМЕН").apply {
            isEnabled = false
        }

        examView = ScrollView(this).apply {
            addView(examRunLayout)
        }

        // Раздел «Автодром»
        val autodromLayout = createSectionLayout("АВТОДРОМ")

        addMenuButton(autodromLayout, "НАЗАД") {
            showMainMenu()
        }

        activeProjectText =
            TextView(this).apply {
                textSize = 18f
                setPadding(0, 8, 0, 20)
                gravity = Gravity.CENTER
            }
        autodromLayout.addView(activeProjectText)

        addMenuButton(autodromLayout, "МОИ АВТОДРОМЫ") {
            showAutodromProjectsDialog()
        }

        addMenuButton(autodromLayout, "ИЗОБРАЖЕНИЯ АВТОДРОМА") {
            showAutodromImagesDialog()
        }

        addMenuButton(autodromLayout, "СХЕМА АВТОДРОМА") {
            showAutodromMapDialog()
        }

        addMenuButton(autodromLayout, "РАЗМЕТКА АВТОДРОМА") {
            showAutodromMarkingDialog()
        }

        addMenuButton(autodromLayout, "ДАННЫЕ И ЭКСПОРТ") {
            showAutodromDataExportDialog()
        }

        addMenuButton(autodromLayout, "ЗАПИСЬ И АНАЛИЗ ДОРОГИ") {
            showRoadRecordingDialog()
        }

        autodromMenuView =
            ScrollView(this).apply {
                addView(autodromLayout)
            }

        // Раздел «Архив»
        val archiveLayout = createSectionLayout("АРХИВ")

        addMenuButton(archiveLayout, "НАЗАД") {
            showMainMenu()
        }

        addMenuButton(archiveLayout, "АРХИВ ПРАКТИКИ") {
            showPracticeArchiveMenu()
        }

        addMenuButton(archiveLayout, "АРХИВ ЭКЗАМЕНОВ") {
            showExamHistory()
        }

        archiveMenuView =
            ScrollView(this).apply {
                addView(archiveLayout)
            }

        // Самостоятельный архив практических занятий
        val practiceArchiveLayout = createSectionLayout("АРХИВ ПРАКТИКИ")

        addMenuButton(practiceArchiveLayout, "НАЗАД") {
            showArchiveMenu()
        }

        addMenuButton(practiceArchiveLayout, "ПОЕЗДКИ И ЗАПИСИ") {
            showArchive()
        }

        practiceArchiveView =
            ScrollView(this).apply {
                addView(practiceArchiveLayout)
            }

        setContentView(screenContainer)
        showMainMenu()
        startGpsForScreen()

        screenContainer.post {
            showAutodromProjectsDialog()
        }
    }

    private fun showAutodromProjectsDialog() {
        val projects = projectStore.loadAll()

        val root =
            android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(dp(20), dp(20), dp(20), dp(16))
                setBackgroundColor(Color.rgb(242, 246, 252))
            }

        val header =
            TextView(this).apply {
                text = "ВЫБОР АВТОДРОМА"
                textSize = 22f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(24), dp(12), dp(24))
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.rgb(25, 48, 75))
                        cornerRadius = dp(20).toFloat()
                    }
            }
        root.addView(
            header,
            android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(16)
            },
        )

        val subtitle =
            TextView(this).apply {
                text = "Выберите площадку для работы"
                textSize = 15f
                setTextColor(Color.rgb(80, 96, 115))
                setPadding(dp(4), dp(4), dp(4), dp(12))
            }
        root.addView(subtitle)

        val list =
            android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
            }

        val dialog =
            AlertDialog.Builder(this)
                .setView(root)
                .create()

        projects.forEach { project ->
            val isActive = project.id == activeAutodromProject?.id

            val item =
                TextView(this).apply {
                    text =
                        if (isActive) {
                            "✓  ${project.name}\n     АКТИВНЫЙ АВТОДРОМ"
                        } else {
                            "    ${project.name}\n     Выбрать этот автодром"
                        }
                    textSize = 17f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setTextColor(
                        if (isActive) Color.WHITE else Color.rgb(25, 48, 75),
                    )
                    setPadding(dp(18), dp(18), dp(18), dp(18))
                    background =
                        android.graphics.drawable.GradientDrawable().apply {
                            setColor(
                                if (isActive) Color.rgb(38, 96, 145) else Color.WHITE,
                            )
                            cornerRadius = dp(16).toFloat()
                            setStroke(
                                dp(1),
                                if (isActive) Color.rgb(38, 96, 145) else Color.rgb(220, 229, 239),
                            )
                        }
                    isClickable = true
                    setOnClickListener {
                        val selectedProject = project

                        if (selectedProject.name.equals("Павлодар", ignoreCase = true)) {
                            if (selectedProject.boundaryPoints.isEmpty()) {
                                selectedProject.boundaryPoints.addAll(
                                    listOf(
                                        AutodromPoint("Северо-западный угол", 52.297454, 77.050218, 0f),
                                        AutodromPoint("Северо-восточный угол", 52.297501, 77.056974, 0f),
                                        AutodromPoint("Юго-восточный угол", 52.295707, 77.056994, 0f),
                                        AutodromPoint("Юго-западный угол", 52.295672, 77.050259, 0f),
                                    ),
                                )
                            }

                            val oldRoadPoints =
                                listOf(
                                    52.297390 to 77.050344,
                                    52.297419 to 77.056881,
                                    52.295849 to 77.056896,
                                    52.295791 to 77.050360,
                                )

                            val isOldRoadPoints =
                                selectedProject.roadPoints.size == 4 &&
                                    selectedProject.roadPoints.zip(oldRoadPoints).all { (point, old) ->
                                        point.latitude == old.first && point.longitude == old.second
                                    }

                            if (selectedProject.roadPoints.isEmpty() || isOldRoadPoints) {
                                selectedProject.roadPoints.clear()
                                selectedProject.roadPoints.addAll(
                                    listOf(
                                        AutodromPoint("Верхняя левая вершина дороги", 52.297346, 77.050398, 0f),
                                        AutodromPoint("Верхняя правая вершина дороги", 52.297416, 77.056786, 0f),
                                        AutodromPoint("Нижняя правая вершина дороги", 52.295861, 77.056839, 0f),
                                        AutodromPoint("Нижняя левая вершина дороги", 52.295795, 77.050480, 0f),
                                    ),
                                )
                            }

                            projectStore.save(selectedProject)
                        }

                        activeAutodromProject = selectedProject
                        projectStore.saveActiveProjectId(selectedProject.id)
                        updateActiveProjectText()
                        dialog.dismiss()

                        Toast.makeText(
                            this@MainActivity,
                            if (
                                selectedProject.name.equals("Павлодар", ignoreCase = true) &&
                                selectedProject.boundaryPoints.size == 4
                            ) {
                                "Выбран автодром «Павлодар». Предварительные границы загружены."
                            } else {
                                "Выбран автодром: ${selectedProject.name}"
                            },
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }

            list.addView(
                item,
                android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(10)
                },
            )
        }

        if (projects.isEmpty()) {
            val empty =
                TextView(this).apply {
                    text = "Автодромов пока нет.\nСоздайте первый проект."
                    textSize = 16f
                    gravity = Gravity.CENTER
                    setTextColor(Color.rgb(80, 96, 115))
                    setPadding(dp(16), dp(28), dp(16), dp(28))
                }
            list.addView(empty)
        }

        val scroll =
            android.widget.ScrollView(this).apply {
                isFillViewport = true
                addView(list)
            }

        root.addView(
            scroll,
            android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(300),
            ),
        )

        fun makeDialogButton(
            textValue: String,
            backgroundColor: Int,
            textColor: Int,
            action: () -> Unit,
        ): TextView {
            return TextView(this).apply {
                text = textValue
                textSize = 15f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(textColor)
                setPadding(dp(12), dp(16), dp(12), dp(16))
                background =
                    android.graphics.drawable.GradientDrawable().apply {
                        setColor(backgroundColor)
                        cornerRadius = dp(14).toFloat()
                    }
                isClickable = true
                setOnClickListener { action() }
            }
        }

        val buttons =
            android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }

        val createButton =
            makeDialogButton(
                "＋ СОЗДАТЬ НОВЫЙ",
                Color.rgb(38, 96, 145),
                Color.WHITE,
            ) {
                dialog.dismiss()
                showCreateAutodromDialog()
            }

        val closeButton =
            makeDialogButton(
                "ЗАКРЫТЬ",
                Color.WHITE,
                Color.rgb(25, 48, 75),
            ) {
                dialog.dismiss()
            }

        buttons.addView(
            createButton,
            android.widget.LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            ).apply {
                rightMargin = dp(6)
            },
        )
        buttons.addView(
            closeButton,
            android.widget.LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            ).apply {
                leftMargin = dp(6)
            },
        )

        root.addView(
            buttons,
            android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(14)
            },
        )

        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    private fun showCreateAutodromDialog() {
        val input =
            android.widget.EditText(this).apply {
                hint = "Название автодрома"
                setSingleLine(true)
            }

        AlertDialog.Builder(this)
            .setTitle("НОВЫЙ АВТОДРОМ")
            .setMessage("Введите название нового проекта:")
            .setView(input)
            .setPositiveButton("СОЗДАТЬ") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isBlank()) {
                    Toast.makeText(
                        this,
                        "Введите название автодрома",
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@setPositiveButton
                }

                val project =
                    AutodromProject(
                        id = java.util.UUID.randomUUID().toString(),
                        name = name,
                    )

                projectStore.save(project)
                activeAutodromProject = project
                projectStore.saveActiveProjectId(project.id)
                updateActiveProjectText()

                Toast.makeText(
                    this,
                    "Создан автодром: $name",
                    Toast.LENGTH_LONG,
                ).show()
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    private fun showAutodromImagesDialog() {
        val project = activeAutodromProject

        if (project == null) {
            Toast.makeText(
                this,
                "Сначала выберите автодром",
                Toast.LENGTH_LONG,
            ).show()
            showAutodromProjectsDialog()
            return
        }

        val options =
            arrayOf(
                "ЗАГРУЗИТЬ ОБЫЧНУЮ СХЕМУ",
                "ЗАГРУЗИТЬ СПУТНИКОВЫЙ СНИМОК",
                "ДОБАВИТЬ ФОТОГРАФИЮ",
            )

        AlertDialog.Builder(this)
            .setTitle("ИЗОБРАЖЕНИЯ: ${project.name}")
            .setItems(options) { _, which ->
                val requestCode =
                    when (which) {
                        0 -> 205
                        1 -> 206
                        else -> 207
                    }
                openAutodromImagePicker(requestCode)
            }
            .setNegativeButton("ЗАКРЫТЬ", null)
            .show()
    }

    private fun openAutodromImagePicker(requestCode: Int) {
        val intent =
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }

        startActivityForResult(intent, requestCode)
    }

    private fun showAutodromMapDialog() {
        val options =
            arrayOf(
                "ОБЫЧНАЯ СХЕМА",
                "СПУТНИКОВАЯ КАРТА",
            )

        AlertDialog.Builder(this)
            .setTitle("СХЕМА АВТОДРОМА")
            .setItems(options) { _, which ->
                val mode =
                    if (which == 1) {
                        AutodromMapMode.SATELLITE
                    } else {
                        AutodromMapMode.SCHEME
                    }

                showAutodromMap(mode)
            }
            .setNegativeButton("НАЗАД", null)
            .show()
    }

    private fun showRecordedRoute(route: File) {
        val points = readRecordedRoute(route)

        if (points.size < 2) {
            Toast.makeText(
                this,
                "Недостаточно GPS-точек для просмотра маршрута",
                Toast.LENGTH_LONG,
            ).show()
            return
        }

        val project = activeAutodromProject
        if (project == null) {
            Toast.makeText(
                this,
                "Сначала выберите автодром",
                Toast.LENGTH_LONG,
            ).show()
            showAutodromProjectsDialog()
            return
        }

        val boundaryNames =
            listOf(
                "Северо-западный угол",
                "Северо-восточный угол",
                "Юго-восточный угол",
                "Юго-западный угол",
            )

        val boundary =
            boundaryNames.mapNotNull { name ->
                project.boundaryPoints.find { it.name == name }
            }

        if (boundary.size != 4) {
            Toast.makeText(
                this,
                "У выбранного автодрома не заданы четыре угловые точки границ",
                Toast.LENGTH_LONG,
            ).show()
            return
        }

        val minLat = boundary.minOf { it.latitude }
        val maxLat = boundary.maxOf { it.latitude }
        val minLon = boundary.minOf { it.longitude }
        val maxLon = boundary.maxOf { it.longitude }

        val tolerance = 0.0005
        val pointsInside =
            points.count { point ->
                point.latitude >= minLat - tolerance &&
                    point.latitude <= maxLat + tolerance &&
                    point.longitude >= minLon - tolerance &&
                    point.longitude <= maxLon + tolerance
            }

        if (pointsInside < points.size * 0.8) {
            Toast.makeText(
                this,
                "Маршрут находится вне границ выбранного автодрома. " +
                    "Проверьте выбранный проект и GPS-запись.",
                Toast.LENGTH_LONG,
            ).show()
            return
        }

        val options =
            arrayOf(
                "ОБЫЧНАЯ СХЕМА",
                "СПУТНИКОВАЯ КАРТА",
            )

        AlertDialog.Builder(this)
            .setTitle("ПРОСМОТР GPS-МАРШРУТА")
            .setItems(options) { _, which ->
                val mode =
                    if (which == 1) {
                        AutodromMapMode.SATELLITE
                    } else {
                        AutodromMapMode.SCHEME
                    }

                val mapView = AutodromView(this, mode, project)
                mapView.setRecordedRoute(points)

                val container = LinearLayout(this)
                container.addView(
                    mapView,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(360),
                    ),
                )

                AlertDialog.Builder(this)
                    .setTitle(
                        if (mode == AutodromMapMode.SATELLITE) {
                            "GPS-МАРШРУТ — СПУТНИК"
                        } else {
                            "GPS-МАРШРУТ — СХЕМА"
                        },
                    )
                    .setView(container)
                    .setPositiveButton("ЗАКРЫТЬ", null)
                    .show()
            }
            .setNegativeButton("НАЗАД", null)
            .show()
    }

    private fun showAutodromMap(mode: AutodromMapMode) {
        val project = activeAutodromProject
        if (project == null) {
            Toast.makeText(this, "Сначала выберите автодром", Toast.LENGTH_LONG).show()
            showAutodromProjectsDialog()
            return
        }

        val mapView = AutodromView(this, mode, project)
        autodromView = mapView

        if (mode == AutodromMapMode.SATELLITE) {
            if (checkSelfPermission(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    val lastLocation =
                        locationManager.getLastKnownLocation(
                            LocationManager.GPS_PROVIDER,
                        ) ?: locationManager.getLastKnownLocation(
                            LocationManager.NETWORK_PROVIDER,
                        )

                    if (lastLocation != null) {
                        mapView.updateLocation(
                            lastLocation.latitude,
                            lastLocation.longitude,
                            if (lastLocation.hasSpeed()) {
                                lastLocation.speed * 3.6f
                            } else {
                                0f
                            },
                            lastLocation.accuracy,
                        )
                    }

                    if (!gpsUpdatesActive) {
                        locationManager.requestLocationUpdates(
                            LocationManager.GPS_PROVIDER,
                            1000L,
                            0f,
                            this,
                        )
                        gpsUpdatesActive = true
                    }

                    mapGpsActive = true
                } catch (e: SecurityException) {
                    status.text = "Нет разрешения на GPS"
                } catch (e: Exception) {
                    status.text = "Ошибка GPS: ${e.message}"
                }
            } else {
                requestAppPermissions()
            }
        }

        val container = LinearLayout(this)
        container.addView(
            mapView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(360),
            ),
        )

        val title =
            if (mode == AutodromMapMode.SATELLITE) {
                "СПУТНИКОВАЯ КАРТА"
            } else {
                "СХЕМА АВТОДРОМА"
            }

        val dialog =
            AlertDialog
                .Builder(this)
                .setTitle(title)
                .setView(container)
                .setPositiveButton("ЗАКРЫТЬ", null)
                .create()

        dialog.setOnDismissListener {
            autodromView = null
            mapGpsActive = false
            if (!tracking) {
                startGpsForScreen()
            }
        }

        dialog.show()
    }

    private fun showExamDialog() {
        val exercises =
            ExamRoute.stages.mapIndexed { index, stage ->
                "${index + 1}. ${stage.title.uppercase(Locale.getDefault())}"
            }.toTypedArray()

        currentExercise = 0

        examRunning = false
        examSeconds = 0
        examErrors = 0
        examEducationalErrors = 0
        examOfficialErrors = 0
        examPenaltyPoints = 0
        examErrorLog.clear()
        activeOfficialExclusiveRules.clear()

        speedOverLimitSince = 0L
        speedWarningPlayed = false
        speedViolationRegistered = false
        speedPenaltyIntervalsRegistered = 0

        val handler = Handler(Looper.getMainLooper())

        val timer = examTimerText ?: error("Не создан examTimerText")
        timer.text = "Время экзамена: 00:00"

        val exerciseText = examStageText ?: error("Не создан examStageText")
        exerciseText.text = "Этап 1 из ${exercises.size}\n${exercises[currentExercise]}"

        val errorText = examErrorText ?: error("Не создан examErrorText")
        errorText.text = "Ошибки: 0"

        val speedText = examSpeedText ?: error("Не создан examSpeedText")
        speedText.text = "НОРМА | Скорость: 0 км/ч | Лимит: 20 км/ч"

        val startButton = examStartButton ?: error("Не создан examStartButton")
        val nextButton = examNextButton ?: error("Не создан examNextButton")
        val errorButton = examErrorButton ?: error("Не создан examErrorButton")
        val officialViolationButton =
            examOfficialViolationButton ?: error("Не создан examOfficialViolationButton")
        val finishButton = examFinishButton ?: error("Не создан examFinishButton")

        startButton.isEnabled = true
        nextButton.isEnabled = false
        errorButton.isEnabled = false
        officialViolationButton.isEnabled = false
        finishButton.isEnabled = false

        val timerRunnable =
            object : Runnable {
                override fun run() {
                    if (!examRunning) return

                    examSeconds++

                    val minutes = examSeconds / 60
                    val remainingSeconds = examSeconds % 60

                    timer.text =
                        String.format(
                            Locale.US,
                            "Время: %02d:%02d",
                            minutes,
                            remainingSeconds,
                        )

                    handler.postDelayed(this, 1000)
                }
            }

        startButton.setOnClickListener {
            if (examRunning) return@setOnClickListener

            if (tracking || recording != null) {
                Toast.makeText(
                    this,
                    "Сначала остановите предыдущую запись",
                    Toast.LENGTH_LONG,
                ).show()
                return@setOnClickListener
            }

            onRecordingStarted = {
                if (!examRunning) {
                    examRunning = true

                    examViolations.clear()
                    examStageResults.clear()
                    examStartedAtEpochMs = System.currentTimeMillis()
                    examStartElapsedMs = SystemClock.elapsedRealtime()
                    examVideoStartElapsedMs = 0L
                    examVideoPath = null
                    examGpxPath = null
                    currentStageStartElapsedMs = examStartElapsedMs

                    exerciseStartTime = examStartElapsedMs
                    exerciseTimingActive = true
                    exerciseTimes.clear()

                    startButton.isEnabled = false
                    nextButton.isEnabled = true
                    errorButton.isEnabled = true
                    officialViolationButton.isEnabled = true
                    finishButton.isEnabled = true

                    handler.postDelayed(timerRunnable, 1000)

                    Toast.makeText(
                        this,
                        "Экзамен начался!",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }

            startCombinedRecording()
        }

        nextButton.setOnClickListener {
            if (!examRunning) return@setOnClickListener

            val now = SystemClock.elapsedRealtime()

            if (exerciseTimingActive) {
                val durationSeconds =
                    ((now - exerciseStartTime) / 1000L).toInt()

                val minutes = durationSeconds / 60
                val seconds = durationSeconds % 60

                exerciseTimes.add(
                    "${exercises[currentExercise]} — " +
                        String.format(Locale.US, "%02d:%02d", minutes, seconds),
                )

                completeCurrentExamStage(now)
            }

            if (currentExercise < exercises.size - 1) {
                currentExercise++
                exerciseStartTime = now
                currentStageStartElapsedMs = now
                exerciseText.text = exercises[currentExercise]
            } else {
                exerciseTimingActive = false
                nextButton.isEnabled = false

                Toast
                    .makeText(
                        this,
                        "Все упражнения пройдены",
                        Toast.LENGTH_SHORT,
                    ).show()
            }
        }

        errorButton.setOnClickListener {
            if (!examRunning) return@setOnClickListener

            val currentStage = ExamRoute.stages.getOrNull(currentExercise)
                ?: return@setOnClickListener

            val categories = arrayOf(
                "ОШИБКИ УПРАЖНЕНИЯ — ${currentStage.title}",
                "ОБЩИЕ ЗАМЕЧАНИЯ"
            )

            AlertDialog.Builder(this)
                .setTitle("КАТЕГОРИЯ ЗАМЕЧАНИЯ")
                .setItems(categories) { _, categoryIndex ->
                    val options = if (categoryIndex == 0) {
                        currentStage.errorOptions
                    } else {
                        ExamGeneralErrors.options
                    }

                    AlertDialog.Builder(this)
                        .setTitle(
                            if (categoryIndex == 0) {
                                "ОШИБКИ: ${currentStage.title.uppercase(Locale.getDefault())}"
                            } else {
                                "ОБЩИЕ ЗАМЕЧАНИЯ"
                            }
                        )
                        .setItems(options.toTypedArray()) { _, which ->
                            val description = options[which]

                            examErrors++
                            examEducationalErrors++

                            val time = String.format(
                                Locale.US,
                                "%02d:%02d",
                                examSeconds / 60,
                                examSeconds % 60,
                            )

                            registerExamViolation(
                                description = description,
                            )

                            examErrorLog.add("[$time] $description")
                            errorText.text = "Ошибки: $examErrors\n$description"
                        }
                        .setNegativeButton("НАЗАД", null)
                        .show()
                }
                .setNegativeButton("ОТМЕНА", null)
                .show()
        }

        officialViolationButton.setOnClickListener {
            if (!examRunning) return@setOnClickListener

            val tables = OfficialExamRules.rules
                .groupBy { it.tableNumber }
                .toSortedMap()

            val tableNumbers = tables.keys.toList()
            val tableLabels = tableNumbers.map { number ->
                val tableRules = tables[number].orEmpty()
                "Таблица $number — ${tableRules.first().exercise}"
            }.toTypedArray()

            AlertDialog.Builder(this)
                .setTitle("ВЫБЕРИТЕ ТАБЛИЦУ")
                .setItems(tableLabels) { _, tableIndex ->
                    val selectedRules = tables[tableNumbers[tableIndex]].orEmpty()

                    val ruleLabels = selectedRules.map { rule ->
                        val repeatInfo = rule.repeatEverySeconds?.let {
                            " (за каждые $it сек.)"
                        } ?: ""
                        "${rule.description} — ${rule.penaltyPoints} баллов$repeatInfo"
                    }.toTypedArray()

                    AlertDialog.Builder(this)
                        .setTitle("ОФИЦИАЛЬНОЕ НАРУШЕНИЕ")
                        .setItems(ruleLabels) { _, ruleIndex ->
                            val rule = selectedRules[ruleIndex]

                            val group = rule.exclusiveGroup
                            val exclusiveKey =
                                group?.let { "${it}_stage_$currentExercise" }

                            // Альтернативные нарушения заменяют друг друга
                            // только в пределах одного этапа экзамена.
                            if (exclusiveKey != null) {
                                val previous = activeOfficialExclusiveRules[exclusiveKey]

                                if (previous != null) {
                                    examPenaltyPoints -= previous.first
                                    examErrors--
                                    examOfficialErrors--

                                    val oldViolationIndex = examViolations.indexOfLast {
                                        it.stageId == ExamRoute.stages[currentExercise].id &&
                                            it.penaltyPoints == previous.first &&
                                            !it.cancelled &&
                                            previous.second.endsWith(it.description)
                                    }
                                    if (oldViolationIndex >= 0) {
                                        examViolations[oldViolationIndex] =
                                            examViolations[oldViolationIndex].copy(cancelled = true)
                                    }

                                    val oldIndex = examErrorLog.indexOf(previous.second)
                                    if (oldIndex >= 0) {
                                        examErrorLog[oldIndex] =
                                            previous.second + " [ЗАМЕНЕНО]"
                                    }
                                }
                            }

                            examErrors++
                            examOfficialErrors++
                            examPenaltyPoints += rule.penaltyPoints

                            val time = String.format(
                                Locale.US,
                                "%02d:%02d",
                                examSeconds / 60,
                                examSeconds % 60,
                            )

                            val logEntry =
                                "[$time] [${rule.penaltyPoints} баллов] ${rule.description}"

                            registerExamViolation(
                                description = rule.description,
                                penaltyPoints = rule.penaltyPoints,
                            )

                            examErrorLog.add(logEntry)

                            if (exclusiveKey != null) {
                                activeOfficialExclusiveRules[exclusiveKey] =
                                    rule.penaltyPoints to logEntry
                            }

                            errorText.text =
                                "Ошибок: $examErrors\n" +
                                "Штрафные баллы: $examPenaltyPoints\n" +
                                rule.description
                        }
                        .setNegativeButton("НАЗАД", null)
                        .show()
                }
                .setNegativeButton("ОТМЕНА", null)
                .show()
        }

        finishButton.setOnClickListener {
                    val finishElapsed = SystemClock.elapsedRealtime()
                    examRunning = false

                    if (exerciseTimingActive) {
                        val durationSeconds =
                            ((finishElapsed - exerciseStartTime) / 1000L).toInt()

                        val minutes = durationSeconds / 60
                        val seconds = durationSeconds % 60

                        exerciseTimes.add(
                            "${exercises[currentExercise]} — " +
                                String.format(Locale.US, "%02d:%02d", minutes, seconds),
                        )

                        exerciseTimingActive = false
                    }

                    // Добавляем незавершённый текущий этап и ещё не начатые этапы.
                    ExamRoute.stages.forEachIndexed { index, stage ->
                        if (examStageResults.none { it.stageId == stage.id }) {
                            val isCurrentStage = index == currentExercise
                            val stageViolations = examViolations.filter {
                                it.stageId == stage.id
                            }

                            val duration =
                                if (isCurrentStage && examStartElapsedMs > 0L) {
                                    ((finishElapsed - currentStageStartElapsedMs)
                                        .coerceAtLeast(0L) / 1000L)
                                } else {
                                    0L
                                }

                            examStageResults.add(
                                ExamStageResult(
                                    stageId = stage.id,
                                    status = if (isCurrentStage) {
                                        ExamStageStatus.NOT_COMPLETED
                                    } else {
                                        ExamStageStatus.NOT_STARTED
                                    },
                                    startedAtElapsedMs = if (isCurrentStage) {
                                        currentStageStartElapsedMs
                                    } else {
                                        null
                                    },
                                    finishedAtElapsedMs = if (isCurrentStage) {
                                        finishElapsed
                                    } else {
                                        null
                                    },
                                    durationSeconds = duration,
                                    violations = stageViolations,
                                ),
                            )
                        }
                    }

                    handler.removeCallbacks(timerRunnable)

                    if (tracking || recording != null) {
                        stopCombinedRecording()
                    }

                    val session = ExamSession(
                        id = java.util.UUID.randomUUID().toString(),
                        startedAtEpochMs = examStartedAtEpochMs,
                        finishedAtEpochMs = System.currentTimeMillis(),
                        totalDurationSeconds =
                            ((finishElapsed - examStartElapsedMs)
                                .coerceAtLeast(0L) / 1000L),
                        stages = ExamRoute.stages.map { stage ->
                            examStageResults.first {
                                it.stageId == stage.id
                            }
                        },
                        videoPath = examVideoPath,
                        gpxPath = examGpxPath,
                    )

                    val sessionSaved =
                        if (recording != null) {
                            pendingExamSession = session
                            false
                        } else {
                            examSessionStore.save(session)
                        }

                    val sessionStatus = when {
                        recording != null -> "СОХРАНЯЕТСЯ"
                        sessionSaved -> "СОХРАНЕНА"
                        else -> "ОШИБКА СОХРАНЕНИЯ"
                    }

                    val completedStages = session.stages.count {
                        it.status == ExamStageStatus.COMPLETED ||
                            it.status == ExamStageStatus.COMPLETED_WITH_ERRORS
                    }

                    val examPassed =
                        completedStages == ExamRoute.stages.size &&
                            examPenaltyPoints <= OfficialExamRules.PASS_MAX_POINTS

                    finishButton.isEnabled = false
                    releaseSpeedTone()
                    speedOverLimitSince = 0L
                    speedWarningPlayed = false
                    speedViolationRegistered = false
                    speedPenaltyIntervalsRegistered = 0

                    AlertDialog
                        .Builder(this)
                        .setTitle("ЭКЗАМЕН ЗАВЕРШЁН")
                        .setMessage(
                            "Сессия в архиве: $sessionStatus\n" +
                            "РЕЗУЛЬТАТ: " +
                                if (examPassed) {
                                    "СДАЛ"
                                } else {
                                    "НЕ СДАЛ"
                                } + "\n" +
                                "Общее время: ${examSeconds / 60} мин. ${examSeconds % 60} сек.\n" +
                                "Всего ошибок и нарушений: $examErrors\n" +
                                "Учебные замечания: $examEducationalErrors\n" +
                                "Официальные нарушения: $examOfficialErrors\n" +
                                "Официальные штрафные баллы: $examPenaltyPoints\n" +
                                "Пройдено этапов: ${currentExercise + 1} из ${exercises.size}\n\n" +
                                "ВРЕМЯ ПО ЭТАПАМ:\n" +
                                if (exerciseTimes.isEmpty()) {
                                    "Данные отсутствуют"
                                } else {
                                    exerciseTimes.joinToString("\n")
                                } +
                                "\n\nНАРУШЕНИЯ:\n" +
                                if (examErrorLog.isEmpty()) {
                                    "Нарушений не зафиксировано"
                                } else {
                                    examErrorLog.joinToString("\n")
                                },
                        ).setPositiveButton("ОК", null)
                        .show()
        }

        showExamScreen()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun startGpsForScreen() {
        if (checkSelfPermission(
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
                101,
            )
            return
        }

        try {
            if (!gpsUpdatesActive) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    0f,
                    this,
                )
                gpsUpdatesActive = true
            }

            mapGpsActive = true
            status.text = "GPS запущен. Ожидаем координаты"

            val lastLocation =
                locationManager.getLastKnownLocation(
                    LocationManager.GPS_PROVIDER,
                ) ?: locationManager.getLastKnownLocation(
                    LocationManager.NETWORK_PROVIDER,
                )

            if (lastLocation != null) {
                onLocationChanged(lastLocation)
            }
        } catch (e: SecurityException) {
            status.text = "Нет разрешения на GPS"
        } catch (e: Exception) {
            status.text = "Ошибка GPS: ${e.message}"
        }
    }

    private fun hasPermissions(): Boolean =
        checkSelfPermission(
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED

    private fun requestAppPermissions() {
        requestPermissions(
            arrayOf(
                Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
            100,
        )
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            try {
                val cameraProvider = future.get()

                val preview = Preview.Builder().build()

                val activePreviewView =
                    if (examScreenVisible) examPreviewView else previewView

                preview.setSurfaceProvider(
                    activePreviewView.surfaceProvider,
                )

                val recorderBuilder =
                    Recorder
                        .Builder()
                        .setQualitySelector(
                            QualitySelector.from(Quality.HD),
                        )

                val recorder = recorderBuilder.build()

                videoCapture =
                    VideoCapture.withOutput(recorder)

                cameraProvider.unbindAll()

                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    videoCapture,
                )

                if (examScreenVisible) {
                    examStatus.text = "● КАМЕРА: ГОТОВА     ● GPS: ОЖИДАНИЕ"
                } else {
                    status.text = "Камера готова. GPS ожидает запуска"
                }

                if (pendingRoadRecordingStart) {
                    pendingRoadRecordingStart = false
                    startRoadRecordingNow()
                } else if (pendingRecordingStart) {
                    startCombinedRecording()
                }
            } catch (e: Exception) {
                pendingRecordingStart = false
                pendingRoadRecordingStart = false
                onRecordingStarted = null
                status.text = "Ошибка камеры: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun startRoadRecording() {
        if (roadRecordingActive || pendingRoadRecordingStart) {
            Toast.makeText(this, "Дорожная съёмка уже запущена", Toast.LENGTH_SHORT).show()
            return
        }

        if (activeAutodromProject == null) {
            Toast.makeText(this, "Сначала выберите автодром", Toast.LENGTH_LONG).show()
            return
        }

        if (tracking || recording != null) {
            Toast.makeText(this, "Сначала остановите обычную запись", Toast.LENGTH_LONG).show()
            return
        }

        if (!hasPermissions()) {
            pendingRoadRecordingStart = true
            requestAppPermissions()
            return
        }

        if (videoCapture == null) {
            pendingRoadRecordingStart = true
            status.text = "Камера запускается для дорожной съёмки"
            startCamera()
            return
        }

        startRoadRecordingNow()
    }

    private fun startRoadRecordingNow() {
        val project =
            activeAutodromProject ?: run {
                pendingRoadRecordingStart = false
                status.text = "Не выбран автодром"
                return
            }

        if (tracking || recording != null || roadRecordingActive) {
            pendingRoadRecordingStart = false
            status.text = "Другая запись уже выполняется"
            return
        }

        if (!hasPermissions()) {
            pendingRoadRecordingStart = true
            requestAppPermissions()
            return
        }

        val time =
            SimpleDateFormat(
                "yyyy-MM-dd_HH-mm-ss",
                Locale.US,
            ).format(Date())

        try {
            val projectDirectory =
                File(
                    File(filesDir, "autodrom_projects"),
                    project.id,
                )
            val sessionDirectory =
                File(
                    File(File(projectDirectory, "road_recordings"), time),
                    "",
                )

            if (!sessionDirectory.mkdirs() && !sessionDirectory.isDirectory) {
                throw IllegalStateException("Не удалось создать папку дорожной съёмки")
            }

            roadRecordingDirectory = sessionDirectory
            roadTrackFile = File(sessionDirectory, "road_track.part")
            roadVideoFile = File(sessionDirectory, "road_video.mp4")

            roadTrackWriter =
                FileWriter(roadTrackFile!!).apply {
                    write(
                        """<?xml version="1.0" encoding="UTF-8"?>
<gpx version="1.1" creator="Avtodrom Pavlodar"
xmlns="http://www.topografix.com/GPX/1/1">
<trk><name>Дорожная съёмка $time</name><trkseg>
""",
                    )
                    flush()
                }

            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                1f,
                this,
            )

            gpsUpdatesActive = true
            tracking = true
            roadRecordingActive = true
            roadStopRequested = false
            roadGpsSaved = false
            roadVideoSaved = false

            val outputOptions =
                FileOutputOptions.Builder(roadVideoFile!!).build()

            recording =
                videoCapture!!
                    .output
                    .prepareRecording(this, outputOptions)
                    .start(ContextCompat.getMainExecutor(this)) { event ->
                        if (event is VideoRecordEvent.Start) {
                            if (examRunning) {
                                if (examVideoStartElapsedMs == 0L) {
                                    examVideoStartElapsedMs = SystemClock.elapsedRealtime()
                                }
                            }
                        }

                        if (event is VideoRecordEvent.Finalize) {
                            recording = null

                            roadVideoSaved = !event.hasError()

                            if (event.hasError()) {
                                status.text = "Ошибка дорожного видео: ${event.error}"
                            }
                            updateRoadRecordingSaveStatus()
                        }
                    }

            status.text = "ИДЁТ ЗАПИСЬ ДОРОГИ: GPS + ВИДЕО"

            Toast.makeText(
                this,
                "Дорожная съёмка началась",
                Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            roadRecordingActive = false
            pendingRoadRecordingStart = false

            try {
                locationManager.removeUpdates(this)
            } catch (_: Exception) {
            }

            gpsUpdatesActive = false
            tracking = false

            try {
                roadTrackWriter?.close()
            } catch (_: Exception) {
            }

            roadTrackWriter = null
            roadTrackFile = null
            roadVideoFile = null
            roadRecordingDirectory = null

            status.text = "Ошибка запуска дорожной съёмки: ${e.message}"
        }
    }

    private fun updateRoadRecordingSaveStatus() {
        if (!roadStopRequested) return

        roadStopRequested = false

        status.text =
            when {
                roadGpsSaved && roadVideoSaved ->
                    "ДОРОЖНАЯ СЪЁМКА СОХРАНЕНА: GPS + ВИДЕО"
                roadGpsSaved ->
                    "GPS сохранён, но видео не сохранено"
                roadVideoSaved ->
                    "Видео сохранено, но GPS не сохранён"
                else ->
                    "Ошибка сохранения GPS и видео"
            }

        Toast.makeText(this, status.text, Toast.LENGTH_LONG).show()
    }

    private fun stopRoadRecording() {
        if (!roadRecordingActive) {
            if (pendingRoadRecordingStart) {
                pendingRoadRecordingStart = false
                status.text = "Запуск дорожной съёмки отменён"
                Toast.makeText(this, "Запуск дорожной съёмки отменён", Toast.LENGTH_SHORT).show()
                return
            }

            Toast.makeText(this, "Дорожная съёмка не запущена", Toast.LENGTH_SHORT).show()
            return
        }

        roadRecordingActive = false
        pendingRoadRecordingStart = false
        roadStopRequested = true

        locationManager.removeUpdates(this)
        gpsUpdatesActive = false
        tracking = false

        if (mapGpsActive &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            try {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    1f,
                    this,
                )
                gpsUpdatesActive = true
            } catch (_: SecurityException) {
            }
        }

        try {
            roadTrackWriter?.apply {
                write("</trkseg></trk></gpx>")
                flush()
                close()
            }
            roadTrackWriter = null

            val source = roadTrackFile
            if (source != null && source.exists()) {
                val destination =
                    File(
                        source.parentFile,
                        "road_track.gpx",
                    )
                if (!source.renameTo(destination)) {
                    throw IllegalStateException("Не удалось завершить сохранение GPX")
                }
                roadTrackFile = destination
            }

            roadGpsSaved =
                roadTrackFile?.let {
                    it.exists() && it.name == "road_track.gpx" && it.length() > 0
                } == true
        } catch (e: Exception) {
            roadGpsSaved = false
            status.text = "Ошибка сохранения дорожного GPS: ${e.message}"
        }

        recording?.stop()

        Toast.makeText(
            this,
            "Дорожная съёмка остановлена. Видео сохраняется",
            Toast.LENGTH_LONG,
        ).show()
    }

    private fun startRecordingTimer() {
        recordingTimerHandler.removeCallbacksAndMessages(null)
        recordingStartElapsed = SystemClock.elapsedRealtime()
        recordingTimerText?.text = "00:00:00"

        val runnable =
            object : Runnable {
                override fun run() {
                    if (recordingStartElapsed == 0L) return

                    val elapsedSeconds =
                        (SystemClock.elapsedRealtime() - recordingStartElapsed) / 1000
                    val hours = elapsedSeconds / 3600
                    val minutes = (elapsedSeconds % 3600) / 60
                    val seconds = elapsedSeconds % 60

                    recordingTimerText?.text =
                        String.format(
                            Locale.US,
                            "%02d:%02d:%02d",
                            hours,
                            minutes,
                            seconds,
                        )

                    recordingTimerHandler.postDelayed(this, 1000)
                }
            }

        recordingTimerRunnable = runnable
        recordingTimerHandler.post(runnable)
    }

    private fun stopRecordingTimer() {
        recordingTimerRunnable?.let {
            recordingTimerHandler.removeCallbacks(it)
        }
        recordingTimerRunnable = null
        recordingStartElapsed = 0L
        recordingTimerText?.text = "00:00:00"
    }

    private fun startCombinedRecording() {
        if (!hasPermissions()) {
            pendingRecordingStart = true
            requestAppPermissions()
            return
        }

        if (tracking || recording != null) {
            Toast
                .makeText(
                    this,
                    "Запись уже идёт",
                    Toast.LENGTH_SHORT,
                ).show()
            return
        }

        if (videoCapture == null) {
            pendingRecordingStart = true
            startCamera()

            Toast
                .makeText(
                    this,
                    "Камера запускается. Запись начнётся автоматически",
                    Toast.LENGTH_LONG,
                ).show()

            return
        }

        pendingRecordingStart = false

        try {
            val isExamRecording = onRecordingStarted != null
            val recordingRoutesDir = if (isExamRecording) examRoutesDir else routesDir
            val recordingSensorsDir = if (isExamRecording) examSensorsDir else routesDir
            val recordingVideosDir = if (isExamRecording) examVideosDir else videosDir

            recordingRoutesDir.mkdirs()
            recordingSensorsDir.mkdirs()
            recordingVideosDir.mkdirs()

            points = 0

            val time =
                SimpleDateFormat(
                    "yyyy-MM-dd_HH-mm-ss",
                    Locale.US,
                ).format(Date())

            currentFile =
                File(
                    recordingRoutesDir,
                    "route_$time.part",
                )

            writer = FileWriter(currentFile!!)
            sensorFile =
                File(
                    recordingSensorsDir,
                    "sensors_$time.csv",
                )

            sensorWriter = FileWriter(sensorFile!!)

            sensorWriter?.write(
                "timestamp,sensor_type,x,y,z\n",
            )

            sensorWriter?.flush()
            writer?.write(
                """<?xml version="1.0" encoding="UTF-8"?>
<gpx version="1.1"
creator="Avtodrom Pavlodar"
xmlns="http://www.topografix.com/GPX/1/1">
<trk>
<name>Маршрут автодрома $time</name>
<trkseg>
""",
            )

            writer?.flush()

            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                1f,
                this,
            )
            gpsUpdatesActive = true
            tracking = true
            sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

            sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
                sensorManager.registerListener(
                    this,
                    it,
                    SensorManager.SENSOR_DELAY_GAME,
                )
            }

            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                sensorManager.registerListener(
                    this,
                    it,
                    SensorManager.SENSOR_DELAY_GAME,
                )
            }
            val videoFile =
                File(
                    recordingVideosDir,
                    "autodrom_$time.mp4",
                )

            val isPracticeRecording = !examRunning

            val outputOptions =
                FileOutputOptions.Builder(videoFile).build()

            recording =
                videoCapture!!
                    .output
                    .prepareRecording(this, outputOptions)
                    .start(
                        ContextCompat.getMainExecutor(this),
                    ) { event ->

                        if (event is VideoRecordEvent.Finalize) {
                            recording = null

                            val finalizedVideoFile = videoFile
                            val videoSaved =
                                !event.hasError() &&
                                    finalizedVideoFile.isFile &&
                                    finalizedVideoFile.length() > 0L

                            if (!videoSaved) {
                                if (examRunning) {
                                    examVideoPath = null
                                }
                                val errorText = if (event.hasError()) {
                                    "Ошибка CameraX: ${event.error}"
                                } else {
                                    "MP4 не найден или файл пустой"
                                }
                                if (examScreenVisible) {
                                    examStatus.text = errorText
                                } else {
                                    status.text = errorText
                                }
                            } else {
                                Toast.makeText(
                                    this,
                                    "Видео сохранено: ${finalizedVideoFile!!.length() / 1024} КБ",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }

                            pendingExamSession?.let { pendingSession ->
                                val sessionToSave =
                                    pendingSession.copy(
                                        videoPath = if (videoSaved) {
                                            finalizedVideoFile!!.absolutePath
                                        } else {
                                            null
                                        },
                                    )
                                examSessionStore.save(sessionToSave)
                                pendingExamSession = null
                            }

                            if (isPracticeRecording) {
                                startRecordingButton?.visibility = View.VISIBLE
                                stopRecordingButton?.visibility = View.GONE
                                stopRecordingButton?.isEnabled = true
                            }
                        }
                    }

            if (!examRunning) {
                startRecordingButton?.visibility = View.GONE
                stopRecordingButton?.visibility = View.VISIBLE
                stopRecordingButton?.isEnabled = true
            }

            status.text = "ИДЁТ ЗАПИСЬ ВИДЕО И GPS"
            startRecordingTimer()

            val startedCallback = onRecordingStarted
            onRecordingStarted = null
            startedCallback?.invoke()

            if (examRunning) {
                examVideoPath = videoFile.absolutePath
                examVideoStartElapsedMs = SystemClock.elapsedRealtime()
            }

            Toast
                .makeText(
                    this,
                    "Запись началась!",
                    Toast.LENGTH_SHORT,
                ).show()
        } catch (e: Exception) {
            locationManager.removeUpdates(this)
            gpsUpdatesActive = false
            tracking = false

            closeWriter()
            sensorWriter?.close()
            sensorWriter = null
            sensorFile = null
            currentFile = null

            startRecordingButton?.visibility = View.VISIBLE
            stopRecordingButton?.visibility = View.GONE
            stopRecordingButton?.isEnabled = true

            status.text = "Ошибка запуска: ${e.message}"
        }
    }

    private fun stopCombinedRecording() {
        if (!tracking && recording == null) {
            Toast
                .makeText(
                    this,
                    "Запись не запущена",
                    Toast.LENGTH_SHORT,
                ).show()
            return
        }

        stopRecordingTimer()

        if (!examRunning) {
            stopRecordingButton?.isEnabled = false
        }

        if (tracking) {
            locationManager.removeUpdates(this)
            gpsUpdatesActive = false
            tracking = false
            if (sensorDialog?.isShowing != true) {
                sensorManager.unregisterListener(this)
            }
            if (mapGpsActive &&
                checkSelfPermission(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        1000L,
                        1f,
                        this,
                    )
                    gpsUpdatesActive = true
                } catch (_: SecurityException) {
                }
            }

            try {
                writer?.write(
                    "</trkseg>\n</trk>\n</gpx>",
                )

                writer?.flush()
                writer?.close()
                writer = null
                sensorWriter?.flush()
                sensorWriter?.close()
                sensorWriter = null
                sensorFile = null
                val file = currentFile

                if (file != null) {
                    val finalFile =
                        File(
                            file.parentFile ?: routesDir,
                            file.name.removeSuffix(".part") + ".gpx",
                        )

                    if (file.renameTo(finalFile)) {
                        if (examStartedAtEpochMs > 0L) {
                            examGpxPath = finalFile.absolutePath
                        }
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

        Toast
            .makeText(
                this,
                "Остановка записи...",
                Toast.LENGTH_LONG,
            ).show()
    }

    private fun completeCurrentExamStage(now: Long) {
        val stage = ExamRoute.stages.getOrNull(currentExercise) ?: return

        if (examStageResults.any { it.stageId == stage.id }) return

        val stageViolations = examViolations.filter {
            it.stageId == stage.id
        }

        val durationSeconds =
            ((now - currentStageStartElapsedMs).coerceAtLeast(0L) / 1000L)

        val hasActiveViolations = stageViolations.any { !it.cancelled }

        examStageResults.add(
            ExamStageResult(
                stageId = stage.id,
                status = if (hasActiveViolations) {
                    ExamStageStatus.COMPLETED_WITH_ERRORS
                } else {
                    ExamStageStatus.COMPLETED
                },
                startedAtElapsedMs = currentStageStartElapsedMs,
                finishedAtElapsedMs = now,
                durationSeconds = durationSeconds,
                violations = stageViolations,
            ),
        )
    }

    private fun registerExamViolation(
        description: String,
        penaltyPoints: Int? = null,
        comment: String? = null,
    ): ExamViolation? {
        if (!examRunning || examStartElapsedMs <= 0L) return null

        val now = SystemClock.elapsedRealtime()
        val location = latestLocation?.let { Location(it) }

        val videoOffset =
            if (examVideoStartElapsedMs > 0L && now >= examVideoStartElapsedMs) {
                now - examVideoStartElapsedMs
            } else {
                null
            }

        val stageId =
            ExamRoute.stages.getOrNull(currentExercise)?.id ?: "unknown"

        val violation = ExamViolation(
            id = java.util.UUID.randomUUID().toString(),
            stageId = stageId,
            description = description,
            elapsedTimeMs = now - examStartElapsedMs,
            videoOffsetMs = videoOffset,
            latitude = location?.latitude,
            longitude = location?.longitude,
            gpsAccuracyMeters = location?.takeIf { it.hasAccuracy() }?.accuracy,
            penaltyPoints = penaltyPoints,
            comment = comment,
        )

        examViolations.add(violation)
        return violation
    }

    private fun checkSpeedViolation(
        speed: Float,
        accuracy: Float,
    ) {
        if (!examRunning) return

        // При недостаточной точности GPS не начисляем штраф.
        if (accuracy > 25f || speed > 150f) {
            speedOverLimitSince = 0L
            speedWarningPlayed = false
            speedViolationRegistered = false
            speedPenaltyIntervalsRegistered = 0
            return
        }

        if (speed <= speedLimit) {
            speedOverLimitSince = 0L
            speedWarningPlayed = false
            speedViolationRegistered = false
            speedPenaltyIntervalsRegistered = 0
            return
        }

        val now = SystemClock.elapsedRealtime()

        if (speedOverLimitSince == 0L) {
            speedOverLimitSince = now
        }

        // Первый звуковой сигнал — предупреждение.
        if (!speedWarningPlayed) {
            speedWarningPlayed = true

            try {
                if (toneGenerator == null) {
                    toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 80)
                }
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
            } catch (_: RuntimeException) {
            }
        }

        val intervalMs =
            OfficialExamRules.SPEED_PENALTY_INTERVAL_SECONDS * 1000L

        val elapsedMs = now - speedOverLimitSince
        val completedIntervals = (elapsedMs / intervalMs).toInt()

        // Начисляем баллы только за новые полные интервалы по 5 секунд.
        if (completedIntervals > speedPenaltyIntervalsRegistered) {
            val newIntervals =
                completedIntervals - speedPenaltyIntervalsRegistered

            val addedPoints =
                newIntervals * OfficialExamRules.SPEED_PENALTY_POINTS

            speedPenaltyIntervalsRegistered = completedIntervals
            speedViolationRegistered = true

            // Один эпизод превышения — одна ошибка,
            // штрафные баллы начисляются за каждый полный интервал.
            if (completedIntervals == newIntervals) {
                examErrors++
                examOfficialErrors++
            }

            examPenaltyPoints += addedPoints

            val time =
                String.format(
                    Locale.US,
                    "%02d:%02d",
                    examSeconds / 60,
                    examSeconds % 60,
                )

            val error =
                (
                    "Превышение скорости: %.1f км/ч — " +
                        "$newIntervals интервал(ов), +$addedPoints баллов"
                ).format(Locale.US, speed)

            registerExamViolation(
                description = error,
                penaltyPoints = addedPoints,
            )

            registerExamViolation(
                description = error,
                penaltyPoints = addedPoints,
            )

            examErrorLog.add("[$time] $error")

            examErrorText?.text =
                "Ошибки: $examErrors\n" +
                "Штрафные баллы: $examPenaltyPoints\n" +
                error

            // Сигнал о регистрации штрафа.
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 300)
            } catch (_: RuntimeException) {
            }
        }
    }

    private fun showAutodromDataExportDialog() {
        val actions =
            arrayOf(
                "ЭКСПОРТ РАЗМЕТКИ",
                "ЭКСПОРТ GPS-ИЗМЕРЕНИЙ",
                "ПРОСМОТР СОХРАНЁННЫХ ТОЧЕК",
            )

        AlertDialog.Builder(this)
            .setTitle("ДАННЫЕ И ЭКСПОРТ")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> exportAutodromMarks()
                    1 -> exportAutodromMeasurements()
                    2 -> showSavedMarks()
                }
            }
            .setNegativeButton("НАЗАД", null)
            .show()
    }

    private fun showAutodromMarkingDialog() {
        val categories =
            arrayOf(
                "1. ГРАНИЦЫ АВТОДРОМА",
                "2. ДОРОЖНОЕ ПОЛОТНО",
                "3. УПРАЖНЕНИЯ",
                "4. ДОПОЛНИТЕЛЬНЫЕ ОБЪЕКТЫ",
                "5. ПРОСМОТР РАЗМЕТКИ",
            )

        AlertDialog.Builder(this)
            .setTitle("ОЦИФРОВКА АВТОДРОМА")
            .setItems(categories) { _, which ->
                when (which) {
                    0 ->
                        showMarkingPointsDialog(
                            "ГРАНИЦЫ АВТОДРОМА",
                            boundaryPoints,
                        )
                    1 ->
                        showMarkingPointsDialog(
                            "КОНТРОЛЬНЫЕ ПОВОРОТЫ ДОРОГИ",
                            roadControlPoints,
                        )
                    2 ->
                        showMarkingPointsDialog(
                            "УПРАЖНЕНИЯ",
                            markingPoints,
                        )
                    3 ->
                        showMarkingPointsDialog(
                            "ДОПОЛНИТЕЛЬНЫЕ ОБЪЕКТЫ",
                            objectPoints,
                        )
                    4 -> showSavedMarks()
                }
            }
            .setNegativeButton("ЗАКРЫТЬ", null)
            .show()
    }

    private fun showMarkingPointsDialog(
        title: String,
        points: Array<String>,
    ) {
        val isRoadSurvey = points === roadControlPoints

        val displayPoints =
            if (isRoadSurvey) {
                points.map { pointName ->
                    val saved =
                        activeAutodromProject?.roadPoints?.any { it.name == pointName } == true
                    "$pointName ${if (saved) "✓ ЗАПИСАНА" else "○ НЕ ЗАПИСАНА"}"
                }.toTypedArray()
            } else {
                points
            }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(displayPoints) { _, which ->
                val project = activeAutodromProject

                if (project == null) {
                    AlertDialog.Builder(this)
                        .setTitle("АВТОДРОМ НЕ ВЫБРАН")
                        .setMessage("Сначала создайте или выберите автодром в разделе «МОИ АВТОДРОМЫ».")
                        .setPositiveButton("ВЫБРАТЬ АВТОДРОМ") { _, _ ->
                            showAutodromProjectsDialog()
                        }
                        .setNegativeButton("ОТМЕНА", null)
                        .show()
                    return@setItems
                }

                val pointName = points[which]
                val existingRoadPoint =
                    if (isRoadSurvey) {
                        project.roadPoints.firstOrNull { it.name == pointName }
                    } else {
                        null
                    }

                val existingInfo =
                    existingRoadPoint?.let {
                        "\\n\\nВНИМАНИЕ! Точка уже записана." +
                            "\\nТекущие координаты: ${it.latitude}, ${it.longitude}" +
                            "\\nТочность: ${it.accuracy} м"
                    } ?: ""

                if (latestLocation == null) {
                    Toast.makeText(
                        this,
                        "GPS ещё не получен. Подождите.",
                        Toast.LENGTH_LONG,
                    ).show()
                    return@setItems
                }

                AlertDialog.Builder(this)
                    .setTitle(pointName)
                    .setMessage(
                        "Будет собрано 20 GPS-измерений.\\n\\n" +
                            "Во время измерения стой на месте." +
                            existingInfo,
                    )
                    .setPositiveButton(
                        if (existingRoadPoint != null) "ПЕРЕЗАПИСАТЬ" else "НАЧАТЬ ИЗМЕРЕНИЕ",
                    ) { _, _ ->
                        surveyLocations.clear()
                        surveyPointName = pointName
                        showSurveyProgressDialog(pointName)
                    }
                    .setNegativeButton("ОТМЕНА", null)
                    .show()
            }
            .setNegativeButton("НАЗАД", null)
            .show()
    }

    private fun showSurveyProgressDialog(pointName: String) {
        val container =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(40, 20, 40, 20)
            }

        surveyProgressText =
            TextView(this).apply {
                text = "Получение GPS...\n0 из 20"
                textSize = 18f
            }

        surveyProgressBar =
            ProgressBar(
                this,
                null,
                android.R.attr.progressBarStyleHorizontal,
            ).apply {
                max = 20
                progress = 0
            }

        container.addView(surveyProgressText)

        container.addView(
            surveyProgressBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                24,
            ),
        )

        surveyDialog =
            AlertDialog.Builder(this)
                .setTitle("ОЦИФРОВКА: $pointName")
                .setView(container)
                .setNegativeButton("ОТМЕНА") { _, _ ->
                    surveyPointName = null
                    surveyLocations.clear()
                    surveyProgressText = null
                    surveyProgressBar = null
                    surveyDialog = null
                }
                .create()

        surveyDialog?.show()
    }

    private fun autodromMarksFile(): File {
        val project = activeAutodromProject
        return if (project != null) {
            projectStore.marksFile(project.id)
        } else {
            File(filesDir, "autodrom_marks.csv")
        }
    }

    private fun autodromMeasurementsFile(): File {
        val project = activeAutodromProject
        return if (project != null) {
            projectStore.measurementsFile(project.id)
        } else {
            File(filesDir, "autodrom_measurements.csv")
        }
    }

    private fun showSavedMarks() {
        val file = autodromMarksFile()

        if (!file.exists() || file.length() == 0L) {
            Toast.makeText(
                this,
                "Сохранённых точек пока нет",
                Toast.LENGTH_LONG,
            ).show()
            return
        }

        val content = file.readText()

        AlertDialog.Builder(this)
            .setTitle("СОХРАНЁННЫЕ GPS-МЕТКИ")
            .setMessage(content)
            .setPositiveButton("ЗАКРЫТЬ", null)
            .show()
    }

    private fun saveAutodromMark(
        name: String,
        location: Location,
    ) {
        try {
            val file = autodromMarksFile()
            val isNewFile = !file.exists()

            FileWriter(file, true).use { writer ->
                if (isNewFile) {
                    writer.append("Название;Широта;Долгота;Точность;Дата\n")
                }

                val date =
                    SimpleDateFormat(
                        "yyyy-MM-dd HH:mm:ss",
                        Locale.getDefault(),
                    ).format(Date())

                writer.append(
                    "$name;${location.latitude};${location.longitude};" +
                        "${location.accuracy};$date\n",
                )
            }

            val project = activeAutodromProject

            if (project != null) {
                val point =
                    AutodromPoint(
                        name = name,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        accuracy = location.accuracy,
                    )

                when {
                    name.startsWith("ДОРОГА — ") -> {
                        project.roadPoints.removeAll { it.name == name }
                        project.roadPoints.add(point)
                    }

                    boundaryPoints.contains(name) -> {
                        project.boundaryPoints.removeAll { it.name == name }
                        project.boundaryPoints.add(point)
                    }

                    name.endsWith(" — начало") || name.endsWith(" — конец") -> {
                        val exerciseName =
                            name
                                .removeSuffix(" — начало")
                                .removeSuffix(" — конец")

                        val index =
                            project.exercises.indexOfFirst {
                                it.name == exerciseName
                            }

                        val exercise =
                            if (index >= 0) {
                                project.exercises[index]
                            } else {
                                AutodromExercise(name = exerciseName)
                            }

                        val updated =
                            if (name.endsWith(" — начало")) {
                                exercise.copy(start = point)
                            } else {
                                exercise.copy(end = point)
                            }

                        if (index >= 0) {
                            project.exercises[index] = updated
                        } else {
                            project.exercises.add(updated)
                        }
                    }

                    else -> {
                        project.objects.removeAll { it.name == name }
                        project.objects.add(
                            AutodromObject(
                                name = name,
                                latitude = location.latitude,
                                longitude = location.longitude,
                                accuracy = location.accuracy,
                            ),
                        )
                    }
                }

                projectStore.save(project)
            }

            Toast.makeText(
                this,
                if (project != null) {
                    "Точка сохранена в проект «${project.name}»: $name"
                } else {
                    "Точка сохранена в общий CSV. Выберите автодром для раздельного хранения."
                } + "\\nТочность GPS: ${location.accuracy.toInt()} м",
                Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка сохранения: ${e.message}",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    override fun onLocationChanged(location: Location) {
        latestLocation = Location(location)
        // Сбор GPS-измерений для оцифровки автодрома.
        if (surveyPointName != null && location.hasAccuracy()) {
            if (
                surveyLocations.size < 20 &&
                location.accuracy <= 10f
            ) {
                surveyLocations.add(Location(location))
            }

            runOnUiThread {
                val accuracy = location.accuracy

                val quality =
                    when {
                        accuracy <= 5f -> "ХОРОШЕЕ"
                        accuracy <= 10f -> "ДОПУСТИМОЕ"
                        else -> "СЛАБОЕ — НЕ ПРИНЯТО"
                    }

                surveyProgressText?.text =
                    "Измерений: ${surveyLocations.size} из 20\n" +
                    "Точность GPS: %.1f м\n".format(
                        Locale.US,
                        accuracy,
                    ) +
                    "Качество: $quality"

                surveyProgressText?.setTextColor(
                    when {
                        accuracy <= 5f -> android.graphics.Color.rgb(0, 150, 0)
                        accuracy <= 10f -> android.graphics.Color.rgb(230, 150, 0)
                        else -> android.graphics.Color.RED
                    },
                )

                surveyProgressBar?.progress = surveyLocations.size
            }
        }

        if (surveyLocations.size == 20) {
            finishSurveyMeasurement()
        }
        val previous = previousLocation

        var speed =
            if (location.hasSpeed()) {
                location.speed * 3.6f
            } else {
                0f
            }

        if (speed < 1.8f && previous != null) {
            val timeDiff =
                (location.time - previous.time) / 1000f

            if (timeDiff > 0f &&
                location.accuracy <= 30f &&
                previous.accuracy <= 30f
            ) {
                val distance = previous.distanceTo(location)

                val minDistance =
                    maxOf(
                        2f,
                        (location.accuracy + previous.accuracy) * 0.15f,
                    )

                if (distance > minDistance) {
                    speed = distance / timeDiff * 3.6f
                }
            }
        }

        val minDistanceToUpdate =
            if (previous != null) {
                maxOf(
                    2f,
                    (location.accuracy + previous.accuracy) * 0.15f,
                )
            } else {
                0f
            }

        if (
            previous == null ||
            location.accuracy > 30f ||
            previous.accuracy > 30f ||
            speed >= 1.8f ||
            previous.distanceTo(location) > minDistanceToUpdate
        ) {
            previousLocation = Location(location)
        }

        // Отсекаем нереалистичные скачки GPS
        if (speed > 150f || location.accuracy > 50f) {
            speed = 0f
        }

        // Автоматический контроль скорости во время экзамена.
        checkSpeedViolation(speed, location.accuracy)

        calculatedSpeed = speed
        runOnUiThread {
            examSpeedText?.apply {
                text =
                    when {
                        speedViolationRegistered ->
                            String.format(
                                Locale.US,
                                "НАРУШЕНИЕ ЗАРЕГИСТРИРОВАНО\nСкорость: %.1f км/ч",
                                speed,
                            )

                        speed > speedLimit ->
                            String.format(
                                Locale.US,
                                "ПРЕВЫШЕНИЕ СКОРОСТИ\nСкорость: %.1f км/ч",
                                speed,
                            )

                        else ->
                            String.format(
                                Locale.US,
                                "НОРМА\nСкорость: %.1f км/ч | Лимит: %.0f км/ч",
                                speed,
                                speedLimit,
                            )
                    }

                setTextColor(
                    if (speed > speedLimit) Color.RED else Color.rgb(0, 140, 0),
                )
            }
        }
        autodromView?.updateLocation(
            location.latitude,
            location.longitude,
            speed,
            location.accuracy,
        )

        if (!tracking && !roadRecordingActive) {
            status.text =
                String.format(
                    Locale.US,
                    "GPS получен: %.6f, %.6f",
                    location.latitude,
                    location.longitude,
                )
        }

        info.text =
            String.format(
                Locale.US,
                "Широта: %.6f\n" +
                    "Долгота: %.6f\n" +
                    "Скорость GPS: %.1f км/ч\n" +
                    "Расчётная скорость: %.1f км/ч\n" +
                    "Точность: %.1f м\n" +
                    "Записано точек: %d",
                location.latitude,
                location.longitude,
                if (location.hasSpeed()) location.speed * 3.6f else 0f,
                speed,
                location.accuracy,
                points,
            )

        if (roadRecordingActive) {
            writeRoadTrackPoint(location, speed)
        }

        if (!tracking || roadRecordingActive) return

        points++

        if (examScreenVisible) {
            runOnUiThread {
                examInfo.text =
                    String.format(
                        Locale.US,
                        "Широта: %.6f\n" +
                            "Долгота: %.6f\n" +
                            "Точность GPS: %.1f м\n" +
                            "Скорость: %.1f км/ч\n" +
                            "Записано точек: %d",
                        location.latitude,
                        location.longitude,
                        location.accuracy,
                        speed,
                        points,
                    )

                examStatus.text = "● КАМЕРА: ЗАПИСЬ     ● GPS: АКТИВЕН"
            }
        }

        try {
            val formatter =
                SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                    Locale.US,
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
                    time,
                ),
            )

            writer?.flush()
        } catch (e: Exception) {
            status.text = "Ошибка записи GPS: ${e.message}"
        }
    }

    private fun writeRoadTrackPoint(
        location: Location,
        speed: Float,
    ) {
        val output = roadTrackWriter ?: return

        try {
            val formatter =
                SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                    Locale.US,
                ).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }

            val time = formatter.format(Date(location.time))

            output.write(
                String.format(
                    Locale.US,
                    "<trkpt lat=\"%.7f\" lon=\"%.7f\">" +
                        "<ele>%.2f</ele>" +
                        "<time>%s</time>" +
                        "<extensions><accuracy>%.1f</accuracy>" +
                        "<speedKmh>%.2f</speedKmh></extensions>" +
                        "</trkpt>\n",
                    location.latitude,
                    location.longitude,
                    location.altitude,
                    time,
                    location.accuracy,
                    speed,
                ),
            )
            output.flush()
        } catch (e: Exception) {
            status.text = "Ошибка записи дорожного GPS: ${e.message}"
        }
    }

    private fun finishSurveyMeasurement() {
        val pointName = surveyPointName ?: return
        val measurements = surveyLocations.toList()

        if (measurements.size < 20) return

        val averageLatitude =
            measurements.map { it.latitude }.average()

        val averageLongitude =
            measurements.map { it.longitude }.average()

        val maxDeviation =
            measurements.maxOf { point ->
                val distance = FloatArray(1)

                Location.distanceBetween(
                    averageLatitude,
                    averageLongitude,
                    point.latitude,
                    point.longitude,
                    distance,
                )

                distance[0]
            }

        val stability =
            when {
                maxDeviation <= 5f -> "СТАБИЛЬНЫЕ"
                maxDeviation <= 10f -> "НЕБОЛЬШОЙ РАЗБРОС"
                else -> "НЕСТАБИЛЬНЫЕ — ПОВТОРИТЬ"
            }
        val averageAccuracy =
            measurements.map { it.accuracy }.average().toFloat()

        val resultLocation =
            Location("autodrom_survey").apply {
                latitude = averageLatitude
                longitude = averageLongitude
                accuracy = averageAccuracy
            }

// Сохраняем все исходные GPS-измерения.
        try {
            val file = autodromMeasurementsFile()
            val isNewFile = !file.exists()

            FileWriter(file, true).use { writer ->
                if (isNewFile) {
                    writer.append(
                        "Название;Номер измерения;Широта;Долгота;" +
                            "Точность;Время\n",
                    )
                }

                measurements.forEachIndexed { index, point ->
                    val date =
                        SimpleDateFormat(
                            "yyyy-MM-dd HH:mm:ss",
                            Locale.getDefault(),
                        ).format(Date(point.time))

                    writer.append(
                        "$pointName;${index + 1};" +
                            "${point.latitude};${point.longitude};" +
                            "${point.accuracy};$date\n",
                    )
                }
            }
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка сохранения измерений: ${e.message}",
                Toast.LENGTH_LONG,
            ).show()
        }

        surveyLocations.clear()
        surveyPointName = null

        runOnUiThread {
            surveyDialog?.dismiss()
            surveyDialog = null
            surveyProgressText = null
            surveyProgressBar = null

            AlertDialog.Builder(this)
                .setTitle("ИЗМЕРЕНИЕ ЗАВЕРШЕНО")
                .setMessage(
                    "Точка: $pointName\n\n" +
                        "Измерений: ${measurements.size}\n" +
                        "Широта: %.7f\n".format(Locale.US, averageLatitude) +
                        "Долгота: %.7f\n".format(Locale.US, averageLongitude) +
                        "Средняя заявленная точность: %.1f м\n".format(
                            Locale.US,
                            averageAccuracy,
                        ) +
                        "Максимальное отклонение: %.1f м\n".format(
                            Locale.US,
                            maxDeviation,
                        ) +
                        "Стабильность: $stability\n\n" +
                        "Сохранить результат?",
                )
                .setPositiveButton("СОХРАНИТЬ") { _, _ ->
                    saveAutodromMark(pointName, resultLocation)
                }
                .setNegativeButton("ОТМЕНА", null)
                .show()
        }
    }

    private fun showExamHistory() {
        val sessions = examSessionStore.loadAll()

        if (sessions.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("ИСТОРИЯ ЭКЗАМЕНОВ")
                .setMessage("Сохранённых экзаменов пока нет.")
                .setPositiveButton("ОК", null)
                .show()
            return
        }

        val dateFormat = SimpleDateFormat(
            "dd.MM.yyyy HH:mm",
            Locale.getDefault(),
        )

        val labels = sessions.map { session ->
            val date = dateFormat.format(Date(session.startedAtEpochMs))
            val points = session.stages
                .flatMap { it.violations }
                .filter { !it.cancelled }
                .sumOf { it.penaltyPoints ?: 0 }

            val completed = session.stages.count {
                it.status == ExamStageStatus.COMPLETED ||
                    it.status == ExamStageStatus.COMPLETED_WITH_ERRORS
            }

            val allStagesCompleted = session.stages.size == ExamRoute.stages.size &&
                session.stages.all {
                    it.status == ExamStageStatus.COMPLETED ||
                        it.status == ExamStageStatus.COMPLETED_WITH_ERRORS
                }

            val result = if (
                allStagesCompleted &&
                points <= OfficialExamRules.PASS_MAX_POINTS
            ) {
                "СДАЛ"
            } else {
                "НЕ СДАЛ"
            }

            "$date — $result — $points баллов — $completed/12 этапов"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("ИСТОРИЯ ЭКЗАМЕНОВ")
            .setItems(labels) { _, index ->
                val session = sessions[index]

                val points = session.stages
                    .flatMap { it.violations }
                    .filter { !it.cancelled }
                    .sumOf { it.penaltyPoints ?: 0 }

                val allStagesCompleted = session.stages.size == ExamRoute.stages.size &&
                    session.stages.all {
                        it.status == ExamStageStatus.COMPLETED ||
                            it.status == ExamStageStatus.COMPLETED_WITH_ERRORS
                    }

                val result = if (
                    allStagesCompleted &&
                    points <= OfficialExamRules.PASS_MAX_POINTS
                ) {
                    "СДАЛ"
                } else {
                    "НЕ СДАЛ"
                }

                val stageDetails = session.stages.mapIndexed { stageIndex, stage ->
                    val definition = ExamRoute.stages.find {
                        it.id == stage.stageId
                    }
                    val title = definition?.title ?: stage.stageId

                    val status = when (stage.status) {
                        ExamStageStatus.NOT_STARTED -> "Не начат"
                        ExamStageStatus.IN_PROGRESS -> "В процессе"
                        ExamStageStatus.COMPLETED -> "Завершён"
                        ExamStageStatus.COMPLETED_WITH_ERRORS -> "Завершён с замечаниями"
                        ExamStageStatus.NOT_COMPLETED -> "Не завершён"
                    }

                    val duration = String.format(
                        Locale.US,
                        "%02d:%02d",
                        stage.durationSeconds / 60,
                        stage.durationSeconds % 60,
                    )

                    val violations = stage.violations
                        .filter { !it.cancelled }
                        .joinToString("\n") { violation ->
                            val penalty = violation.penaltyPoints?.let {
                                " — $it баллов"
                            } ?: " — учебное замечание"
                            "   • ${violation.description}$penalty"
                        }

                    "${stageIndex + 1}. $title — $status — $duration" +
                        if (violations.isNotBlank()) "\n$violations" else ""
                }

                val totalViolations = session.stages
                    .flatMap { it.violations }
                    .filter { !it.cancelled }

                val videoInfo = session.videoPath?.let {
                    "\nВидео: ${if (File(it).exists()) "сохранено" else "файл не найден"}"
                } ?: "\nВидео: путь отсутствует"

                val gpxInfo = session.gpxPath?.let {
                    "\nGPS: ${if (File(it).exists()) "сохранён" else "файл не найден"}"
                } ?: "\nGPS: путь отсутствует"

                val message =
                    "Дата: ${dateFormat.format(Date(session.startedAtEpochMs))}\n" +
                    "Результат: $result\n" +
                    "Штрафные баллы: $points\n" +
                    "Общее время: ${session.totalDurationSeconds / 60} мин. " +
                    "${session.totalDurationSeconds % 60} сек.\n" +
                    "Зафиксировано нарушений: ${totalViolations.size}\n" +
                    videoInfo + gpxInfo +
                    "\n\nЭТАПЫ ЭКЗАМЕНА:\n\n" +
                    stageDetails.joinToString("\n\n")

                AlertDialog.Builder(this)
                    .setTitle("ОТЧЁТ ЭКЗАМЕНА")
                    .setMessage(message)
                    .setPositiveButton("ЗАКРЫТЬ", null)
                    .show()
            }
            .setNegativeButton("ЗАКРЫТЬ", null)
            .show()
    }

    private fun showRoutes() {
        val examGpxPaths = examSessionStore.loadAll()
            .mapNotNull { it.gpxPath }
            .toSet()

        val files =
            routesDir
                .listFiles { file ->
                    file.extension == "gpx" &&
                        file.absolutePath !in examGpxPaths
                }?.sortedByDescending {
                    it.lastModified()
                } ?: emptyList()

        if (files.isEmpty()) {
            AlertDialog
                .Builder(this)
                .setMessage("Сохранённых маршрутов пока нет")
                .setPositiveButton("ОК", null)
                .show()
            return
        }

        val names =
            files
                .map {
                    it.name
                        .removePrefix("route_")
                        .removeSuffix(".gpx")
                        .replace("_", " ")
                }.toTypedArray()

        AlertDialog
            .Builder(this)
            .setTitle("МОИ МАРШРУТЫ")
            .setItems(names) { _, which ->
                exportRoute(files[which])
            }.setNegativeButton("Закрыть", null)
            .show()
    }

    private fun exportRoute(file: File) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)

        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "application/gpx+xml"

        intent.putExtra(
            Intent.EXTRA_TITLE,
            file.name,
        )

        selectedFile = file

        startActivityForResult(intent, 200)
    }

    private fun showVideos() {
        val examVideoPaths = examSessionStore.loadAll()
            .mapNotNull { it.videoPath }
            .toSet()

        val files =
            videosDir
                .listFiles { file ->
                    file.extension == "mp4" &&
                        file.absolutePath !in examVideoPaths
                }?.sortedByDescending {
                    it.lastModified()
                } ?: emptyList()

        if (files.isEmpty()) {
            AlertDialog
                .Builder(this)
                .setMessage("Сохранённых видео пока нет")
                .setPositiveButton("ОК", null)
                .show()
            return
        }

        val names =
            files
                .map {
                    it.name
                }.toTypedArray()

        AlertDialog
            .Builder(this)
            .setTitle("МОИ ВИДЕО")
            .setItems(names) { _, which ->
                exportVideo(files[which])
            }.setNegativeButton("Закрыть", null)
            .show()
    }

    private fun exportVideo(file: File) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)

        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.type = "video/mp4"

        intent.putExtra(
            Intent.EXTRA_TITLE,
            file.name,
        )

        selectedVideoFile = file

        startActivityForResult(intent, 201)
    }

    private var selectedArchive: File? = null

    private fun exportSensors(file: File) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, file.name)
        }

        selectedSensorFile = file
        startActivityForResult(intent, 208)
    }

    private fun showArchive() {
        val examVideoPaths = examSessionStore.loadAll()
            .mapNotNull { it.videoPath }
            .toSet()

        val videos =
            videosDir
                .listFiles {
                    it.extension == "mp4" &&
                        it.name.startsWith("autodrom_") &&
                        it.absolutePath !in examVideoPaths
                }?.sortedByDescending {
                    it.lastModified()
                } ?: emptyList()

        if (videos.isEmpty()) {
            AlertDialog
                .Builder(this)
                .setTitle("АРХИВ ЗАПИСЕЙ")
                .setMessage("Сохранённых поездок пока нет")
                .setPositiveButton("ОК", null)
                .show()
            return
        }

        val names =
            videos.map { video ->
                val time =
                    video.name
                        .removePrefix("autodrom_")
                        .removeSuffix(".mp4")
                        .replace("_", " ")

                "ПОЕЗДКА: $time"
            }.toTypedArray()

        AlertDialog
            .Builder(this)
            .setTitle("АРХИВ ПОЕЗДОК")
            .setItems(names) { _, which ->
                showTripCard(videos[which])
            }
            .setNegativeButton("ЗАКРЫТЬ", null)
            .show()
    }

    private fun readRecordedRoute(file: File): List<AutodromPoint> {
        if (!file.isFile || file.length() <= 0L) return emptyList()

        return try {
            val parser = Xml.newPullParser()
            file.inputStream().buffered().use { input ->
                parser.setInput(input, "UTF-8")

                val result = mutableListOf<AutodromPoint>()
                var eventType = parser.eventType

                while (eventType != XmlPullParser.END_DOCUMENT) {
                    if (
                        eventType == XmlPullParser.START_TAG &&
                        parser.name == "trkpt"
                    ) {
                        val lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                        val lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()

                        if (
                            lat != null &&
                            lon != null &&
                            lat.isFinite() &&
                            lon.isFinite() &&
                            lat in -90.0..90.0 &&
                            lon in -180.0..180.0
                        ) {
                            result.add(
                                AutodromPoint(
                                    name = "GPS",
                                    latitude = lat,
                                    longitude = lon,
                                    accuracy = 0f,
                                ),
                            )
                        }
                    }

                    eventType = parser.next()
                }

                result
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun showTripCard(video: File) {
        val time =
            video.name
                .removePrefix("autodrom_")
                .removeSuffix(".mp4")

        val route = File(routesDir, "route_$time.gpx")
        val sensors = File(routesDir, "sensors_$time.csv")

        fun fileStatus(file: File): String {
            if (!file.exists() || file.length() <= 0) {
                return "Нет данных"
            }

            val bytes = file.length()
            val sizeText = when {
                bytes < 1024 -> "$bytes байт"
                bytes < 1024 * 1024 ->
                    String.format(Locale.US, "%.1f КБ", bytes / 1024.0)
                else ->
                    String.format(Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0))
            }

            return "Есть ($sizeText)"
        }

        fun gpsPointCount(): String {
            if (!route.isFile) return "Нет файла"

            return try {
                val pointTag = Regex("<trkpt\\b")
                val count = route.bufferedReader().useLines { lines ->
                    lines.sumOf { line ->
                        pointTag.findAll(line).count()
                    }
                }
                count.toString()
            } catch (e: Exception) {
                "Ошибка чтения"
            }
        }

        val content =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(35, 20, 35, 10)
            }

        val details =
            TextView(this).apply {
                textSize = 17f
                text =
                    "ПОЕЗДКА: $time\n\n" +
                    "ВИДЕО: ${fileStatus(video)}\n" +
                    "GPS-МАРШРУТ: ${fileStatus(route)}\n" +
                    "GPS-ТОЧЕК: ${gpsPointCount()}\n" +
                    "ДАТЧИКИ: ${fileStatus(sensors)}"
                setPadding(0, 0, 0, 20)
            }
        content.addView(details)

        addMenuButton(content, "ПОСМОТРЕТЬ GPS-МАРШРУТ") {
            val recordedPoints = readRecordedRoute(route)

            if (recordedPoints.size >= 2) {
                showRecordedRoute(route)
            } else {
                Toast.makeText(
                    this,
                    "Недостаточно GPS-точек для просмотра маршрута",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

        addMenuButton(content, "ЭКСПОРТ ВИДЕО") {
            exportVideo(video)
        }

        addMenuButton(content, "ЭКСПОРТ GPS-МАРШРУТА") {
            if (route.exists() && route.length() > 0) {
                exportRoute(route)
            } else {
                Toast.makeText(
                    this,
                    "GPS-маршрут этой поездки не найден",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }

        addMenuButton(content, "ЭКСПОРТ ДАННЫХ ДАТЧИКОВ") {
            if (sensors.exists() && sensors.length() > 0) {
                exportSensors(sensors)
            } else {
                Toast.makeText(
                    this,
                    "Данные датчиков этой поездки не найдены",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }

        AlertDialog
            .Builder(this)
            .setTitle("КАРТОЧКА ПОЕЗДКИ")
            .setView(content)
            .setPositiveButton("СОБРАТЬ ZIP") { _, _ ->
                createTripArchive(video)
            }
            .setNegativeButton("ЗАКРЫТЬ", null)
            .setNeutralButton("УДАЛИТЬ ПОЕЗДКУ") { _, _ ->
                confirmTripDeletion(video, route, sensors)
            }
            .show()
    }

    private fun confirmTripDeletion(
        video: File,
        route: File,
        sensors: File,
    ) {
        try {
            val practiceVideos = videosDir.canonicalFile
            val practiceRoutes = routesDir.canonicalFile

            if (
                video.canonicalFile.parentFile != practiceVideos ||
                !video.name.startsWith("autodrom_") ||
                video.extension != "mp4" ||
                route.canonicalFile.parentFile != practiceRoutes ||
                sensors.canonicalFile.parentFile != practiceRoutes
            ) {
                Toast.makeText(
                    this,
                    "Удаление отменено: недопустимые пути файлов",
                    Toast.LENGTH_LONG,
                ).show()
                return
            }

            val protectedPaths = examSessionStore.loadAll()
                .flatMap { listOfNotNull(it.videoPath, it.gpxPath) }
                .mapNotNull { path ->
                    runCatching { File(path).canonicalPath }.getOrNull()
                }
                .toSet()

            val tripPaths = listOf(video, route, sensors)
                .filter { it.exists() }
                .map { it.canonicalPath }

            if (tripPaths.any { it in protectedPaths }) {
                Toast.makeText(
                    this,
                    "Удаление отменено: файл связан с экзаменом",
                    Toast.LENGTH_LONG,
                ).show()
                return
            }

            AlertDialog.Builder(this)
                .setTitle("УДАЛИТЬ ПОЕЗДКУ?")
                .setMessage(
                    "Будут удалены видео, GPS-маршрут и данные датчиков этой поездки. " +
                        "Восстановить их будет невозможно."
                )
                .setNegativeButton("ОТМЕНА", null)
                .setPositiveButton("УДАЛИТЬ") { _, _ ->
                    val files = listOf(video, route, sensors)
                    var failed = false

                    files.filter { it.exists() }.forEach { file ->
                        if (!file.delete()) failed = true
                    }

                    Toast.makeText(
                        this,
                        if (failed) {
                            "Не все файлы удалось удалить"
                        } else {
                            "Поездка удалена"
                        },
                        Toast.LENGTH_LONG,
                    ).show()
                }
                .show()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка проверки файлов: ${e.message}",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun createTripArchive(video: File) {
        try {
            val time =
                video.name
                    .removePrefix("autodrom_")
                    .removeSuffix(".mp4")

            val route = File(routesDir, "route_$time.gpx")
            val sensors = File(routesDir, "sensors_$time.csv")
            val zipFile = File(cacheDir, "Поездка_$time.zip")

            ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
                fun addFile(
                    file: File,
                    name: String,
                ) {
                    if (file.exists() && file.length() > 0) {
                        zip.putNextEntry(ZipEntry(name))
                        file.inputStream().buffered().use {
                            it.copyTo(zip)
                        }
                        zip.closeEntry()
                    }
                }

                addFile(video, "video.mp4")
                addFile(route, "route.gpx")
                addFile(sensors, "sensors.csv")

                val info =
                    """
                    Поездка: $time
                    Видео: ${video.exists()}
                    GPS-маршрут: ${route.exists()}
                    Датчики: ${sensors.exists()}
                    """.trimIndent()

                zip.putNextEntry(ZipEntry("info.txt"))
                zip.write(info.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            selectedArchive = zipFile

            val intent =
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                    putExtra(Intent.EXTRA_TITLE, zipFile.name)
                }

            startActivityForResult(intent, 202)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка создания архива: ${e.message}",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun exportAutodromMarks() {
        try {
            val marksFile = autodromMarksFile()

            if (!marksFile.exists() || marksFile.length() == 0L) {
                Toast.makeText(
                    this,
                    "Сначала сохраните GPS-точки",
                    Toast.LENGTH_LONG,
                ).show()
                return
            }

            selectedArchive = marksFile

            val intent =
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/csv"
                    putExtra(
                        Intent.EXTRA_TITLE,
                        "Разметка_автодрома.csv",
                    )
                }

            startActivityForResult(intent, 203)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка экспорта: ${e.message}",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun exportAutodromMeasurements() {
        try {
            val measurementsFile =
                autodromMeasurementsFile()

            if (!measurementsFile.exists() ||
                measurementsFile.length() == 0L
            ) {
                Toast.makeText(
                    this,
                    "Сначала выполните измерения автодрома",
                    Toast.LENGTH_LONG,
                ).show()
                return
            }

            selectedArchive = measurementsFile

            val intent =
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/csv"
                    putExtra(
                        Intent.EXTRA_TITLE,
                        "GPS_измерения_автодрома.csv",
                    )
                }

            startActivityForResult(intent, 204)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка экспорта измерений: ${e.message}",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun recoverRoutes() {
        routesDir
            .listFiles { file ->
                file.extension == "part"
            }?.forEach { file ->

                try {
                    FileWriter(file, true).use {
                        it.write("</trkseg>\n</trk>\n</gpx>")
                    }

                    file.renameTo(
                        File(
                            routesDir,
                            file.name.removeSuffix(".part") + ".gpx",
                        ),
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
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults,
        )

        if (requestCode == 101) {
            if (
                grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            ) {
                startGpsForScreen()
            } else {
                status.text = "Для работы GPS разрешите доступ к геолокации"
            }
            return
        }

        if (requestCode == 100) {
            if (hasPermissions()) {
                status.text = "Разрешения получены. Камера запускается"

                if (pendingRoadRecordingStart) {
                    startCamera()
                } else if (pendingRecordingStart || recordingScreenVisible) {
                    startCamera()
                }

                if (autodromView != null && !tracking) {
                    try {
                        locationManager.requestLocationUpdates(
                            LocationManager.GPS_PROVIDER,
                            1000L,
                            1f,
                            this,
                        )
                        gpsUpdatesActive = true
                        mapGpsActive = true
                        status.text = "GPS запущен. Ожидаем координаты"
                    } catch (e: SecurityException) {
                        status.text = "Нет разрешения на GPS"
                    }
                }
            } else {
                pendingRecordingStart = false
                pendingRoadRecordingStart = false

              onRecordingStarted = null
                status.text = "Необходимо разрешить камеру и точный GPS"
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
        extras: Bundle?,
    ) {}

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        if (tracking) {
            try {
                sensorWriter?.write(
                    "${System.currentTimeMillis()}," +
                        "${event.sensor.type}," +
                        "$x,$y,$z\n",
                )
            } catch (_: Exception) {
            }
        }

        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                if (::gyroText.isInitialized) {
                    gyroText.text =
                        String.format(
                            Locale.US,
                            "ГИРОСКОП (рад/с)\nX: %.3f\nY: %.3f\nZ: %.3f",
                            x,
                            y,
                            z,
                        )
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                if (::accelText.isInitialized) {
                    accelText.text =
                        String.format(
                            Locale.US,
                            "АКСЕЛЕРОМЕТР (м/с²)\nX: %.3f\nY: %.3f\nZ: %.3f",
                            x,
                            y,
                            z,
                        )
                }
            }
        }
    }

    override fun onAccuracyChanged(
        sensor: Sensor?,
        accuracy: Int,
    ) {
    }

    private fun saveAutodromImage(
        requestCode: Int,
        uri: android.net.Uri,
    ) {
        val project = activeAutodromProject
        if (project == null) {
            Toast.makeText(this, "Сначала выберите автодром", Toast.LENGTH_LONG).show()
            return
        }

        try {
            val safeId = project.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val projectDirectory = File(filesDir, "autodrom_projects/$safeId")
            if (!projectDirectory.exists() && !projectDirectory.mkdirs()) {
                throw Exception("Не удалось создать папку автодрома")
            }

            val extension =
                when (contentResolver.getType(uri)) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    "image/gif" -> "gif"
                    else -> "jpg"
                }

            val fileName =
                when (requestCode) {
                    205 -> "scheme.$extension"
                    206 -> "satellite.$extension"
                    else -> "photo_${System.currentTimeMillis()}.$extension"
                }

            val destination = File(projectDirectory, fileName)

            contentResolver.openInputStream(uri)?.use { input ->
                destination.outputStream().buffered().use { output ->
                    input.copyTo(output)
                }
            } ?: throw Exception("Не удалось прочитать выбранное изображение")

            when (requestCode) {
                205 -> project.schemeImagePath = destination.absolutePath
                206 -> project.satelliteImagePath = destination.absolutePath
                207 -> project.photoPaths.add(destination.absolutePath)
            }

            projectStore.save(project)

            Toast.makeText(
                this,
                "Изображение сохранено для автодрома «${project.name}»",
                Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка сохранения изображения: ${e.message}",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode in 205..207) {
            if (resultCode == RESULT_OK && data?.data != null) {
                saveAutodromImage(requestCode, data.data!!)
            }
            return
        }

        if (resultCode != RESULT_OK || data?.data == null) {
            return
        }

        val sourceFile =
            when (requestCode) {
                200 -> selectedFile
                201 -> selectedVideoFile
                208 -> selectedSensorFile
                202, 203, 204 -> selectedArchive
                else -> null
            }

        if (sourceFile == null || !sourceFile.exists()) {
            Toast.makeText(
                this,
                "Файл для сохранения не найден",
                Toast.LENGTH_LONG,
            ).show()
            return
        }

        try {
            contentResolver.openOutputStream(data.data!!)?.use { output ->
                sourceFile.inputStream().buffered().use { input ->
                    input.copyTo(output)
                }
            } ?: throw Exception("Не удалось открыть файл")

            Toast.makeText(
                this,
                "Файл успешно сохранён",
                Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка сохранения: ${e.message}",
                Toast.LENGTH_LONG,
            ).show()
        } finally {
            when (requestCode) {
                200 -> selectedFile = null
                201 -> selectedVideoFile = null
                208 -> selectedSensorFile = null
                202, 203, 204 -> selectedArchive = null
            }
        }
    }

    private fun releaseSpeedTone() {
        try {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        } catch (_: RuntimeException) {
        } finally {
            toneGenerator = null
        }
    }

    override fun onDestroy() {
        if (::sensorManager.isInitialized) {
            sensorManager.unregisterListener(this)
        }
        sensorDialog = null

        if (tracking || recording != null) {
            stopCombinedRecording()
        }

        locationManager.removeUpdates(this)
        gpsUpdatesActive = false
        mapGpsActive = false

        closeWriter()
        releaseSpeedTone()
        super.onDestroy()
    }
}
