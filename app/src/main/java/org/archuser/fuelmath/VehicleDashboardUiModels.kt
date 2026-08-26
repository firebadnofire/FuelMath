package org.archuser.fuelmath

import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class VehicleDashboardDestination(val label: String) {
    OVERVIEW("Overview"),
    MAINTENANCE("Maintenance"),
    LOGS("Logs"),
}

enum class TrendMetric(val label: String) {
    EFFICIENCY("Efficiency"),
    ENERGY_COST("Energy cost"),
    TOTAL_COST("Total cost"),
    MAINTENANCE_COST("Maintenance cost"),
}

enum class LogFilter(val label: String) {
    ALL("All"),
    FUEL("Fuel"),
    SERVICE("Service"),
    METER("Meter"),
}

enum class MetricAction {
    NONE,
    OPEN_MAINTENANCE,
}

enum class MaintenanceUiStatus(val label: String, val rank: Int) {
    OVERDUE("Overdue", 0),
    DUE_SOON("Due Soon", 1),
    NEEDS_BASELINE("Needs Baseline", 2),
    GOOD("Good", 3),
    DISABLED("Disabled", 4),
}

data class KeyMetricUiModel(
    val label: String,
    val value: String,
    val supportingText: String? = null,
    val action: MetricAction = MetricAction.NONE,
)

data class ElectricUsageUiModel(
    val sourceLabel: String,
    val explanation: String,
    val details: List<Pair<String, String>>,
)

data class TrendUiModel(
    val metric: TrendMetric,
    val title: String,
    val primaryText: String,
    val secondaryText: String,
    val unitLabel: String,
    val points: List<ChartPoint>,
    val showArea: Boolean,
    val emptyMessage: String,
)

data class RecentActivityUiModel(
    val id: String,
    val title: String,
    val subtitle: String,
)

data class MaintenanceUiModel(
    val id: String,
    val item: MaintenanceItem,
    val rawState: MaintenanceItemState?,
    val status: MaintenanceUiStatus,
    val categoryLabel: String,
    val priorityLabel: String,
    val collapsedIndicator: String,
    val nextServiceText: String,
    val lastServiceText: String,
    val intervalText: String,
    val notes: String,
)

data class FuelLogUiModel(
    val id: String,
    val entry: FuelEntry,
    val collapsedTitle: String,
    val collapsedSummary: String,
    val details: List<Pair<String, String>>,
)

data class ServiceLogUiModel(
    val id: String,
    val log: MaintenanceServiceLog,
    val title: String,
    val summary: String,
    val details: List<Pair<String, String>>,
)

data class MeterLogUiModel(
    val id: String,
    val log: MeterLog,
    val title: String,
    val summary: String,
    val details: List<Pair<String, String>>,
)

data class VehicleDashboardUiState(
    val vehicle: Vehicle,
    val summary: VehicleSummary,
    val descriptor: String,
    val healthLabel: String,
    val maintenanceSummary: String,
    val attentionItem: MaintenanceUiModel?,
    val otherAttentionCount: Int,
    val keyMetrics: List<KeyMetricUiModel>,
    val electricUsage: ElectricUsageUiModel?,
    val trendOptions: List<TrendUiModel>,
    val seasonalSummary: String?,
    val recentActivity: List<RecentActivityUiModel>,
    val maintenanceItems: List<MaintenanceUiModel>,
    val fuelLogs: List<FuelLogUiModel>,
    val serviceLogs: List<ServiceLogUiModel>,
    val meterLogs: List<MeterLogUiModel>,
)

