package kz.avtodrom.pavlodar

/**
 * Статус выполнения отдельного этапа экзамена.
 */
enum class ExamStageStatus {
    NOT_STARTED,
    IN_PROGRESS,
    COMPLETED,
    COMPLETED_WITH_ERRORS,
    NOT_COMPLETED
}

/**
 * Описание этапа и доступные для него нарушения.
 */
data class ExamStageDefinition(
    val id: String,
    val title: String,
    val errorOptions: List<String>
)

/**
 * Одна зафиксированная ошибка.
 */
data class ExamViolation(
    val id: String,
    val stageId: String,
    val description: String,
    val elapsedTimeMs: Long,
    val videoOffsetMs: Long? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val gpsAccuracyMeters: Float? = null,
    val penaltyPoints: Int? = null,
    val comment: String? = null,
    val cancelled: Boolean = false
)

/**
 * Результат прохождения одного этапа.
 */
data class ExamStageResult(
    val stageId: String,
    val status: ExamStageStatus = ExamStageStatus.NOT_STARTED,
    val startedAtElapsedMs: Long? = null,
    val finishedAtElapsedMs: Long? = null,
    val durationSeconds: Long = 0,
    val violations: List<ExamViolation> = emptyList()
)

/**
 * Полная экзаменационная сессия.
 */
data class ExamSession(
    val id: String,
    val studentName: String = "",
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long? = null,
    val totalDurationSeconds: Long = 0,
    val stages: List<ExamStageResult>,
    val videoPath: String? = null,
    val gpxPath: String? = null
)

/**
 * Согласованный маршрут Drive Pro.
 *
 * Варианты ошибок предназначены для учебной фиксации.
 * Официальные штрафные баллы здесь не задаются.
 */
object ExamRoute {

    val stages = listOf(

        ExamStageDefinition(
            id = "start",
            title = "Старт",
            errorOptions = listOf(
                "Не пристёгнут ремень безопасности",
                "Не подготовился к началу движения",
                "Не включил указатель поворота",
                "Заглох двигатель"
            )
        ),

        ExamStageDefinition(
            id = "hill",
            title = "Эстакада",
            errorOptions = listOf(
                "Откат на эстакаде",
                "Заглох двигатель",
                "Неправильная остановка",
                "Сбил ограничитель"
            )
        ),

        ExamStageDefinition(
            id = "railway",
            title = "Железнодорожный переезд",
            errorOptions = listOf(
                "Не остановился перед переездом",
                "Пересёк стоп-линию",
                "Не убедился в безопасности проезда",
                "Заглох двигатель"
            )
        ),

        ExamStageDefinition(
            id = "traffic_straight_1",
            title = "Светофор прямо",
            errorOptions = listOf(
                "Начал движение на запрещающий сигнал",
                "Пересёк стоп-линию",
                "Неправильно выбрал полосу",
                "Нарушил траекторию движения"
            )
        ),

        ExamStageDefinition(
            id = "corner_90",
            title = "Угол 90°",
            errorOptions = listOf(
                "Сбил стойку",
                "Нарушил траекторию",
                "Выехал за границы упражнения",
                "Заглох двигатель"
            )
        ),

        ExamStageDefinition(
            id = "snake",
            title = "Змейка",
            errorOptions = listOf(
                "Сбил стойку",
                "Нарушил последовательность объезда",
                "Нарушил траекторию",
                "Выехал за границы упражнения"
            )
        ),

        ExamStageDefinition(
            id = "traffic_straight_2",
            title = "Светофор прямо",
            errorOptions = listOf(
                "Начал движение на запрещающий сигнал",
                "Пересёк стоп-линию",
                "Неправильно выбрал полосу",
                "Нарушил траекторию движения"
            )
        ),

        ExamStageDefinition(
            id = "traffic_left",
            title = "Светофор налево",
            errorOptions = listOf(
                "Начал движение на запрещающий сигнал",
                "Не включил указатель поворота",
                "Не занял нужное положение",
                "Нарушил траекторию поворота"
            )
        ),

        ExamStageDefinition(
            id = "garage",
            title = "Гараж — заезд задним ходом",
            errorOptions = listOf(
                "Сбил ограничитель",
                "Нарушил траекторию",
                "Не завершил парковку",
                "Неправильно расположил автомобиль"
            )
        ),

        ExamStageDefinition(
            id = "parallel_parking",
            title = "Параллельная парковка",
            errorOptions = listOf(
                "Сбил ограничитель",
                "Нарушил траекторию",
                "Неправильно расположил автомобиль",
                "Не завершил парковку"
            )
        ),

        ExamStageDefinition(
            id = "traffic_left_pedestrian",
            title = "Светофор налево с пропуском пешехода",
            errorOptions = listOf(
                "Не уступил дорогу пешеходу",
                "Начал движение на запрещающий сигнал",
                "Пересёк стоп-линию",
                "Не включил указатель поворота",
                "Нарушил траекторию поворота"
            )
        ),

        ExamStageDefinition(
            id = "finish",
            title = "Финиш",
            errorOptions = listOf(
                "Остановился вне установленной зоны",
                "Не выполнил требование инструктора",
                "Неправильно завершил движение",
                "Другое нарушение"
            )
        )
    )
}

/**
 * Общие учебные замечания, не привязанные к одному упражнению.
 * Они не начисляют официальные штрафные баллы.
 */
object ExamGeneralErrors {
    val options = listOf(
        "Заглох двигатель",
        "Не выполнил команду инструктора",
        "Неправильное использование органов управления",
        "Другое замечание"
    )
}
