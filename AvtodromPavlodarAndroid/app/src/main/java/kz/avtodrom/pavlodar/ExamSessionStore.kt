package kz.avtodrom.pavlodar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ExamSessionStore(context: Context) {
    private val directory = File(context.filesDir, "exam_sessions")

    init {
        directory.mkdirs()
    }

    fun save(session: ExamSession): Boolean {
        return try {
            val json = JSONObject().apply {
                put("id", session.id)
                put("studentName", session.studentName)
                put("startedAtEpochMs", session.startedAtEpochMs)
                put("finishedAtEpochMs", session.finishedAtEpochMs ?: JSONObject.NULL)
                put("totalDurationSeconds", session.totalDurationSeconds)
                put("videoPath", session.videoPath ?: JSONObject.NULL)
                put("gpxPath", session.gpxPath ?: JSONObject.NULL)

                put("stages", JSONArray().apply {
                    session.stages.forEach { stage ->
                        put(JSONObject().apply {
                            put("stageId", stage.stageId)
                            put("status", stage.status.name)
                            put("startedAtElapsedMs", stage.startedAtElapsedMs ?: JSONObject.NULL)
                            put("finishedAtElapsedMs", stage.finishedAtElapsedMs ?: JSONObject.NULL)
                            put("durationSeconds", stage.durationSeconds)

                            put("violations", JSONArray().apply {
                                stage.violations.forEach { violation ->
                                    put(JSONObject().apply {
                                        put("id", violation.id)
                                        put("stageId", violation.stageId)
                                        put("description", violation.description)
                                        put("elapsedTimeMs", violation.elapsedTimeMs)
                                        put("videoOffsetMs", violation.videoOffsetMs ?: JSONObject.NULL)
                                        put("latitude", violation.latitude ?: JSONObject.NULL)
                                        put("longitude", violation.longitude ?: JSONObject.NULL)
                                        put("gpsAccuracyMeters", violation.gpsAccuracyMeters?.toDouble() ?: JSONObject.NULL)
                                        put("penaltyPoints", violation.penaltyPoints ?: JSONObject.NULL)
                                        put("comment", violation.comment ?: JSONObject.NULL)
                                        put("cancelled", violation.cancelled)
                                    })
                                }
                            })
                        })
                    }
                })
            }

            val target = File(directory, "${session.id}.json")
            val temporary = File(directory, "${session.id}.json.tmp")
            temporary.writeText(json.toString(2))
            if (target.exists()) target.delete()
            temporary.renameTo(target)
        } catch (_: Exception) {
            false
        }
    }

    fun loadAll(): List<ExamSession> {
        return directory.listFiles { file ->
            file.extension == "json"
        }?.mapNotNull { file ->
            try {
                val json = JSONObject(file.readText())
                val stagesJson = json.optJSONArray("stages") ?: JSONArray()

                val stages = (0 until stagesJson.length()).map { index ->
                    val stageJson = stagesJson.getJSONObject(index)
                    val violationsJson = stageJson.optJSONArray("violations") ?: JSONArray()

                    val violations = (0 until violationsJson.length()).map { violationIndex ->
                        val item = violationsJson.getJSONObject(violationIndex)

                        ExamViolation(
                            id = item.getString("id"),
                            stageId = item.getString("stageId"),
                            description = item.getString("description"),
                            elapsedTimeMs = item.getLong("elapsedTimeMs"),
                            videoOffsetMs = item.nullableLong("videoOffsetMs"),
                            latitude = item.nullableDouble("latitude"),
                            longitude = item.nullableDouble("longitude"),
                            gpsAccuracyMeters = item.nullableDouble("gpsAccuracyMeters")?.toFloat(),
                            penaltyPoints = item.nullableInt("penaltyPoints"),
                            comment = item.optString("comment").takeIf { it.isNotBlank() },
                            cancelled = item.optBoolean("cancelled", false)
                        )
                    }

                    ExamStageResult(
                        stageId = stageJson.getString("stageId"),
                        status = runCatching {
                            ExamStageStatus.valueOf(stageJson.getString("status"))
                        }.getOrDefault(ExamStageStatus.NOT_STARTED),
                        startedAtElapsedMs = stageJson.nullableLong("startedAtElapsedMs"),
                        finishedAtElapsedMs = stageJson.nullableLong("finishedAtElapsedMs"),
                        durationSeconds = stageJson.optLong("durationSeconds"),
                        violations = violations
                    )
                }

                ExamSession(
                    id = json.getString("id"),
                    studentName = json.optString("studentName"),
                    startedAtEpochMs = json.getLong("startedAtEpochMs"),
                    finishedAtEpochMs = json.nullableLong("finishedAtEpochMs"),
                    totalDurationSeconds = json.optLong("totalDurationSeconds"),
                    stages = stages,
                    videoPath = json.optString("videoPath").takeIf { it.isNotBlank() },
                    gpxPath = json.optString("gpxPath").takeIf { it.isNotBlank() }
                )
            } catch (_: Exception) {
                null
            }
        }?.sortedByDescending { it.startedAtEpochMs } ?: emptyList()
    }

    private fun JSONObject.nullableLong(key: String): Long? =
        if (isNull(key) || !has(key)) null else optLong(key)

    private fun JSONObject.nullableInt(key: String): Int? =
        if (isNull(key) || !has(key)) null else optInt(key)

    private fun JSONObject.nullableDouble(key: String): Double? =
        if (isNull(key) || !has(key)) null else optDouble(key)
}