class VehicleDashboardFormatter(
    private val locale: Locale = Locale.getDefault(),
) {
    private val currencyFormatter: NumberFormat = NumberFormat.getCurrencyInstance(locale)
    private val wholeNumberFormatter: NumberFormat = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 0
    }
    private val oneDecimalFormatter: NumberFormat = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 1
    }
    private val twoDecimalFormatter: NumberFormat = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 2
    }
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", locale)
    private val dateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", locale)

    val currencyCode: String
        get() = currencyFormatter.currency?.currencyCode.orEmpty()

    fun date(value: LocalDate): String = value.format(dateFormatter)

    fun dateTime(value: LocalDateTime): String = value.format(dateTimeFormatter)

    fun currency(value: Double): String = currencyFormatter.format(value)

    fun currencyOptional(value: Double?): String = value?.let(::currency) ?: "--"

    fun distance(vehicle: Vehicle, value: Double?): String =
        value?.let { "${wholeNumberFormatter.format(it)} ${FuelCalculator.distanceUnitLabel(vehicle)}" } ?: "--"

    fun hours(value: Double?): String =
        value?.let { "${oneDecimalFormatter.format(it)} ${FuelCalculator.hourUnitLabel()}" } ?: "--"

    fun amount(value: Double, maxDecimals: Int = 2): String =
        when (maxDecimals) {
            0 -> wholeNumberFormatter.format(value)
            1 -> oneDecimalFormatter.format(value)
            else -> twoDecimalFormatter.format(value)
        }

    fun efficiency(vehicle: Vehicle, value: Double?): String =
        value?.let { "${oneDecimalFormatter.format(it)} ${FuelCalculator.efficiencyUnitLabel(vehicle)}" } ?: "--"

    fun costPerDistance(value: Double?): String = value?.let(currencyFormatter::format) ?: "--"

    fun dayInterval(days: Int): String =
        when {
            days % 365 == 0 -> {
                val years = days / 365
                "$years ${if (years == 1) "year" else "years"}"
            }
            days % 30 == 0 -> {
                val months = days / 30
                "$months ${if (months == 1) "month" else "months"}"
            }
            else -> "$days days"
        }

    fun meterSource(source: MeterLogSource): String =
        source.storageValue.split('_').joinToString(" ") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
        }
}

object VehicleDashboardPresenter {
    fun build(
        vehicle: Vehicle,
        data: FuelMathData,
        asOfDate: LocalDate = LocalDate.now(),
        locale: Locale = Locale.getDefault(),
    ): VehicleDashboardUiState {
        val formatter = VehicleDashboardFormatter(locale)
        val fuelEntries = FuelCalculator.entriesForVehicle(data.fuelEntries, vehicle.id)
        val serviceLogs = FuelCalculator.serviceLogsForVehicle(data.maintenanceServiceLogs, vehicle.id)
        val meterLogs = FuelCalculator.meterLogsForVehicle(data.meterLogs, vehicle.id)
        val summary = FuelCalculator.buildVehicleSummary(vehicle, data, asOfDate)
        val activeStates = FuelCalculator.calculateMaintenanceStates(vehicle, data, asOfDate)
        val stateModels = activeStates.map { it.toUiModel(vehicle, formatter) }
        val disabledModels = disabledMaintenanceModels(vehicle, data, serviceLogs, formatter)
        val maintenanceItems = (stateModels + disabledModels).sortedWith(
            compareBy<MaintenanceUiModel> { it.status.rank }
                .thenBy { it.rawState?.urgencySortValue ?: Double.MAX_VALUE }
                .thenBy { it.item.name.lowercase(locale) },
        )
        val attentionItems = maintenanceItems.filter {
            it.status == MaintenanceUiStatus.OVERDUE ||
                it.status == MaintenanceUiStatus.DUE_SOON ||
                it.status == MaintenanceUiStatus.NEEDS_BASELINE
        }
        val trendOptions = buildTrends(vehicle, fuelEntries, serviceLogs, formatter)

        return VehicleDashboardUiState(
            vehicle = vehicle,
            summary = summary,
            descriptor = vehicleDescriptor(vehicle),
            healthLabel = healthLabel(summary.healthScore),
            maintenanceSummary = maintenanceSummary(summary),
            attentionItem = attentionItems.firstOrNull(),
            otherAttentionCount = (attentionItems.size - 1).coerceAtLeast(0),
            keyMetrics = keyMetrics(vehicle, summary, formatter),
            electricUsage = electricUsage(vehicle, summary, formatter),
            trendOptions = trendOptions,
            seasonalSummary = seasonalSummary(vehicle, fuelEntries, formatter),
            recentActivity = recentActivity(vehicle, fuelEntries, serviceLogs, meterLogs, data, formatter),
            maintenanceItems = maintenanceItems,
            fuelLogs = fuelLogs(vehicle, fuelEntries, formatter),
            serviceLogs = serviceLogModels(vehicle, serviceLogs, data, formatter),
            meterLogs = meterLogModels(vehicle, meterLogs, formatter),
        )
    }

