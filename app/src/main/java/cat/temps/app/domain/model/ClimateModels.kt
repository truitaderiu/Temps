package cat.temps.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class ClimateAverages(
    val todayNormalHigh: Double,
    val todayNormalLow: Double,
    val todayTempDeltaFromNormal: Double,
    val currentMonthIndex: Int,
    val currentMonthNormalPrecipMm: Double,
    val currentMonthObservedPrecipMm: Double?,
    val monthlyNormals: List<MonthlyClimateNormal>,
    val baselineLabel: String,
)

@Serializable
data class MonthlyClimateNormal(
    val month: Int,
    val avgHigh: Double,
    val avgLow: Double,
    val avgPrecipMm: Double,
)
