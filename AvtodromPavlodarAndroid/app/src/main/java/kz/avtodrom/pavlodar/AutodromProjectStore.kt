package kz.avtodrom.pavlodar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class AutodromProjectStore(context: Context) {
    private val directory = File(context.filesDir, "autodrom_projects")

    init {
        directory.mkdirs()
    }

    /** Каталог материалов конкретного автодрома. */
    fun projectDirectory(projectId: String): File {
        require(projectId.matches(Regex("[A-Za-z0-9_-]+"))) {
            "Недопустимый идентификатор автодрома"
        }
        return File(directory, projectId).apply { mkdirs() }
    }

    fun marksFile(projectId: String): File =
        File(projectDirectory(projectId), "autodrom_marks.csv")

    fun measurementsFile(projectId: String): File =
        File(projectDirectory(projectId), "autodrom_measurements.csv")

    fun save(project: AutodromProject) {
        val json =
            JSONObject().apply {
                put("id", project.id)
                put("name", project.name)
                put("schemeImagePath", project.schemeImagePath)
                put("satelliteImagePath", project.satelliteImagePath)
                put(
                    "photoPaths",
                    JSONArray().apply {
                        project.photoPaths.forEach { put(it) }
                    },
                )

                put(
                    "boundaryPoints",
                    JSONArray().apply {
                        project.boundaryPoints.forEach { point -> put(point.toJson()) }
                    },
                )

                put("roadPoints", pointsToJson(project.roadPoints))
                put("leftRoadEdge", pointsToJson(project.leftRoadEdge))
                put("rightRoadEdge", pointsToJson(project.rightRoadEdge))
                if (project.roadWidthMeters != null) {
                    put("roadWidthMeters", project.roadWidthMeters)
                } else {
                    put("roadWidthMeters", JSONObject.NULL)
                }

                put(
                    "exercises",
                    JSONArray().apply {
                        project.exercises.forEach { exercise ->
                            put(
                                JSONObject().apply {
                                    put("name", exercise.name)
                                    put("start", exercise.start?.toJson())
                                    put("end", exercise.end?.toJson())
                                },
                            )
                        }
                    },
                )

                put(
                    "objects",
                    JSONArray().apply {
                        project.objects.forEach { obj ->
                            put(obj.toJson())
                        }
                    },
                )
            }

        File(directory, "${project.id}.json").writeText(json.toString(2))
    }

    fun loadAll(): List<AutodromProject> {
        return directory.listFiles { file ->
            file.extension == "json"
        }?.mapNotNull { file ->
            try {
                val json = JSONObject(file.readText())

                val boundaries = mutableListOf<AutodromPoint>()
                val boundaryArray = json.optJSONArray("boundaryPoints") ?: JSONArray()

                for (i in 0 until boundaryArray.length()) {
                    boundaries.add(boundaryArray.getJSONObject(i).toPoint())
                }

                fun readPoints(key: String): MutableList<AutodromPoint> {
                    val result = mutableListOf<AutodromPoint>()
                    val array = json.optJSONArray(key) ?: JSONArray()
                    for (i in 0 until array.length()) {
                        result.add(array.getJSONObject(i).toPoint())
                    }
                    return result
                }

                val roadPoints = readPoints("roadPoints")
                val leftRoadEdge = readPoints("leftRoadEdge")
                val rightRoadEdge = readPoints("rightRoadEdge")
                val roadWidthMeters =
                    if (json.isNull("roadWidthMeters")) {
                        null
                    } else {
                        json.optDouble("roadWidthMeters").takeIf { it.isFinite() }
                    }

                val exercises = mutableListOf<AutodromExercise>()
                val exerciseArray = json.optJSONArray("exercises") ?: JSONArray()

                for (i in 0 until exerciseArray.length()) {
                    val item = exerciseArray.getJSONObject(i)

                    exercises.add(
                        AutodromExercise(
                            name = item.getString("name"),
                            start = item.optJSONObject("start")?.toPoint(),
                            end = item.optJSONObject("end")?.toPoint(),
                        ),
                    )
                }

                val objects = mutableListOf<AutodromObject>()
                val objectArray = json.optJSONArray("objects") ?: JSONArray()

                for (i in 0 until objectArray.length()) {
                    val item = objectArray.getJSONObject(i)
                    val point = item.toPoint()

                    objects.add(
                        AutodromObject(
                            name = point.name,
                            latitude = point.latitude,
                            longitude = point.longitude,
                            accuracy = point.accuracy,
                        ),
                    )
                }

                AutodromProject(
                    id = json.getString("id"),
                    name = json.getString("name"),
                    boundaryPoints = boundaries,
                    exercises = exercises,
                    objects = objects,
                    schemeImagePath =
                        json.optString(
                            "schemeImagePath",
                            "",
                        ).takeIf { it.isNotBlank() },
                    satelliteImagePath =
                        json.optString(
                            "satelliteImagePath",
                            "",
                        ).takeIf { it.isNotBlank() },
                    photoPaths =
                        mutableListOf<String>().apply {
                            val photos =
                                json.optJSONArray("photoPaths")
                                    ?: JSONArray()
                            for (i in 0 until photos.length()) {
                                add(photos.getString(i))
                            }
                        },
                    roadPoints = roadPoints,
                    leftRoadEdge = leftRoadEdge,
                    rightRoadEdge = rightRoadEdge,
                    roadWidthMeters = roadWidthMeters,
                )
            } catch (_: Exception) {
                null
            }
        } ?: emptyList()
    }

    fun saveActiveProjectId(projectId: String) {
        val preferences =
            directory.parentFile
                ?.let { File(it, "active_autodrom.properties") }

        preferences?.writeText(projectId)
    }

    fun loadActiveProjectId(): String? {
        val preferences =
            directory.parentFile
                ?.let { File(it, "active_autodrom.properties") }

        return preferences
            ?.takeIf { it.exists() }
            ?.readText()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    fun delete(projectId: String): Boolean {
        if (!projectId.matches(Regex("[A-Za-z0-9_-]+"))) {
            return false
        }

        return File(directory, "$projectId.json").delete()
    }

    private fun pointsToJson(points: List<AutodromPoint>): JSONArray {
        return JSONArray().apply {
            points.forEach { put(it.toJson()) }
        }
    }

    private fun AutodromPoint.toJson(): JSONObject {
        return JSONObject().apply {
            put("name", name)
            put("latitude", latitude)
            put("longitude", longitude)
            put("accuracy", accuracy.toDouble())
        }
    }

    private fun AutodromObject.toJson(): JSONObject {
        return AutodromPoint(
            name = name,
            latitude = latitude,
            longitude = longitude,
            accuracy = accuracy,
        ).toJson()
    }

    private fun JSONObject.toPoint(): AutodromPoint {
        return AutodromPoint(
            name = getString("name"),
            latitude = getDouble("latitude"),
            longitude = getDouble("longitude"),
            accuracy = getDouble("accuracy").toFloat(),
        )
    }
}