    private fun MaintenanceItemState.toUiModel(
        vehicle: Vehicle,
        formatter: VehicleDashboardFormatter,
    ): MaintenanceUiModel {
        val status = when (status) {
            MaintenanceStatus.UNKNOWN -> MaintenanceUiStatus.NEEDS_BASELINE
            MaintenanceStatus.GOOD -> MaintenanceUiStatus.GOOD
            MaintenanceStatus.DUE_SOON -> MaintenanceUiStatus.DUE_SOON
            MaintenanceStatus.OVERDUE -> MaintenanceUiStatus.OVERDUE
        }
        val due = duePresentation(vehicle, this, formatter)
        return MaintenanceUiModel(
            id = item.id,
            item = item,
            rawState = this,
            status = status,
            categoryLabel = category.name,
            priorityLabel = "${item.importance.displayLabel} Priority",
            collapsedIndicator = due.collapsed,
            nextServiceText = due.nextService,
            lastServiceText = lastServiceText(vehicle, this, formatter),
            intervalText = intervalText(vehicle, item, formatter),
            notes = item.notes,
        )
    }

    private fun disabledMaintenanceModels(
        vehicle: Vehicle,
        data: FuelMathData,
        serviceLogs: List<MaintenanceServiceLog>,
        formatter: VehicleDashboardFormatter,
    ): List<MaintenanceUiModel> {
        val categoriesById = (MaintenanceDefaults.categories + data.maintenanceCategories).associateBy { it.id }
        return data.maintenanceItems
            .filter { it.vehicleId == vehicle.id && !it.active }
            .map { item ->
                val lastLog = serviceLogs
                    .filter { it.maintenanceItemId == item.id }
                    .maxWithOrNull(compareBy<MaintenanceServiceLog> { it.dateTime }.thenBy { it.odometer })
                MaintenanceUiModel(
                    id = item.id,
                    item = item,
                    rawState = null,
                    status = MaintenanceUiStatus.DISABLED,
                    categoryLabel = categoriesById[item.categoryId]?.name ?: "Other",
                    priorityLabel = "${item.importance.displayLabel} Priority",
                    collapsedIndicator = "Disabled",
                    nextServiceText = "Disabled items are hidden from urgent maintenance.",
                    lastServiceText = lastLog?.let {
                        listOfNotNull(
                            formatter.date(it.dateTime.toLocalDate()),
                            formatter.distance(vehicle, it.odometer).takeIf { AssetRules.supportsMileage(vehicle) },
                            formatter.hours(it.hours).takeIf { AssetRules.supportsHours(vehicle) },
                        ).joinToString(" · ")
                    } ?: "No service history",
                    intervalText = intervalText(vehicle, item, formatter),
                    notes = item.notes,
                )
            }
    }

    private data class DuePresentation(
        val collapsed: String,
        val nextService: String,
    )

    private data class DuePart(
        val kind: String,
        val remaining: Double,
        val interval: Double,
        val compactUnit: String,
        val expandedUnit: String,
    ) {
        val ratio: Double
            get() = remaining / interval
    }

