package kz.avtodrom.pavlodar

/**
 * Официальные штрафные баллы практического экзамена
 * для категорий B, B1, C, C1, D, D1.
 *
 * Источник: приложение 5 к Правилам приема экзаменов
 * и выдачи водительских удостоверений РК.
 * Редакция с изменениями от 05.10.2026,
 * действующими с 09.10.2026.
 *
 * Эти правила не означают, что приложение самостоятельно
 * может подтвердить все нарушения. Часть событий требует
 * датчиков автодрома или подтверждения инструктора.
 */
data class OfficialExamRule(
    val id: String,
    val tableNumber: Int,
    val exercise: String,
    val description: String,
    val penaltyPoints: Int,
    val exclusiveGroup: String? = null,
    val repeatEverySeconds: Int? = null
)

object OfficialExamRules {

    const val PASS_MAX_POINTS = 99

    const val SPEED_LIMIT_KMH = 20

    const val SPEED_PENALTY_POINTS = 5

    const val SPEED_PENALTY_INTERVAL_SECONDS = 5

    const val TOTAL_TIME_EXCEEDED_POINTS = 50

    const val SKIPPED_EXERCISE_POINTS = 100

    const val COLLISION_POINTS = 100

    /**
     * Официальный комплекс категории B состоит
     * из следующих десяти упражнений.
     */
    val exercises = listOf(
        "Старт",
        "Крутой подъем и спуск",
        "Проезд пешеходного перехода в зоне регулируемого перекрестка",
        "Повороты на нерегулируемых перекрестках",
        "Разворот и парковка",
        "Параллельная парковка задним ходом",
        "Проезд регулируемого перекрестка",
        "Проезд нерегулируемого железнодорожного переезда",
        "Аварийная остановка",
        "Финиш"
    )

