package kz.avtodrom.pavlodar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import java.io.File
import java.util.Locale

enum class AutodromMapMode {
    SCHEME,
    SATELLITE,
}

class AutodromView(
    context: Context,
    private val mode: AutodromMapMode,
    private val project: AutodromProject,
) : View(context) {
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = true
        }

    private val mapBitmap: Bitmap? by lazy {
        val imagePath =
            if (mode == AutodromMapMode.SATELLITE) {
                project.satelliteImagePath
            } else {
                project.schemeImagePath
            }

        imagePath
            ?.let { File(it) }
            ?.takeIf { it.isFile }
            ?.let { BitmapFactory.decodeFile(it.absolutePath) }
    }

    private var currentLat: Double? = null
    private var currentLon: Double? = null
    private var currentSpeed: Float? = null
    private var currentAccuracy: Float? = null

    private var recordedRoute: List<AutodromPoint> = emptyList()

    fun setRecordedRoute(points: List<AutodromPoint>) {
        recordedRoute = points.toList()
        invalidate()
    }

    private val minLat: Double?
        get() = project.boundaryPoints.minOfOrNull { it.latitude }

    private val maxLat: Double?
        get() = project.boundaryPoints.maxOfOrNull { it.latitude }

    private val minLon: Double?
        get() = project.boundaryPoints.minOfOrNull { it.longitude }

    private val maxLon: Double?
        get() = project.boundaryPoints.maxOfOrNull { it.longitude }

    fun updateLocation(
        lat: Double,
        lon: Double,
        speed: Float,
        accuracy: Float,
    ) {
        currentLat = lat
        currentLon = lon
        currentSpeed = speed
        currentAccuracy = accuracy
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        canvas.drawColor(Color.rgb(235, 238, 230))

        val bitmap = mapBitmap
        val density = resources.displayMetrics.density
        val margin = 8f * density
        val bottomSpace =
            if (mode == AutodromMapMode.SATELLITE) {
                72f * density
            } else {
                margin
            }

        val availableWidth = width - margin * 2
        val availableHeight = height - bottomSpace - margin

        val mapRect =
            if (bitmap != null) {
                val scale =
                    minOf(
                        availableWidth / bitmap.width,
                        availableHeight / bitmap.height,
                    )
                val mapWidth = bitmap.width * scale
                val mapHeight = bitmap.height * scale
                val left = (width - mapWidth) / 2f

                RectF(left, margin, left + mapWidth, margin + mapHeight)
            } else {
                RectF(
                    margin + 12f * density,
                    margin + 12f * density,
                    width - margin - 12f * density,
                    height - bottomSpace - margin - 12f * density,
                )
            }

        if (bitmap != null) {
            canvas.drawBitmap(bitmap, null, mapRect, paint)
            drawBoundaryOverlay(canvas, mapRect, density)

            if (mode == AutodromMapMode.SATELLITE) {
                drawCarMarker(canvas, mapRect, density)
            }
        } else {
            drawAutomaticScheme(canvas, mapRect, density)
        }

        if (mode == AutodromMapMode.SATELLITE) {
            drawGpsInformation(canvas, density)
        }
    }

    private fun drawAutomaticScheme(
        canvas: Canvas,
        mapRect: RectF,
        density: Float,
    ) {
        val boundaryOrder =
            listOf(
                "Северо-западный угол",
                "Северо-восточный угол",
                "Юго-восточный угол",
                "Юго-западный угол",
            )

        val boundary =
            boundaryOrder
                .mapNotNull { name ->
                    project.boundaryPoints.find { it.name == name }
                }

        val allPoints =
            buildList {
                addAll(project.boundaryPoints)
                addAll(project.roadPoints)
                project.exercises.forEach { exercise ->
                    exercise.start?.let(::add)
                    exercise.end?.let(::add)
                }
                project.objects.forEach { obj ->
                    add(
                        AutodromPoint(
                            obj.name,
                            obj.latitude,
                            obj.longitude,
                            obj.accuracy,
                        ),
                    )
                }
            }

        if (allPoints.isEmpty()) {
            paint.color = Color.DKGRAY
            paint.textSize = 16f * density
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(
                "Нет GPS-точек для построения схемы",
                mapRect.centerX(),
                mapRect.centerY(),
                paint,
            )
            return
        }

        var minLatitude = allPoints.minOf { it.latitude }
        var maxLatitude = allPoints.maxOf { it.latitude }
        var minLongitude = allPoints.minOf { it.longitude }
        var maxLongitude = allPoints.maxOf { it.longitude }

        val latPadding = maxOf((maxLatitude - minLatitude) * 0.08, 0.00002)
        val lonPadding = maxOf((maxLongitude - minLongitude) * 0.08, 0.00002)
        minLatitude -= latPadding
        maxLatitude += latPadding
        minLongitude -= lonPadding
        maxLongitude += lonPadding

        val latRange = maxLatitude - minLatitude
        val lonRange = maxLongitude - minLongitude

        fun pointX(longitude: Double): Float =
            mapRect.left +
                ((longitude - minLongitude) / lonRange).toFloat() * mapRect.width()

        fun pointY(latitude: Double): Float =
            mapRect.bottom -
                ((latitude - minLatitude) / latRange).toFloat() * mapRect.height()

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(225, 232, 220)
        canvas.drawRoundRect(mapRect, 8f * density, 8f * density, paint)

        if (boundary.size >= 3) {
            val path = Path()
            boundary.forEachIndexed { index, point ->
                val x = pointX(point.longitude)
                val y = pointY(point.latitude)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()

            paint.color = Color.rgb(195, 215, 185)
            paint.style = Paint.Style.FILL
            canvas.drawPath(path, paint)

            paint.color = Color.rgb(45, 105, 65)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f * density
            canvas.drawPath(path, paint)
        }

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 11f * density

        boundary.forEach { point ->
            val x = pointX(point.longitude)
            val y = pointY(point.latitude)

            paint.color = Color.rgb(25, 85, 45)
            canvas.drawCircle(x, y, 6f * density, paint)

            paint.color = Color.BLACK
            canvas.drawText(point.name, x, y - 10f * density, paint)
        }

        project.exercises.forEach { exercise ->
            exercise.start?.let { point ->
                val x = pointX(point.longitude)
                val y = pointY(point.latitude)
                paint.color = Color.rgb(20, 125, 210)
                canvas.drawCircle(x, y, 7f * density, paint)
                paint.color = Color.BLACK
                canvas.drawText("${exercise.name}: начало", x, y - 11f * density, paint)
            }

            exercise.end?.let { point ->
                val x = pointX(point.longitude)
                val y = pointY(point.latitude)
                paint.color = Color.rgb(210, 90, 25)
                canvas.drawCircle(x, y, 7f * density, paint)
                paint.color = Color.BLACK
                canvas.drawText("${exercise.name}: конец", x, y - 11f * density, paint)
            }
        }

        project.objects.forEach { obj ->
            val x = pointX(obj.longitude)
            val y = pointY(obj.latitude)
            paint.color = Color.rgb(145, 65, 160)
            canvas.drawCircle(x, y, 6f * density, paint)
            paint.color = Color.BLACK
            canvas.drawText(obj.name, x, y - 10f * density, paint)
        }

        val roadContour = getRoadContourPoints()

        if (roadContour.size == 4) {
            val roadPath = Path()
            roadContour.forEachIndexed { index, point ->
                val x = pointX(point.longitude)
                val y = pointY(point.latitude)
                if (index == 0) roadPath.moveTo(x, y) else roadPath.lineTo(x, y)
            }
            roadPath.close()

            paint.style = Paint.Style.FILL
            paint.color = Color.argb(65, 25, 105, 230)
            canvas.drawPath(roadPath, paint)

            paint.style = Paint.Style.STROKE
            paint.color = Color.rgb(25, 105, 230)
            paint.strokeWidth = 4f * density
            canvas.drawPath(roadPath, paint)

            paint.style = Paint.Style.FILL
            roadContour.forEach { point ->
                val x = pointX(point.longitude)
                val y = pointY(point.latitude)
                paint.color = Color.WHITE
                canvas.drawCircle(x, y, 8f * density, paint)
                paint.color = Color.rgb(25, 105, 230)
                canvas.drawCircle(x, y, 5f * density, paint)
            }
        }

        drawRecordedRoute(canvas, mapRect, density, ::pointX, ::pointY)

        paint.style = Paint.Style.FILL
    }

    private fun getRoadContourPoints(): List<AutodromPoint> {
        val measuredNames =
            listOf(
                "ДОРОГА — Верхний левый поворот",
                "ДОРОГА — Верхний правый поворот",
                "ДОРОГА — Нижний правый поворот",
                "ДОРОГА — Нижний левый поворот",
            )

        val measured =
            measuredNames.mapNotNull { name ->
                project.roadPoints.find { it.name == name }
            }

        if (measured.size == 4) return measured

        val preliminaryNames =
            listOf(
                "Верхняя левая вершина дороги",
                "Верхняя правая вершина дороги",
                "Нижняя правая вершина дороги",
                "Нижняя левая вершина дороги",
            )

        return preliminaryNames.mapNotNull { name ->
            project.roadPoints.find { it.name == name }
        }.takeIf { it.size == 4 } ?: emptyList()
    }

    private fun drawBoundaryOverlay(
        canvas: Canvas,
        mapRect: RectF,
        density: Float,
    ) {
        val names =
            listOf(
                "Северо-западный угол",
                "Северо-восточный угол",
                "Юго-восточный угол",
                "Юго-западный угол",
            )

        val boundary =
            names.mapNotNull { name ->
                project.boundaryPoints.find { it.name == name }
            }

        if (boundary.size != 4) return

        val minLatitude = boundary.minOf { it.latitude }
        val maxLatitude = boundary.maxOf { it.latitude }
        val minLongitude = boundary.minOf { it.longitude }
        val maxLongitude = boundary.maxOf { it.longitude }

        if (maxLatitude <= minLatitude || maxLongitude <= minLongitude) return

        fun pointX(longitude: Double): Float =
            mapRect.left +
                ((longitude - minLongitude) / (maxLongitude - minLongitude)).toFloat() *
                mapRect.width()

        fun pointY(latitude: Double): Float =
            mapRect.bottom -
                ((latitude - minLatitude) / (maxLatitude - minLatitude)).toFloat() *
                mapRect.height()

        val path = Path()
        boundary.forEachIndexed { index, point ->
            val x = pointX(point.longitude)
            val y = pointY(point.latitude)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        paint.style = Paint.Style.STROKE
        paint.color = Color.rgb(0, 190, 70)
        paint.strokeWidth = 3f * density
        canvas.drawPath(path, paint)

        boundary.forEach { point ->
            val x = pointX(point.longitude)
            val y = pointY(point.latitude)

            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            canvas.drawCircle(x, y, 7f * density, paint)

            paint.color = Color.rgb(0, 150, 55)
            canvas.drawCircle(x, y, 4f * density, paint)
        }

        val roadContour = getRoadContourPoints()

        if (roadContour.size == 4) {
            val roadPath = Path()
            roadContour.forEachIndexed { index, point ->
                val x = pointX(point.longitude)
                val y = pointY(point.latitude)
                if (index == 0) roadPath.moveTo(x, y) else roadPath.lineTo(x, y)
            }
            roadPath.close()

            paint.style = Paint.Style.FILL
            paint.color = Color.argb(65, 25, 105, 230)
            canvas.drawPath(roadPath, paint)

            paint.style = Paint.Style.STROKE
            paint.color = Color.rgb(25, 105, 230)
            paint.strokeWidth = 4f * density
            canvas.drawPath(roadPath, paint)

            paint.style = Paint.Style.FILL
            roadContour.forEach { point ->
                val x = pointX(point.longitude)
                val y = pointY(point.latitude)
                paint.color = Color.WHITE
                canvas.drawCircle(x, y, 9f * density, paint)
                paint.color = Color.rgb(25, 105, 230)
                canvas.drawCircle(x, y, 6f * density, paint)
            }
        }

        drawRecordedRoute(canvas, mapRect, density, ::pointX, ::pointY)

        paint.style = Paint.Style.FILL
    }

    private fun drawRecordedRoute(
        canvas: Canvas,
        mapRect: RectF,
        density: Float,
        pointX: (Double) -> Float,
        pointY: (Double) -> Float,
    ) {
        if (recordedRoute.size < 2) return

        val path = Path()

        recordedRoute.forEachIndexed { index, point ->
            val x = pointX(point.longitude)
            val y = pointY(point.latitude)

            if (index == 0) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }
        }

        canvas.save()
        canvas.clipRect(mapRect)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = Color.rgb(35, 35, 35)
        paint.strokeWidth = 7f * density
        canvas.drawPath(path, paint)

        paint.color = Color.rgb(255, 210, 0)
        paint.strokeWidth = 4f * density
        canvas.drawPath(path, paint)

        val first = recordedRoute.first()
        val last = recordedRoute.last()

        paint.style = Paint.Style.FILL

        canvas.drawCircle(
            pointX(first.longitude),
            pointY(first.latitude),
            8f * density,
            paint.apply { color = Color.rgb(0, 190, 70) },
        )

        canvas.drawCircle(
            pointX(last.longitude),
            pointY(last.latitude),
            8f * density,
            paint.apply { color = Color.rgb(230, 45, 45) },
        )

        canvas.restore()
        paint.style = Paint.Style.FILL
    }

    private fun drawCarMarker(
        canvas: Canvas,
        mapRect: RectF,
        density: Float,
    ) {
        val lat = currentLat ?: return
        val lon = currentLon ?: return
        val minLatitude = minLat ?: return
        val maxLatitude = maxLat ?: return
        val minLongitude = minLon ?: return
        val maxLongitude = maxLon ?: return

        if (maxLatitude <= minLatitude || maxLongitude <= minLongitude) return

        val xRatio = (lon - minLongitude) / (maxLongitude - minLongitude)
        val yRatio = (maxLatitude - lat) / (maxLatitude - minLatitude)

        val x = mapRect.left + (xRatio * mapRect.width()).toFloat()
        val y = mapRect.top + (yRatio * mapRect.height()).toFloat()

        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(x, y, 13f * density, paint)

        paint.color = Color.rgb(0, 90, 255)
        canvas.drawCircle(x, y, 9f * density, paint)

        paint.color = Color.WHITE
        canvas.drawCircle(x, y, 3f * density, paint)
    }

    private fun drawGpsInformation(
        canvas: Canvas,
        density: Float,
    ) {
        val lat = currentLat
        val lon = currentLon

        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        paint.textSize = 14f * density
        paint.textAlign = Paint.Align.CENTER

        val minLatitude = minLat
        val maxLatitude = maxLat
        val minLongitude = minLon
        val maxLongitude = maxLon

        val message =
            when {
                lat == null || lon == null -> "Ожидание GPS"
                minLatitude == null || maxLatitude == null ||
                    minLongitude == null || maxLongitude == null ->
                    "Границы автодрома не размечены"
                lat in minLatitude..maxLatitude && lon in minLongitude..maxLongitude ->
                    "Вы на территории автодрома"
                else -> "Вы вне автодрома"
            }

        val coordinates =
            if (lat != null && lon != null) {
                String.format(Locale.US, "%.6f, %.6f", lat, lon)
            } else {
                "Нет координат GPS"
            }

        val speedText =
            currentSpeed?.let {
                String.format(Locale.US, "Скорость: %.1f км/ч", it)
            } ?: "Скорость: --"

        val accuracyText =
            currentAccuracy?.let {
                String.format(Locale.US, "Точность GPS: ±%.1f м", it)
            } ?: "Точность GPS: --"

        canvas.drawText(message, width / 2f, height - 64f * density, paint)
        canvas.drawText(coordinates, width / 2f, height - 46f * density, paint)
        canvas.drawText(speedText, width / 2f, height - 28f * density, paint)
        canvas.drawText(accuracyText, width / 2f, height - 10f * density, paint)
    }
}