    private fun duePresentation(
        vehicle: Vehicle,
        state: MaintenanceItemState,
        formatter: VehicleDashboardFormatter,
    ): DuePresentation {
        if (state.status == MaintenanceStatus.UNKNOWN) {
            return DuePresentation(
                collapsed = "Needs baseline",
                nextService = "Log the last known service to calculate due status.",
            )
        }

        val parts = buildList {
            val miles = state.milesRemaining
            val mileInterval = state.item.intervalMiles
            if (miles != null && mileInterval != null && mileInterval > 0.0) {
                add(DuePart("mileage", miles, mileInterval, FuelCalculator.distanceUnitLabel(vehicle), FuelCalculator.distanceUnitLabel(vehicle)))
            }
            val hours = state.hoursRemaining
            val hourInterval = state.item.intervalHours
            if (hours != null && hourInterval != null && hourInterval > 0.0) {
                add(DuePart("hour", hours, hourInterval, "hr", "hours"))
            }
            val days = state.daysRemaining
            val dayInterval = state.item.intervalTimeDays
            if (days != null && dayInterval != null && dayInterval > 0) {
                add(DuePart("time", days.toDouble(), dayInterval.toDouble(), "days", "days"))
            }
        }

        if (parts.isEmpty()) {
            return DuePresentation("Manual inspection", "No recurring interval is set.")
        }

        val overdueParts = parts.filter { it.remaining < 0.0 }
        if (overdueParts.isNotEmpty()) {
            val primary = overdueParts.minBy { it.ratio }
            val compact = overdueText(primary, formatter)
            val context = parts
                .filter { it != primary }
                .map { secondaryDueText(it, formatter) }
                .take(2)
            return DuePresentation(
                collapsed = (listOf(compact) + context).joinToString(" · "),
                nextService = (listOf("Overdue by ${quantityText(abs(primary.remaining), primary, formatter)}") + context).joinToString("\n"),
            )
        }

        val soonest = parts.minBy { it.ratio }
        val compact = when {
            soonest.remaining == 0.0 -> "Due today"
            state.status == MaintenanceStatus.DUE_SOON -> "Due in ${quantityText(soonest.remaining, soonest, formatter)}"
            else -> "${quantityText(soonest.remaining, soonest, formatter)} remaining"
        }
        val other = parts
            .filter { it != soonest }
            .map { secondaryDueText(it, formatter) }
            .take(2)
        val nextDue = listOfNotNull(
            state.nextDueMileage?.let { "at ${formatter.distance(vehicle, it)}" },
            state.nextDueHours?.let { "at ${formatter.hours(it)}" },
            state.nextDueDate?.let { "by ${formatter.date(it)}" },
        ).joinToString(" or ")
        val nextText = buildList {
            add(if (nextDue.isBlank()) compact else nextDue)
            if (other.isNotEmpty()) add(other.joinToString(" · "))
        }.joinToString("\n")
        return DuePresentation(compact, nextText)
    }

    private fun overdueText(part: DuePart, formatter: VehicleDashboardFormatter): String =
        "${quantityText(abs(part.remaining), part, formatter)} overdue"

    private fun secondaryDueText(part: DuePart, formatter: VehicleDashboardFormatter): String =
        when {
            part.remaining < 0.0 -> "${quantityText(abs(part.remaining), part, formatter)} overdue by ${part.kind}"
            part.remaining == 0.0 -> "due today by ${part.kind}"
            else -> "${quantityText(part.remaining, part, formatter)} left by ${part.kind}"
        }

    private fun quantityText(
        value: Double,
        part: DuePart,
        formatter: VehicleDashboardFormatter,
    ): String =
        when (part.compactUnit) {
            "days" -> {
                val days = value.toLong()
                "$days ${if (days == 1L) "day" else "days"}"
            }
            "hr" -> "${formatter.amount(value, 1)} hr"
            else -> "${formatter.amount(value, 0)} ${part.compactUnit}"
        }

    private fun lastServiceText(
        vehicle: Vehicle,
        state: MaintenanceItemState,
        formatter: VehicleDashboardFormatter,
    ): String {
        val log = state.lastServiceLog ?: return "No baseline logged"
        return listOfNotNull(
            formatter.date(log.dateTime.toLocalDate()),
            formatter.distance(vehicle, log.odometer).takeIf { AssetRules.supportsMileage(vehicle) },
            formatter.hours(log.hours).takeIf { AssetRules.supportsHours(vehicle) },
            formatter.currency(log.cost).takeIf { log.cost > 0.0 },
        ).joinToString(" · ")
    }

    private fun intervalText(
        vehicle: Vehicle,
        item: MaintenanceItem,
        formatter: VehicleDashboardFormatter,
    ): String =
        listOfNotNull(
            item.intervalMiles?.takeIf { AssetRules.supportsMileage(vehicle) }?.let { formatter.distance(vehicle, it) },
            item.intervalHours?.takeIf { AssetRules.supportsHours(vehicle) }?.let { formatter.hours(it) },
            item.intervalTimeDays?.let { formatter.dayInterval(it) },
        ).joinToString(" or ").ifBlank { "Manual inspection" }

