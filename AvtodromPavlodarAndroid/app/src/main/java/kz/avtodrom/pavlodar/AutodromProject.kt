package kz.avtodrom.pavlodar

data class AutodromProject(
    val id: String,
    val name: String,
    val boundaryPoints: MutableList<AutodromPoint> = mutableListOf(),
    val exercises: MutableList<AutodromExercise> = mutableListOf(),
    val objects: MutableList<AutodromObject> = mutableListOf(),
    var schemeImagePath: String? = null,
    var satelliteImagePath: String? = null,
    val photoPaths: MutableList<String> = mutableListOf(),
    val roadPoints: MutableList<AutodromPoint> = mutableListOf(),
    val leftRoadEdge: MutableList<AutodromPoint> = mutableListOf(),
    val rightRoadEdge: MutableList<AutodromPoint> = mutableListOf(),
    var roadWidthMeters: Double? = null,
)

data class AutodromPoint(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
)

data class AutodromExercise(
    val name: String,
    val start: AutodromPoint? = null,
    val end: AutodromPoint? = null,
)

data class AutodromObject(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
)