    /**
     * Официальные нарушения и штрафные баллы.
     *
     * Для стартовых временных порогов используется
     * одна exclusiveGroup: баллы за 20 и 30 секунд
     * нельзя складывать между собой.
     *
     * Для превышения скорости баллы начисляются
     * повторно за каждый интервал в 5 секунд.
     */
    val rules = listOf(

        // Таблица 1. Старт

        OfficialExamRule(
            id = "start_30_seconds",
            tableNumber = 1,
            exercise = "Старт",
            description = "Не начал движение в течение 30 секунд после сигнала «Старт»",
            penaltyPoints = 50,
            exclusiveGroup = "start_delay"
        ),

        OfficialExamRule(
            id = "start_20_seconds",
            tableNumber = 1,
            exercise = "Старт",
            description = "Не начал движение в течение 20 секунд после сигнала «Старт»",
            penaltyPoints = 25,
            exclusiveGroup = "start_delay"
        ),

        OfficialExamRule(
            id = "start_seat_belt",
            tableNumber = 1,
            exercise = "Старт",
            description = "Не пристегнул ремень безопасности",
            penaltyPoints = 5
        ),

        OfficialExamRule(
            id = "start_left_indicator",
            tableNumber = 1,
            exercise = "Старт",
            description = "Пересек линию «Старт» с выключенным указателем левого поворота",
            penaltyPoints = 5
        ),

        OfficialExamRule(
            id = "start_indicator_off",
            tableNumber = 1,
            exercise = "Старт",
            description = "Не выключил указатель левого поворота на участке не более 10 метров после линии «Старт»",
            penaltyPoints = 5
        ),

        // Таблица 2. Крутой подъем и спуск

        OfficialExamRule(
            id = "hill_stop_position",
            tableNumber = 2,
            exercise = "Крутой подъем и спуск",
            description = "При остановке не пересек линию фиксации задним габаритом или пересек линию «Стоп»",
            penaltyPoints = 25
        ),

        OfficialExamRule(
            id = "hill_early_start",
            tableNumber = 2,
            exercise = "Крутой подъем и спуск",
            description = "Начал движение ранее чем через 3 секунды после остановки",
            penaltyPoints = 25
        ),

        OfficialExamRule(
            id = "hill_no_start",
            tableNumber = 2,
            exercise = "Крутой подъем и спуск",
            description = "Не начал движение в течение 30 секунд после остановки",
            penaltyPoints = 25
        ),

        OfficialExamRule(
            id = "hill_rollback",
            tableNumber = 2,
            exercise = "Крутой подъем и спуск",
            description = "Откат транспортного средства более чем на 0,2 метра",
            penaltyPoints = 25
        ),

        // Таблица 3. Пешеходный переход в зоне регулируемого перекрестка

        OfficialExamRule(
            id = "pedestrian_marking",
            tableNumber = 3,
            exercise = "Проезд пешеходного перехода в зоне регулируемого перекрестка",
            description = "Наехал на разметку 1.14.3 или пересек ее при остановке",
            penaltyPoints = 25
        ),

        OfficialExamRule(
            id = "pedestrian_early_start",
            tableNumber = 3,
            exercise = "Проезд пешеходного перехода в зоне регулируемого перекрестка",
            description = "Начал движение ранее чем через 3 секунды после остановки",
            penaltyPoints = 25
        ),

        OfficialExamRule(
            id = "pedestrian_no_start",
            tableNumber = 3,
            exercise = "Проезд пешеходного перехода в зоне регулируемого перекрестка",
            description = "Не начал движение в течение 30 секунд после остановки",
            penaltyPoints = 25
        ),

        // Таблица 4. Повороты на нерегулируемых перекрестках

        OfficialExamRule(
            id = "unregulated_line",
            tableNumber = 4,
            exercise = "Повороты на нерегулируемых перекрестках",
            description = "Наехал колесом на контрольную линию",
            penaltyPoints = 20
        ),

        OfficialExamRule(
            id = "unregulated_time",
            tableNumber = 4,
            exercise = "Повороты на нерегулируемых перекрестках",
            description = "Затратил на выполнение упражнения более 2 минут",
            penaltyPoints = 15
        ),

        // Таблица 5. Разворот и парковка

        OfficialExamRule(
            id = "turn_parking_position",
            tableNumber = 5,
            exercise = "Разворот и парковка",
            description = "Не коснулся задними колесами линии фиксации выполнения упражнения",
            penaltyPoints = 20
        ),

        OfficialExamRule(
            id = "turn_parking_line",
            tableNumber = 5,
            exercise = "Разворот и парковка",
            description = "Наехал колесом на контрольную линию",
            penaltyPoints = 20
        ),

        OfficialExamRule(
            id = "turn_parking_time",
            tableNumber = 5,
            exercise = "Разворот и парковка",
            description = "Затратил на выполнение упражнения более 2 минут",
            penaltyPoints = 15
        ),

        // Таблица 6. Параллельная парковка задним ходом

        OfficialExamRule(
            id = "parallel_parking_position",
            tableNumber = 6,
            exercise = "Параллельная парковка задним ходом",
            description = "Не установил правые переднее и заднее колеса на линию фиксации упражнения",
            penaltyPoints = 20
        ),

        OfficialExamRule(
            id = "parallel_parking_line",
            tableNumber = 6,
            exercise = "Параллельная парковка задним ходом",
            description = "Наехал колесом на контрольную линию",
            penaltyPoints = 20
        ),

        OfficialExamRule(
            id = "parallel_parking_time",
            tableNumber = 6,
            exercise = "Параллельная парковка задним ходом",
            description = "Затратил на выполнение упражнения более 2 минут",
            penaltyPoints = 15
        ),

        // Таблица 7. Проезд регулируемого перекрестка

        OfficialExamRule(
            id = "traffic_red",
            tableNumber = 7,
            exercise = "Проезд регулируемого перекрестка",
            description = "Выехал на перекресток или пересек линию «Стоп» при запрещающем сигнале светофора",
            penaltyPoints = 100
        ),

        OfficialExamRule(
            id = "traffic_over_30_seconds",
            tableNumber = 7,
            exercise = "Проезд регулируемого перекрестка",
            description = "На проезд перекрестка при разрешающем сигнале затрачено более 30 секунд",
            penaltyPoints = 50,
            exclusiveGroup = "traffic_time"
        ),

        OfficialExamRule(
            id = "traffic_over_20_seconds",
            tableNumber = 7,
            exercise = "Проезд регулируемого перекрестка",
            description = "На проезд перекрестка при разрешающем сигнале затрачено более 20 секунд",
            penaltyPoints = 20,
            exclusiveGroup = "traffic_time"
        ),

        OfficialExamRule(
            id = "traffic_indicator",
            tableNumber = 7,
            exercise = "Проезд регулируемого перекрестка",
            description = "Не включил соответствующий указатель поворота при повороте направо или налево",
            penaltyPoints = 5
        ),

        // Таблица 8. Железнодорожный переезд

        OfficialExamRule(
            id = "railway_stop_line",
            tableNumber = 8,
            exercise = "Проезд нерегулируемого железнодорожного переезда",
            description = "Наехал на линию «Стоп» или пересек ее до остановки",
            penaltyPoints = 25
        ),

        OfficialExamRule(
            id = "railway_early_start",
            tableNumber = 8,
            exercise = "Проезд нерегулируемого железнодорожного переезда",
            description = "Начал движение ранее чем через 3 секунды после остановки",
            penaltyPoints = 25
        ),

        // Таблица 9. Аварийная остановка

        OfficialExamRule(
            id = "emergency_stop",
            tableNumber = 9,
            exercise = "Аварийная остановка",
            description = "Не остановился в течение 2 секунд после сигнала и/или не включил аварийную сигнализацию в течение 3 секунд после остановки",
            penaltyPoints = 20
        ),

        OfficialExamRule(
            id = "emergency_hazard_off",
            tableNumber = 9,
            exercise = "Аварийная остановка",
            description = "Перед началом движения не выключил аварийную световую сигнализацию",
            penaltyPoints = 10
        ),

        // Таблица 10. Финиш

        OfficialExamRule(
            id = "finish_indicator",
            tableNumber = 10,
            exercise = "Финиш",
            description = "Не включил указатель правого поворота до пересечения финишной линии",
            penaltyPoints = 5
        ),

        // Таблица 11. Общие нарушения

        OfficialExamRule(
            id = "total_time_exceeded",
            tableNumber = 11,
            exercise = "Общие условия",
            description = "Превысил общее время выполнения испытательных упражнений",
            penaltyPoints = 50
        ),

        OfficialExamRule(
            id = "exercise_skipped",
            tableNumber = 11,
            exercise = "Общие условия",
            description = "Пропустил хотя бы одно упражнение, предусмотренное комплексом",
            penaltyPoints = 100
        ),

        OfficialExamRule(
            id = "collision",
            tableNumber = 11,
            exercise = "Общие условия",
            description = "Совершил столкновение с другим транспортным средством или наезд на препятствие",
            penaltyPoints = 100
        ),

        OfficialExamRule(
            id = "speed_exceeded",
            tableNumber = 11,
            exercise = "Общие условия",
            description = "Превысил скорость движения более 20 км/ч",
            penaltyPoints = SPEED_PENALTY_POINTS,
            repeatEverySeconds = SPEED_PENALTY_INTERVAL_SECONDS
        )
    )

    fun findRule(id: String): OfficialExamRule? {
        return rules.find { it.id == id }
    }

    fun rulesForTable(tableNumber: Int): List<OfficialExamRule> {
        return rules.filter { it.tableNumber == tableNumber }
    }
}