    private fun keyMetrics(
        vehicle: Vehicle,
        summary: VehicleSummary,
        formatter: VehicleDashboardFormatter,
    ): List<KeyMetricUiModel> =
        buildList {
            if (AssetRules.supportsMileage(vehicle)) {
                add(KeyMetricUiModel("Mileage", formatter.distance(vehicle, summary.currentMileage)))
            }
            if (AssetRules.supportsHours(vehicle)) {
                add(KeyMetricUiModel("Hours", formatter.hours(summary.currentHours)))
            }
            add(KeyMetricUiModel("Efficiency", formatter.efficiency(vehicle, summary.lastEfficiency)))
            if (AssetRules.supportsMileage(vehicle)) {
                add(KeyMetricUiModel("Range", formatter.distance(vehicle, summary.estimatedRange)))
            }
            add(KeyMetricUiModel("Maintenance", maintenanceMetricValue(summary), maintenanceMetricSupport(summary), MetricAction.OPEN_MAINTENANCE))
            if (AssetRules.supportsMileage(vehicle)) {
                add(KeyMetricUiModel("Cost / ${FuelCalculator.distanceUnitLabel(vehicle)}", formatter.costPerDistance(summary.costPerDistance)))
            } else if (AssetRules.supportsHours(vehicle)) {
                add(KeyMetricUiModel("Cost / hr", formatter.costPerDistance(summary.costPerHour)))
            }
        }

    private fun maintenanceMetricValue(summary: VehicleSummary): String =
        when {
            summary.overdueCount > 0 -> "${summary.overdueCount} overdue"
            summary.dueSoonCount > 0 -> "${summary.dueSoonCount} due soon"
            summary.unknownCount > 0 -> "${summary.unknownCount} baseline"
            else -> "Up to date"
        }

    private fun electricUsage(
        vehicle: Vehicle,
        summary: VehicleSummary,
        formatter: VehicleDashboardFormatter,
    ): ElectricUsageUiModel? {
        val usage = summary.electricUsage ?: return null
        val sourceLabel = when (usage.source) {
            ElectricUsageSource.ESTIMATED_PROFILE -> "Profile estimate"
            ElectricUsageSource.ACTUAL_CHARGING_LOGS -> "Charging-log fallback"
            ElectricUsageSource.UNAVAILABLE -> "Needs setup"
        }
        val explanation = when (usage.source) {
            ElectricUsageSource.ESTIMATED_PROFILE ->
                "Operating totals use distance and the saved efficiency/rate profile. Charging logs remain optional actual records and are not added again."
            ElectricUsageSource.ACTUAL_CHARGING_LOGS ->
                "No valid distance/profile estimate is available, so operating totals use actual charging logs."
            ElectricUsageSource.UNAVAILABLE -> if (AssetRules.requiresElectricDistanceCheckpoint(vehicle)) {
                "Save an efficiency/rate profile and two meter checkpoints containing both odometer and accumulated electric distance."
            } else {
                "Save an efficiency/rate profile and two mileage updates to estimate routine electric use."
            }
        }
        val details = buildList {
            usage.electricDistance?.let { add("Electric distance" to formatter.distance(vehicle, it)) }
            usage.nonElectricDistance?.let { add("Engine distance" to formatter.distance(vehicle, it)) }
            usage.accountingKwh?.let {
                add((if (usage.source == ElectricUsageSource.ESTIMATED_PROFILE) "Estimated electricity" else "Logged electricity") to "${formatter.amount(it, 1)} kWh")
            }
            usage.accountingCost?.let {
                add((if (usage.source == ElectricUsageSource.ESTIMATED_PROFILE) "Estimated electric cost" else "Logged charging cost") to formatter.currency(it))
            }
            usage.costPerDistance?.let {
                add("Electric cost / ${FuelCalculator.distanceUnitLabel(vehicle)}" to formatter.costPerDistance(it))
            }
            if (AssetRules.usesFuelLogs(vehicle)) {
                usage.trackedLiquidFuelCost?.let { add("Tracked liquid fuel cost" to formatter.currency(it)) }
                usage.trackedEnergyCost?.let { add("Tracked combined energy cost" to formatter.currency(it)) }
                usage.trackedEnergyCostPerDistance?.let {
                    add("Energy cost / ${FuelCalculator.distanceUnitLabel(vehicle)}" to formatter.costPerDistance(it))
                }
            }
            vehicle.electricEfficiencyDistancePerKwh?.let {
                add("Efficiency profile" to "${formatter.amount(it, 1)} ${FuelCalculator.distanceUnitLabel(vehicle)}/kWh")
            }
            usage.estimatedRange?.let { add("Estimated full range" to formatter.distance(vehicle, it)) }
            if (usage.actualChargingKwh > 0.0 || usage.actualChargingCost > 0.0) {
                val suffix = if (usage.source == ElectricUsageSource.ESTIMATED_PROFILE) " (supplemental)" else ""
                add("Actual charging$suffix" to "${formatter.amount(usage.actualChargingKwh, 1)} kWh · ${formatter.currency(usage.actualChargingCost)}")
            }
        }
        return ElectricUsageUiModel(sourceLabel, explanation, details)
    }

    private fun maintenanceMetricSupport(summary: VehicleSummary): String? =
        when {
            summary.overdueCount > 0 -> "Open maintenance"
            summary.dueSoonCount > 0 -> "Plan service"
            summary.unknownCount > 0 -> "Add last service"
            else -> null
        }

    private fun buildTrends(
        vehicle: Vehicle,
        fuelEntries: List<FuelEntry>,
        serviceLogs: List<MaintenanceServiceLog>,
        formatter: VehicleDashboardFormatter,
    ): List<TrendUiModel> {
        val currencyCode = formatter.currencyCode
        return listOf(
            trend(
                metric = TrendMetric.EFFICIENCY,
                title = "Efficiency",
                unitLabel = FuelCalculator.efficiencyUnitLabel(vehicle),
                points = FuelCalculator.buildEfficiencyChart(vehicle, fuelEntries),
                showArea = false,
                emptyMessage = "Log two full entries to calculate efficiency trends.",
                formatter = formatter,
            ),
            trend(
                metric = TrendMetric.ENERGY_COST,
                title = energyCostTitle(vehicle),
                unitLabel = currencyCode,
                points = FuelCalculator.buildCostOverTime(fuelEntries),
                showArea = true,
                emptyMessage = "No fuel or charging costs logged yet.",
                formatter = formatter,
            ),
            trend(
                metric = TrendMetric.TOTAL_COST,
                title = "Total Cost",
                unitLabel = currencyCode,
                points = FuelCalculator.buildTotalCostOverTime(fuelEntries, serviceLogs),
                showArea = true,
                emptyMessage = "No operating costs logged yet.",
                formatter = formatter,
            ),
            trend(
                metric = TrendMetric.MAINTENANCE_COST,
                title = "Maintenance Cost",
                unitLabel = currencyCode,
                points = FuelCalculator.buildMaintenanceCostOverTime(serviceLogs).takeUnless { points ->
                    points.isNotEmpty() && points.all { abs(it.value) < 0.000001 }
                }.orEmpty(),
                showArea = true,
                emptyMessage = "No maintenance expenses logged yet.",
                formatter = formatter,
            ),
        )
    }

    private fun trend(
        metric: TrendMetric,
        title: String,
        unitLabel: String,
        points: List<ChartPoint>,
        showArea: Boolean,
        emptyMessage: String,
        formatter: VehicleDashboardFormatter,
    ): TrendUiModel {
        val primary = points.lastOrNull()?.value?.let {
            if (unitLabel.equals("USD", ignoreCase = true)) formatter.currency(it) else "${formatter.amount(it, 1)} $unitLabel"
        } ?: "No data"
        val secondary = when {
            points.isEmpty() -> emptyMessage
            points.size == 1 -> "1 recorded point"
            else -> {
                val delta = points.last().value - points.first().value
                val deltaText = if (unitLabel.equals("USD", ignoreCase = true)) {
                    val sign = if (delta >= 0.0) "+" else "-"
                    "$sign${formatter.currency(abs(delta))}"
                } else {
                    val sign = if (delta >= 0.0) "+" else "-"
                    "$sign${formatter.amount(abs(delta), 1)} $unitLabel"
                }
                "${points.size} points · $deltaText since first entry"
            }
        }
        return TrendUiModel(metric, title, primary, secondary, unitLabel, points, showArea, emptyMessage)
    }

    private fun recentActivity(
        vehicle: Vehicle,
        fuelEntries: List<FuelEntry>,
        serviceLogs: List<MaintenanceServiceLog>,
        meterLogs: List<MeterLog>,
        data: FuelMathData,
        formatter: VehicleDashboardFormatter,
    ): List<RecentActivityUiModel> {
        val itemNames = data.maintenanceItems.associate { it.id to it.name }
        return buildList {
            fuelEntries.forEach { entry ->
                add(
                    Triple(
                        entry.dateTime,
                        "fuel-${entry.id}",
                        RecentActivityUiModel(
                            id = "fuel-${entry.id}",
                            title = if (entry.entryType == EnergyEntryType.CHARGING) "Charging" else "Fuel",
                            subtitle = "${formatter.date(entry.dateTime.toLocalDate())} · ${formatter.currency(entry.totalCost)}",
                        ),
                    ),
                )
            }
            serviceLogs.forEach { log ->
                add(
                    Triple(
                        log.dateTime,
                        "service-${log.id}",
                        RecentActivityUiModel(
                            id = "service-${log.id}",
                            title = itemNames[log.maintenanceItemId] ?: "Maintenance Service",
                            subtitle = "${formatter.date(log.dateTime.toLocalDate())} · ${formatter.currency(log.cost)}",
                        ),
                    ),
                )
            }
            meterLogs.forEach { log ->
                val value = listOfNotNull(
                    formatter.distance(vehicle, log.mileage).takeIf { log.mileage != null },
                    formatter.hours(log.hours).takeIf { log.hours != null },
                    formatter.distance(vehicle, log.electricDistance).takeIf { log.electricDistance != null }?.let { "EV $it" },
                ).joinToString(" · ")
                add(
                    Triple(
                        log.dateTime,
                        "meter-${log.id}",
                        RecentActivityUiModel(
                            id = "meter-${log.id}",
                            title = "Meter Update",
                            subtitle = "${formatter.date(log.dateTime.toLocalDate())} · $value",
                        ),
                    ),
                )
            }
        }.sortedByDescending { it.first }.take(5).map { it.third }
    }

    private fun fuelLogs(
        vehicle: Vehicle,
        fuelEntries: List<FuelEntry>,
        formatter: VehicleDashboardFormatter,
    ): List<FuelLogUiModel> {
        val distances = FuelCalculator.calculateEntryDistances(fuelEntries).associate { it.entry.id to it.distanceFromPrevious }
        return fuelEntries.sortedWith(compareByDescending<FuelEntry> { it.dateTime }.thenByDescending { it.odometer })
            .map { entry ->
                val unit = FuelCalculator.entryUnitLabel(vehicle, entry.entryType)
                val title = formatter.dateTime(entry.dateTime)
                val summary = listOf(
                    formatter.currency(entry.totalCost),
                    "${formatter.amount(entry.fuelAmount, 2)} $unit",
                    formatter.distance(vehicle, distances[entry.id]).takeIf { AssetRules.supportsMileage(vehicle) },
                ).filterNotNull().joinToString(" · ")
                val details = buildList {
                    if (AssetRules.supportsMileage(vehicle)) add("Odometer" to formatter.distance(vehicle, entry.odometer))
                    if (AssetRules.supportsHours(vehicle)) add("Hours" to formatter.hours(entry.hours))
                    add((if (entry.entryType == EnergyEntryType.CHARGING) "Energy added" else "Fuel amount") to "${formatter.amount(entry.fuelAmount, 3)} $unit")
                    add("Price" to "${formatter.currency(entry.pricePerUnit)} per $unit")
                    add("Total" to formatter.currency(entry.totalCost))
                    if (entry.entryType == EnergyEntryType.FUEL && vehicle.fuelType in setOf(FuelType.GASOLINE, FuelType.HYBRID_GASOLINE, FuelType.PLUG_IN_HYBRID_GASOLINE)) {
                        add("Grade" to entry.gasolineGrade.displayLabel)
                    }
                    distances[entry.id]?.let { add("Distance since previous" to formatter.distance(vehicle, it)) }
                    add("Status" to (if (entry.isFullTank) "Full ${if (entry.entryType == EnergyEntryType.CHARGING) "charge" else "tank"}" else "Partial"))
                    entry.station.takeIf { it.isNotBlank() }?.let { add("Location" to it) }
                    entry.notes.takeIf { it.isNotBlank() }?.let { add("Notes" to it) }
                }
                FuelLogUiModel(entry.id, entry, title, summary, details)
            }
    }

    private fun serviceLogModels(
        vehicle: Vehicle,
        serviceLogs: List<MaintenanceServiceLog>,
        data: FuelMathData,
        formatter: VehicleDashboardFormatter,
    ): List<ServiceLogUiModel> {
        val itemNames = data.maintenanceItems.associate { it.id to it.name }
        return serviceLogs.sortedWith(compareByDescending<MaintenanceServiceLog> { it.dateTime }.thenByDescending { it.odometer })
            .map { log ->
                val title = itemNames[log.maintenanceItemId] ?: "Maintenance Service"
                val details = buildList {
                    add("Date" to formatter.dateTime(log.dateTime))
                    if (AssetRules.supportsMileage(vehicle)) add("Odometer" to formatter.distance(vehicle, log.odometer))
                    if (AssetRules.supportsHours(vehicle)) add("Hours" to formatter.hours(log.hours))
                    add("Cost" to formatter.currency(log.cost))
                    log.notes.takeIf { it.isNotBlank() }?.let { add("Notes" to it) }
                }
                ServiceLogUiModel(log.id, log, title, "${formatter.date(log.dateTime.toLocalDate())} · ${formatter.currency(log.cost)}", details)
            }
    }

    private fun meterLogModels(
        vehicle: Vehicle,
        meterLogs: List<MeterLog>,
        formatter: VehicleDashboardFormatter,
    ): List<MeterLogUiModel> =
        meterLogs.sortedWith(compareByDescending<MeterLog> { it.dateTime }.thenByDescending { it.mileage ?: 0.0 })
            .map { log ->
                val readings = listOfNotNull(
                    formatter.distance(vehicle, log.mileage).takeIf { log.mileage != null },
                    formatter.hours(log.hours).takeIf { log.hours != null },
                    formatter.distance(vehicle, log.electricDistance).takeIf { log.electricDistance != null }?.let { "EV $it" },
                )
                val details = buildList {
                    add("Date" to formatter.dateTime(log.dateTime))
                    if (AssetRules.supportsMileage(vehicle)) add("Mileage" to formatter.distance(vehicle, log.mileage))
                    if (AssetRules.supportsHours(vehicle)) add("Hours" to formatter.hours(log.hours))
                    if (log.electricDistance != null) add("Accumulated electric distance" to formatter.distance(vehicle, log.electricDistance))
                    add("Source" to formatter.meterSource(log.source))
                    log.notes.takeIf { it.isNotBlank() }?.let { add("Notes" to it) }
                }
                MeterLogUiModel(
                    id = log.id,
                    log = log,
                    title = formatter.dateTime(log.dateTime),
                    summary = readings.joinToString(" · ").ifBlank { formatter.meterSource(log.source) },
                    details = details,
                )
            }

    private fun vehicleDescriptor(vehicle: Vehicle): String =
        listOfNotNull(
            vehicle.year?.toString(),
            vehicle.make.takeIf { it.isNotBlank() },
            vehicle.model.takeIf { it.isNotBlank() },
            vehicle.assetCategory.displayLabel,
            vehicle.assetType.displayLabel,
            vehicle.fuelType.displayLabel,
        ).joinToString(" ")

    private fun healthLabel(score: Int): String =
        when {
            score >= 90 -> "Excellent"
            score >= 75 -> "Good"
            score >= 50 -> "Needs attention"
            else -> "Critical"
        }

    private fun maintenanceSummary(summary: VehicleSummary): String =
        when {
            summary.overdueCount > 0 -> "${summary.overdueCount} overdue"
            summary.dueSoonCount > 0 -> "${summary.dueSoonCount} due soon"
            summary.unknownCount > 0 -> "${summary.unknownCount} need baseline"
            else -> "All maintenance is up to date."
        }

    private fun seasonalSummary(
        vehicle: Vehicle,
        fuelEntries: List<FuelEntry>,
        formatter: VehicleDashboardFormatter,
    ): String? {
        val comparison = FuelCalculator.buildSeasonalEfficiencyComparison(vehicle, fuelEntries)
        val current = comparison.currentSeasonAverage ?: return null
        return "${comparison.currentSeason}: ${formatter.efficiency(vehicle, current)} · Overall: ${formatter.efficiency(vehicle, comparison.overallAverage)}"
    }

    private fun energyCostTitle(vehicle: Vehicle): String =
        when {
            AssetRules.usesFuelLogs(vehicle) && AssetRules.usesChargingLogs(vehicle) -> "Logged Energy Cost"
            AssetRules.usesChargingLogs(vehicle) -> "Logged Charging Cost"
            AssetRules.usesFuelLogs(vehicle) -> "Fuel Cost"
            else -> "Operating Cost"
        }
}
