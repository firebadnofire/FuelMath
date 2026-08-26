package org.archuser.fuelmath

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.widget.ListPopupWindow
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.IOException
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.max

class MainActivity : AppCompatActivity() {
    private lateinit var repository: FuelRepository
    private var data: FuelMathData = FuelMathData()
    private var selectedVehicleId: String? = null
    private var currentBackAction: (() -> Unit)? = null
    private var pendingAssetExportVehicleId: String? = null

    private val currencyFormatter: NumberFormat = NumberFormat.getCurrencyInstance()
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val dateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", Locale.US)
    private val inputDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val inputTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val parseTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.US)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = FuelRepository(this)

        val loadError = try {
            data = repository.loadData()
            null
        } catch (error: RuntimeException) {
            data = FuelMathData()
            error
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val backAction = currentBackAction
                    if (backAction != null) {
                        backAction()
                    } else {
                        finish()
                    }
                }
            },
        )

        MaintenanceReminderScheduler.sync(this, data)
        renderMainScreen()
        loadError?.let {
            showError(
                "Stored app data could not be loaded. The app started with an empty local dataset; use restore if you have a valid backup.",
                it,
            )
        }
    }

    private fun renderMainScreen() {
        selectedVehicleId = null
        title = getString(R.string.app_name)
        val root = createScreenRoot(getString(R.string.app_name))
        val archivedCount = FuelCalculator.archivedVehicles(data.vehicles).size

        root.addSectionHeader("Assets")
        root.addText("What needs attention right now? Start with the assets that show overdue work or need a maintenance baseline.", colorRes = R.color.text_secondary)
        root.addActions(
            "Add Asset" to { showAssetDialog() },
            "Archives ($archivedCount)" to { renderArchiveScreen() },
            "Settings" to { showSettingsDialog() },
            "Backup" to { createDocument(REQUEST_BACKUP_JSON, "application/json", "fuel-math-backup.json") },
            "Restore" to { openRestoreDocument() },
            "Import Asset" to { openAssetImportDocument() },
        )

        val activeVehicles = FuelCalculator.activeVehicles(data.vehicles)
        if (activeVehicles.isEmpty()) {
            root.addText("No active assets yet. Add one to start tracking maintenance, fuel, energy, hours, and operating costs offline.", 16f, Typeface.NORMAL, R.color.text_secondary)
            return
        }

        activeVehicles
            .map { FuelCalculator.buildVehicleSummary(it, data) }
            .sortedWith(
                compareByDescending<VehicleSummary> { it.overdueCount }
                    .thenByDescending { it.dueSoonCount }
                    .thenByDescending { it.unknownCount }
                    .thenBy { it.vehicle.name.lowercase() },
            )
            .forEach { summary -> root.addView(buildVehicleCard(summary)) }
    }

    private fun renderArchiveScreen() {
        selectedVehicleId = null
        title = "Archives"
        val root = createScreenRoot("Archives") { renderMainScreen() }
        val archivedVehicles = FuelCalculator.archivedVehicles(data.vehicles)

        root.addSectionHeader("Archived Assets")
        root.addText(
            "Archived assets stay out of the main dashboard. You can review, restore, or permanently delete one when you no longer need its local history.",
            colorRes = R.color.text_secondary,
        )
        root.addActions(
            "Back to Assets" to { renderMainScreen() },
            "Backup" to { createDocument(REQUEST_BACKUP_JSON, "application/json", "fuel-math-backup.json") },
        )

        if (archivedVehicles.isEmpty()) {
            root.addText("No archived assets yet.", 16f, Typeface.NORMAL, R.color.text_secondary)
            return
        }

        archivedVehicles
            .map { FuelCalculator.buildVehicleSummary(it, data) }
            .sortedBy { it.vehicle.name.lowercase() }
            .forEach { summary -> root.addView(buildArchivedVehicleCard(summary)) }
    }

    private fun renderVehicleDetail(
        vehicleId: String,
        initialDestination: VehicleDashboardDestination = VehicleDashboardDestination.OVERVIEW,
        focusedMaintenanceItemId: String? = null,
    ) {
        val vehicle = data.vehicles.firstOrNull { it.id == vehicleId }
        if (vehicle == null) {
            selectedVehicleId = null
            renderMainScreen()
            return
        }

        selectedVehicleId = vehicleId
        title = vehicle.name
        currentBackAction = { renderMainScreen() }
        val dashboardState = VehicleDashboardPresenter.build(vehicle, data)

        setContent {
            FuelMathComposeTheme {
                VehicleDashboardScreen(
                    state = dashboardState,
                    initialDestination = initialDestination,
                    initialFocusedMaintenanceItemId = focusedMaintenanceItemId,
                    onBack = { renderMainScreen() },
                    onAddFuel = if (AssetRules.usesFuelLogs(vehicle)) {
                        { showAddFuelEntryDialog(vehicle, EnergyEntryType.FUEL) }
                    } else {
                        null
                    },
                    onAddCharging = if (AssetRules.usesChargingLogs(vehicle)) {
                        { showAddFuelEntryDialog(vehicle, EnergyEntryType.CHARGING) }
                    } else {
                        null
                    },
                    onUpdateMeter = if (AssetRules.supportsMileage(vehicle) || AssetRules.supportsHours(vehicle)) {
                        { showMeterUpdateDialog(vehicle) }
                    } else {
                        null
                    },
                    onAddItem = { showMaintenanceItemDialog(vehicle) },
                    onLogService = { item -> showLogServiceDialog(vehicle, item) },
                    onEditItem = { item -> showMaintenanceItemDialog(vehicle, item) },
                    onDisableItem = { item -> confirmDeleteMaintenanceItem(vehicle, item) },
                    onEnableItem = { item -> enableMaintenanceItem(vehicle, item) },
                    onEditFuelEntry = { entry -> showAddFuelEntryDialog(vehicle, entry.entryType, entry) },
                    onDeleteFuelEntry = { entry -> confirmDeleteFuelEntry(vehicle, entry) },
                    onEditServiceLog = { log -> showLogServiceDialog(vehicle, existingLog = log) },
                    onDeleteServiceLog = { log -> confirmDeleteMaintenanceServiceLog(vehicle, log) },
                    onEditMeterLog = { log -> showMeterUpdateDialog(vehicle, log) },
                    onDeleteMeterLog = { log -> confirmDeleteMeterLog(vehicle, log) },
                    onEditAsset = { showAssetDialog(vehicle) },
                    onSettings = { showSettingsDialog() },
                )
            }
        }
    }

    private fun addMaintenanceStateList(
        root: LinearLayout,
        vehicle: Vehicle,
        states: List<MaintenanceItemState>,
        emptyMessage: String,
    ) {
        if (states.isEmpty()) {
            root.addText(emptyMessage, 16f, Typeface.NORMAL, R.color.text_secondary)
        } else {
            states.forEach { root.addView(buildMaintenanceItemCard(vehicle, it)) }
        }
    }

    private fun buildVehicleCard(summary: VehicleSummary): View {
        val vehicle = summary.vehicle
        return buildCard(clickable = true).apply {
            setOnClickListener { renderVehicleDetail(vehicle.id) }
            setOnLongClickListener {
                confirmArchiveVehicle(vehicle)
                true
            }
            val content = cardContent()
            content.addText(vehicle.name, 20f, Typeface.BOLD)
            val descriptor = vehicleDescriptor(vehicle)
            if (descriptor.isNotBlank()) content.addText(descriptor, colorRes = R.color.text_secondary)
            content.addText("Health score: ${summary.healthScore}%")
            if (AssetRules.supportsMileage(vehicle)) content.addText("Current mileage: ${formatDistance(vehicle, summary.currentMileage)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Current hours: ${formatHours(summary.currentHours)}")
            if (showsTirePsi(vehicle)) content.addText(formatTirePsiReminder(vehicle))
            content.addText(formatMaintenanceSummary(summary))
            content.addText("Recommendation: ${formatRecommendation(summary.smartRecommendation)}")
            content.addText("Efficiency: ${formatEfficiency(vehicle, summary.lastEfficiency)}")
            content.addText("Total cost: ${currencyFormatter.format(summary.totalCost)}")
            if (AssetRules.supportsMileage(vehicle)) content.addText("Cost per ${FuelCalculator.distanceUnitLabel(vehicle)}: ${formatCurrencyPerDistance(summary.costPerDistance)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Cost per hour: ${formatCurrencyPerDistance(summary.costPerHour)}")
            content.addText(
                "${entryCountSummary(summary)}   Meter updates: ${summary.meterLogCount}   Items: ${summary.maintenanceItemCount}   Services: ${summary.maintenanceServiceLogCount}",
                colorRes = R.color.text_secondary,
            )
            content.addActions(*vehicleCardActions(vehicle))
            addView(content)
        }
    }

    private fun buildSummaryCard(summary: VehicleSummary): View {
        val vehicle = summary.vehicle
        return buildCard().apply {
            val content = cardContent()
            content.addText("Summary", 18f, Typeface.BOLD)
            content.addText("Health score: ${summary.healthScore}%")
            content.addText("Category: ${vehicle.assetCategory.displayLabel}")
            content.addText("Type: ${vehicle.assetType.displayLabel}")
            content.addText("Fuel / Energy: ${vehicle.fuelType.displayLabel}")
            if (AssetRules.supportsMileage(vehicle)) content.addText("Current mileage: ${formatDistance(vehicle, summary.currentMileage)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Current hours: ${formatHours(summary.currentHours)}")
            if (showsTirePsi(vehicle)) content.addText(formatTirePsiReminder(vehicle))
            content.addText(formatMaintenanceSummary(summary))
            content.addText("Efficiency: ${formatEfficiency(vehicle, summary.lastEfficiency)}")
            if (AssetRules.supportsMileage(vehicle)) content.addText("Tracked distance: ${formatDistance(vehicle, summary.totalDistance)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Tracked hours: ${formatHours(summary.totalHours)}")
            if (AssetRules.usesFuelLogs(vehicle)) content.addText("Fuel cost: ${currencyFormatter.format(summary.totalFuelCost)}")
            if (AssetRules.usesChargingLogs(vehicle)) content.addText("Charging cost: ${currencyFormatter.format(summary.totalChargingCost)}")
            content.addText("Maintenance cost: ${currencyFormatter.format(summary.totalMaintenanceCost)}")
            content.addText("Total cost: ${currencyFormatter.format(summary.totalCost)}")
            if (AssetRules.supportsMileage(vehicle)) content.addText("Cost per ${FuelCalculator.distanceUnitLabel(vehicle)}: ${formatCurrencyPerDistance(summary.costPerDistance)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Cost per hour: ${formatCurrencyPerDistance(summary.costPerHour)}")
            if (AssetRules.supportsMileage(vehicle)) content.addText("Estimated range: ${formatDistance(vehicle, summary.estimatedRange)}")
            if (AssetRules.showsTankCapacity(vehicle) && vehicle.tankCapacity > 0.0) {
                content.addText("Tank capacity: ${formatNumber(vehicle.tankCapacity, 2)} ${FuelCalculator.volumeUnitLabel(vehicle)}")
            }
            if (AssetRules.showsBatteryCapacity(vehicle) && vehicle.batteryCapacity != null) {
                content.addText("Battery capacity: ${formatDistanceAgnostic(vehicle.batteryCapacity)} ${vehicle.energyUnit.displayLabel}")
            }
            addView(content)
        }
    }

    private fun buildArchivedVehicleCard(summary: VehicleSummary): View {
        val vehicle = summary.vehicle
        return buildCard().apply {
            val content = cardContent()
            content.addText(vehicle.name, 20f, Typeface.BOLD)
            val descriptor = vehicleDescriptor(vehicle)
            if (descriptor.isNotBlank()) content.addText(descriptor, colorRes = R.color.text_secondary)
            content.addText("Archived asset")
            if (AssetRules.supportsMileage(vehicle)) content.addText("Current mileage: ${formatDistance(vehicle, summary.currentMileage)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Current hours: ${formatHours(summary.currentHours)}")
            content.addText("Maintenance history: ${summary.maintenanceServiceLogCount} service logs across ${summary.maintenanceItemCount} active items")
            content.addText("${entryCountSummary(summary)}   Meter updates: ${summary.meterLogCount}", colorRes = R.color.text_secondary)
            content.addText("Total recorded cost: ${currencyFormatter.format(summary.totalCost)}")
            content.addActions(
                "Restore Archive" to { confirmRestoreArchivedVehicle(vehicle) },
                "Delete Archive" to { confirmDeleteArchivedVehicle(vehicle) },
            )
            addView(content)
        }
    }

    private fun buildRecommendationCard(vehicle: Vehicle, state: MaintenanceItemState): View =
        buildCard().apply {
            val content = cardContent()
            content.addText("What Needs Attention Now", 18f, Typeface.BOLD)
            content.addText("${state.item.name}: ${state.status.displayLabel}")
            content.addText(formatNextDue(vehicle, state), colorRes = R.color.text_secondary)
            content.addActions("Log Service" to { showLogServiceDialog(vehicle, state.item) })
            addView(content)
        }

    private fun buildSeasonalCard(vehicle: Vehicle, fuelEntries: List<FuelEntry>): View =
        buildCard().apply {
            val comparison = FuelCalculator.buildSeasonalEfficiencyComparison(vehicle, fuelEntries)
            val content = cardContent()
            content.addText("Seasonal Efficiency", 18f, Typeface.BOLD)
            content.addText("${comparison.currentSeason}: ${formatEfficiency(vehicle, comparison.currentSeasonAverage)}")
            content.addText("Overall: ${formatEfficiency(vehicle, comparison.overallAverage)}", colorRes = R.color.text_secondary)
            addView(content)
        }

    private fun buildChartCard(title: String, unitLabel: String, points: List<ChartPoint>): View =
        buildCard().apply {
            val content = cardContent()
            content.addText(title, 18f, Typeface.BOLD, bottomMarginDp = 2)
            content.addText(
                chartPrimarySummary(unitLabel, points),
                22f,
                Typeface.BOLD,
                bottomMarginDp = 2,
            )
            content.addText(
                chartSecondarySummary(title, unitLabel, points),
                13f,
                Typeface.NORMAL,
                R.color.text_secondary,
                bottomMarginDp = if (points.size >= 2) 10 else 0,
            )

            if (points.size >= 2) {
                val chart = LineChartView(this@MainActivity).apply {
                    setChartData(
                        unitLabel = unitLabel,
                        points = points,
                        showArea = title.contains("Cost", ignoreCase = true),
                        showPointLabels = true,
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        132.dp(),
                    )
                }
                content.addView(chart)
            }

            addView(content)
        }

    private fun buildMaintenanceItemCard(
        vehicle: Vehicle,
        state: MaintenanceItemState,
        collapsible: Boolean = false,
    ): View =
        buildCard().apply {
            val item = state.item
            val content = cardContent(compact = collapsible)
            val titleView = if (collapsible) {
                val header = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.TOP
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                }
                val title = TextView(this@MainActivity).apply {
                    text = item.name
                    textSize = 17f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(color(R.color.text_primary))
                    includeFontPadding = true
                    letterSpacing = 0f
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f,
                    )
                }
                val arrow = TextView(this@MainActivity).apply {
                    text = "⌄"
                    textSize = 16f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(color(R.color.text_secondary))
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    layoutParams = LinearLayout.LayoutParams(24.dp(), 24.dp())
                }
                header.addView(title)
                header.addView(arrow)
                content.addView(header)
                arrow
            } else {
                content.addText(item.name, 17f, Typeface.BOLD)
                null
            }
            val details = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addText("${state.category.name}   ${state.status.displayLabel}   ${item.importance.displayLabel} importance")
                addText(formatInterval(vehicle, item), colorRes = R.color.text_secondary)
                addText(formatLastService(vehicle, state), colorRes = R.color.text_secondary)
                addText(formatNextDue(vehicle, state), colorRes = R.color.text_secondary)
                if (item.notes.isNotBlank()) addText(item.notes, colorRes = R.color.text_secondary)
                addActions(
                    "Log Service" to { showLogServiceDialog(vehicle, item) },
                    "Edit" to { showMaintenanceItemDialog(vehicle, item) },
                    "Disable" to { confirmDeleteMaintenanceItem(vehicle, item) },
                )
            }
            if (collapsible) {
                fun setExpanded(expanded: Boolean) {
                    details.visibility = if (expanded) View.VISIBLE else View.GONE
                    titleView?.text = if (expanded) "⌃" else "⌄"
                    content.contentDescription = if (expanded) {
                        "${item.name} maintenance details expanded"
                    } else {
                        "${item.name} maintenance details collapsed"
                    }
                }
                setOnClickListener { setExpanded(details.visibility != View.VISIBLE) }
                setExpanded(false)
            }
            content.addView(details)
            addView(content)
        }

    private fun buildFuelEntryCard(vehicle: Vehicle, entry: FuelEntry, distance: Double?): View =
        buildCard().apply {
            val content = cardContent()
            content.addText(entry.dateTime.format(dateTimeFormatter), 17f, Typeface.BOLD)
            if (AssetRules.supportsMileage(vehicle)) content.addText("Odometer: ${formatDistance(vehicle, entry.odometer)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Hours: ${formatHours(entry.hours)}")
            content.addText("${entryAmountLabel(entry.entryType)}: ${formatNumber(entry.fuelAmount, 3)} ${FuelCalculator.entryUnitLabel(vehicle, entry.entryType)}")
            content.addText("Price: ${currencyFormatter.format(entry.pricePerUnit)} per ${FuelCalculator.entryUnitLabel(vehicle, entry.entryType)}")
            content.addText("Total: ${currencyFormatter.format(entry.totalCost)}")
            if (usesGasolineGrades(vehicle, entry.entryType)) content.addText("Gasoline grade: ${entry.gasolineGrade.displayLabel}")
            if (AssetRules.supportsMileage(vehicle)) content.addText("Distance since previous: ${formatDistance(vehicle, distance)}")
            content.addText(fullEntryText(entry), colorRes = R.color.text_secondary)
            content.addActions(
                "Edit" to { showAddFuelEntryDialog(vehicle, entry.entryType, entry) },
                "Delete" to { confirmDeleteFuelEntry(vehicle, entry) },
            )
            addView(content)
        }

    private fun buildServiceLogCard(vehicle: Vehicle, log: MaintenanceServiceLog): View =
        buildCard().apply {
            val item = data.maintenanceItems.firstOrNull { it.id == log.maintenanceItemId }
            val content = cardContent()
            content.addText(item?.name ?: "Maintenance Service", 17f, Typeface.BOLD)
            content.addText(log.dateTime.format(dateTimeFormatter))
            if (AssetRules.supportsMileage(vehicle)) content.addText("Odometer: ${formatDistance(vehicle, log.odometer)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Hours: ${formatHours(log.hours)}")
            content.addText("Cost: ${currencyFormatter.format(log.cost)}")
            if (log.notes.isNotBlank()) content.addText(log.notes, colorRes = R.color.text_secondary)
            content.addActions(
                "Edit" to { showLogServiceDialog(vehicle, existingLog = log) },
                "Delete" to { confirmDeleteMaintenanceServiceLog(vehicle, log) },
            )
            addView(content)
        }

    private fun buildMeterLogCard(vehicle: Vehicle, log: MeterLog): View =
        buildCard().apply {
            val content = cardContent()
            content.addText(log.dateTime.format(dateTimeFormatter), 17f, Typeface.BOLD)
            if (AssetRules.supportsMileage(vehicle)) content.addText("Mileage: ${formatDistance(vehicle, log.mileage)}")
            if (AssetRules.supportsHours(vehicle)) content.addText("Hours: ${formatHours(log.hours)}")
            content.addText("Source: ${formatMeterLogSource(log.source)}")
            if (log.notes.isNotBlank()) content.addText(log.notes, colorRes = R.color.text_secondary)
            content.addActions(
                "Edit" to { showMeterUpdateDialog(vehicle, log) },
                "Delete" to { confirmDeleteMeterLog(vehicle, log) },
            )
            addView(content)
        }

    private fun showAssetDialog(existing: Vehicle? = null) {
        val nameInput = createInput("Name", InputType.TYPE_CLASS_TEXT).apply { setText(existing?.name.orEmpty()) }
        val makeInput = createInput("Make", InputType.TYPE_CLASS_TEXT).apply { setText(existing?.make.orEmpty()) }
        val modelInput = createInput("Model", InputType.TYPE_CLASS_TEXT).apply { setText(existing?.model.orEmpty()) }
        val yearInput = createInput("Year", InputType.TYPE_CLASS_NUMBER).apply { setText(existing?.year?.toString().orEmpty()) }
        val mileageInput = createInput("Current mileage", decimalInputType()).apply {
            setText(existing?.currentMileage?.let(::formatPlainNumber) ?: "0")
        }
        val hoursInput = createInput("Current hours", decimalInputType()).apply {
            setText(existing?.currentHours?.let(::formatPlainNumber).orEmpty())
        }
        val frontTirePsiInput = createInput("Front tire PSI", decimalInputType()).apply {
            setText(existing?.recommendedFrontTirePsi?.let(::formatPlainNumber).orEmpty())
        }
        val rearTirePsiInput = createInput("Rear tire PSI", decimalInputType()).apply {
            setText(existing?.recommendedRearTirePsi?.let(::formatPlainNumber).orEmpty())
        }
        val tankInput = createInput("Tank capacity", decimalInputType()).apply {
            setText(existing?.tankCapacity?.takeIf { it > 0.0 }?.let(::formatPlainNumber).orEmpty())
        }
        val batteryInput = createInput("Battery capacity", decimalInputType()).apply {
            setText(existing?.batteryCapacity?.let(::formatPlainNumber).orEmpty())
        }
        val usableBatteryInput = createInput("Usable battery capacity", decimalInputType()).apply {
            setText(existing?.usableBatteryCapacity?.let(::formatPlainNumber).orEmpty())
        }
        val electricEfficiencyInput = createInput("Electric efficiency", decimalInputType()).apply {
            setText(existing?.electricEfficiencyDistancePerKwh?.let(::formatPlainNumber).orEmpty())
        }
        val electricityPriceInput = createInput("Default electricity price", decimalInputType()).apply {
            setText(existing?.electricityPricePerKwh?.let(::formatPlainNumber).orEmpty())
        }
        val categories = AssetCategory.entries.toList()
        val initialCategory = existing?.assetCategory ?: AssetCategory.VEHICLE
        var currentAssetTypes = AssetType.forCategory(initialCategory)
        val categorySpinner = createSpinner(
            categories.map { it.displayLabel },
            categories.indexOf(initialCategory).takeIf { it >= 0 } ?: 0,
        )
        val assetTypeSpinner = createSpinner(
            currentAssetTypes.map { it.displayLabel },
            currentAssetTypes.indexOf(existing?.assetType ?: AssetType.defaultForCategory(initialCategory)).takeIf { it >= 0 } ?: 0,
        )
        val fuelTypes = FuelType.entries.toList()
        val fuelTypeSpinner = createSpinner(
            fuelTypes.map { it.displayLabel },
            fuelTypes.indexOf(existing?.fuelType ?: FuelType.GASOLINE).takeIf { it >= 0 } ?: 0,
        )
        val distanceOptions = listOf(
            "Miles" to DistanceUnit.MILES,
            "Kilometers" to DistanceUnit.KILOMETERS,
        )
        val distanceUnit = createChoiceControl(
            distanceOptions,
            distanceOptions.indexOfFirst { it.second == (existing?.distanceUnit ?: DistanceUnit.MILES) }.takeIf { it >= 0 } ?: 0,
        )
        val volumeOptions = listOf(
            "Gallons" to VolumeUnit.GALLONS,
            "Liters" to VolumeUnit.LITERS,
        )
        val volumeUnit = createChoiceControl(
            volumeOptions,
            volumeOptions.indexOfFirst { it.second == (existing?.volumeUnit ?: VolumeUnit.GALLONS) }.takeIf { it >= 0 } ?: 0,
        )
        val newCarSwitch = SwitchMaterial(this).apply {
            text = "Baseline seeded maintenance as done now"
            isChecked = false
            setTextColor(color(R.color.text_primary))
            visibility = if (existing == null) View.VISIBLE else View.GONE
        }
        val tankLayout = labeledView("Tank capacity (${VolumeUnit.GALLONS.displayLabel})", tankInput)
        val batteryLayout = labeledView("Nominal battery capacity (${EnergyUnit.KILOWATT_HOURS.displayLabel})", batteryInput)
        val usableBatteryLayout = labeledView("Usable battery capacity (${EnergyUnit.KILOWATT_HOURS.displayLabel})", usableBatteryInput)
        val electricEfficiencyLayout = labeledView(
            "Expected electric efficiency (${existing?.distanceUnit?.displayLabel ?: DistanceUnit.MILES.displayLabel}/kWh)",
            electricEfficiencyInput,
        )
        val electricityPriceLayout = labeledView("Default electricity price per kWh", electricityPriceInput)
        val volumeUnitLayout = labeledView("Fuel volume unit", volumeUnit.view)
        val mileageLayout = labeledView("Current mileage", mileageInput)
        val hoursLayout = labeledView("Current hours", hoursInput)
        val frontTireLayout = labeledView("Front tire PSI", frontTirePsiInput)
        val rearTireLayout = labeledView("Rear tire PSI", rearTirePsiInput)
        val distanceUnitLayout = labeledView("Distance unit", distanceUnit.view)

        val form = dialogForm().apply {
            addView(labeledView("Name", nameInput))
            addView(labeledView("Make", makeInput))
            addView(labeledView("Model", modelInput))
            addView(labeledView("Year", yearInput))
            addView(labeledView("Asset category", categorySpinner))
            addView(labeledView("Asset type", assetTypeSpinner))
            addView(labeledView("Fuel / Energy Type", fuelTypeSpinner))
            addView(mileageLayout)
            addView(hoursLayout)
            addView(frontTireLayout)
            addView(rearTireLayout)
            addView(tankLayout)
            addView(batteryLayout)
            addView(usableBatteryLayout)
            addView(electricEfficiencyLayout)
            addView(electricityPriceLayout)
            addView(distanceUnitLayout)
            addView(volumeUnitLayout)
            addView(newCarSwitch)
        }

        fun selectedCategory(): AssetCategory = categories[categorySpinner.selectedItemPosition]
        fun selectedAssetType(): AssetType = currentAssetTypes[assetTypeSpinner.selectedItemPosition]
        fun selectedFuelType(): FuelType = fuelTypes[fuelTypeSpinner.selectedItemPosition]

        fun ruleVehicle(): Vehicle =
            (existing ?: Vehicle(
                id = "draft",
                name = "Draft",
                distanceUnit = distanceUnit.selected(),
                volumeUnit = volumeUnit.selected(),
            )).copy(
                assetCategory = selectedCategory(),
                assetType = selectedAssetType(),
                fuelType = selectedFuelType(),
                vehicleType = VehicleType.fromAsset(selectedCategory(), selectedAssetType(), selectedFuelType()),
            )

        fun updateAssetFields() {
            val draft = ruleVehicle()
            mileageLayout.visibility = if (AssetRules.supportsMileage(draft)) View.VISIBLE else View.GONE
            distanceUnitLayout.visibility = if (AssetRules.supportsMileage(draft)) View.VISIBLE else View.GONE
            hoursLayout.visibility = if (AssetRules.supportsHours(draft)) View.VISIBLE else View.GONE
            val tirePsiVisible = draft.assetCategory == AssetCategory.VEHICLE && draft.assetType != AssetType.TRAILER
            frontTireLayout.visibility = if (tirePsiVisible) View.VISIBLE else View.GONE
            rearTireLayout.visibility = if (tirePsiVisible) View.VISIBLE else View.GONE
            tankLayout.visibility = if (AssetRules.showsTankCapacity(draft)) View.VISIBLE else View.GONE
            volumeUnitLayout.visibility = if (AssetRules.showsTankCapacity(draft)) View.VISIBLE else View.GONE
            batteryLayout.visibility = if (AssetRules.showsBatteryCapacity(draft)) View.VISIBLE else View.GONE
            val showElectricProfile = AssetRules.supportsElectricDistanceEstimation(draft)
            usableBatteryLayout.visibility = if (showElectricProfile) View.VISIBLE else View.GONE
            electricEfficiencyLayout.visibility = if (showElectricProfile) View.VISIBLE else View.GONE
            electricityPriceLayout.visibility = if (showElectricProfile) View.VISIBLE else View.GONE
            electricEfficiencyInput.hint = "${distanceUnit.selected().displayLabel} per kWh"
            if (AssetRules.showsTankCapacity(draft)) {
                tankInput.hint = "Tank capacity"
            }
            if (AssetRules.showsBatteryCapacity(draft)) {
                batteryInput.hint = "Battery capacity"
            }
        }

        categorySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val category = categories[position]
                val previous = currentAssetTypes.getOrNull(assetTypeSpinner.selectedItemPosition)
                currentAssetTypes = AssetType.forCategory(category)
                val selectedIndex = currentAssetTypes.indexOf(previous).takeIf { it >= 0 }
                    ?: currentAssetTypes.indexOf(AssetType.defaultForCategory(category)).takeIf { it >= 0 }
                    ?: 0
                setSpinnerItems(assetTypeSpinner, currentAssetTypes.map { it.displayLabel }, selectedIndex)
                updateAssetFields()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        assetTypeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                updateAssetFields()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        fuelTypeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                updateAssetFields()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        (distanceUnit.view as? MaterialButtonToggleGroup)?.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked) updateAssetFields()
        }
        updateAssetFields()

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "Add Asset" else "Edit Asset")
            .setView(scrollDialogView(form))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                val parsedYear = parseOptionalYear(yearInput) ?: return@setOnClickListener
                val year = parsedYear.value
                val category = selectedCategory()
                val assetType = selectedAssetType()
                val fuelType = selectedFuelType()
                val vehicleType = VehicleType.fromAsset(category, assetType, fuelType)
                val draft = ruleVehicle()
                val currentMileage = if (AssetRules.supportsMileage(draft)) {
                    parseNonNegativeDouble(mileageInput, "Current mileage") ?: return@setOnClickListener
                } else {
                    existing?.currentMileage ?: 0.0
                }
                val currentHours = if (AssetRules.supportsHours(draft)) {
                    if (AssetRules.requiresHours(draft)) {
                        parseNonNegativeDouble(hoursInput, "Current hours") ?: return@setOnClickListener
                    } else {
                        val parsed = parseOptionalNonNegativeDouble(hoursInput, "Current hours") ?: return@setOnClickListener
                        parsed.value ?: existing?.currentHours
                    }
                } else {
                    null
                }
                val tirePsiVisible = category == AssetCategory.VEHICLE && assetType != AssetType.TRAILER
                val frontTirePsi = if (tirePsiVisible) parseOptionalPositiveDouble(frontTirePsiInput, "Front tire PSI")?.value else null
                if (tirePsiVisible && frontTirePsi == null && frontTirePsiInput.text.toString().trim().isNotBlank()) return@setOnClickListener
                val rearTirePsi = if (tirePsiVisible) parseOptionalPositiveDouble(rearTirePsiInput, "Rear tire PSI")?.value else null
                if (tirePsiVisible && rearTirePsi == null && rearTirePsiInput.text.toString().trim().isNotBlank()) return@setOnClickListener
                val tankCapacity = if (fuelType.usesTankCapacity) {
                    val parsed = parseOptionalPositiveDouble(tankInput, "Tank capacity") ?: return@setOnClickListener
                    parsed.value ?: 0.0
                } else {
                    0.0
                }
                val batteryCapacity = if (fuelType.usesBatteryCapacity) {
                    val parsed = parseOptionalPositiveDouble(batteryInput, "Battery capacity") ?: return@setOnClickListener
                    parsed.value
                } else {
                    null
                }
                val supportsElectricProfile = AssetRules.supportsElectricDistanceEstimation(draft)
                val usableBatteryCapacity = if (supportsElectricProfile) {
                    val parsed = parseOptionalPositiveDouble(usableBatteryInput, "Usable battery capacity") ?: return@setOnClickListener
                    parsed.value
                } else {
                    null
                }
                if (usableBatteryCapacity != null && batteryCapacity != null && usableBatteryCapacity > batteryCapacity) {
                    showToast("Usable battery capacity cannot exceed nominal battery capacity.")
                    return@setOnClickListener
                }
                val electricEfficiency = if (supportsElectricProfile) {
                    val parsed = parseOptionalPositiveDouble(electricEfficiencyInput, "Electric efficiency") ?: return@setOnClickListener
                    parsed.value
                } else {
                    null
                }
                val electricityPrice = if (supportsElectricProfile) {
                    val parsed = parseOptionalNonNegativeDouble(electricityPriceInput, "Electricity price") ?: return@setOnClickListener
                    parsed.value
                } else {
                    null
                }
                if (name.isBlank()) {
                    showToast("Asset name is required.")
                    return@setOnClickListener
                }

                val now = LocalDateTime.now()
                val vehicle = Vehicle(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    name = name,
                    make = makeInput.text.toString().trim(),
                    model = modelInput.text.toString().trim(),
                    year = year,
                    assetCategory = category,
                    assetType = assetType,
                    currentMileage = currentMileage,
                    currentHours = currentHours,
                    fuelType = fuelType,
                    vehicleType = vehicleType,
                    tankCapacity = tankCapacity,
                    batteryCapacity = batteryCapacity,
                    usableBatteryCapacity = usableBatteryCapacity,
                    electricEfficiencyDistancePerKwh = electricEfficiency,
                    electricityPricePerKwh = electricityPrice,
                    recommendedFrontTirePsi = frontTirePsi,
                    recommendedRearTirePsi = rearTirePsi,
                    stationSuggestions = existing?.stationSuggestions.orEmpty(),
                    maintenanceNoteSuggestions = existing?.maintenanceNoteSuggestions.orEmpty(),
                    distanceUnit = distanceUnit.selected(),
                    volumeUnit = volumeUnit.selected(),
                    energyUnit = EnergyUnit.KILOWATT_HOURS,
                    archived = existing?.archived ?: false,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                )
                val hasStoredElectricCheckpoints = data.meterLogs.any {
                    it.vehicleId == vehicle.id && it.electricDistance != null
                }
                if (hasStoredElectricCheckpoints && !AssetRules.requiresElectricDistanceCheckpoint(vehicle)) {
                    showToast("Remove this asset's electric-distance checkpoint logs before changing it to a type that does not use them.")
                    return@setOnClickListener
                }
                val seededTemplates = if (existing == null) MaintenanceDefaults.templatesForAsset(vehicle) else emptyList()
                val seededMaintenanceItems = seededTemplates.map { template -> template.toMaintenanceItem(vehicle.id) }
                val seededBaselineLogs = if (existing == null && newCarSwitch.isChecked) {
                    MaintenanceDefaults.baselineServiceLogsForNewVehicle(
                        vehicle = vehicle,
                        items = seededMaintenanceItems,
                        createdAt = LocalDateTime.now(),
                    )
                } else {
                    emptyList()
                }
                val updatedVehicles = if (existing == null) {
                    data.vehicles + vehicle
                } else {
                    data.vehicles.map { if (it.id == existing.id) vehicle else it }
                }
                val profileWasConfigured = existing?.let {
                    it.electricEfficiencyDistancePerKwh != null && it.electricityPricePerKwh != null
                } ?: false
                val needsBevBaseline = AssetRules.canInferElectricDistanceFromOdometer(vehicle) &&
                    electricEfficiency != null && electricityPrice != null && !profileWasConfigured
                val electricBaseline = if (needsBevBaseline) {
                    listOf(
                        MeterLog(
                            id = UUID.randomUUID().toString(),
                            vehicleId = vehicle.id,
                            dateTime = now,
                            mileage = currentMileage,
                            source = MeterLogSource.ELECTRIC_PROFILE_BASELINE,
                            notes = "Electric usage tracking baseline",
                        ),
                    )
                } else {
                    emptyList()
                }
                if (persistData(
                        data.copy(
                            vehicles = updatedVehicles,
                            meterLogs = data.meterLogs + electricBaseline,
                            maintenanceItems = data.maintenanceItems + seededMaintenanceItems,
                            maintenanceServiceLogs = data.maintenanceServiceLogs + seededBaselineLogs,
                        ),
                        if (existing == null) "Asset saved." else "Asset updated.",
                    )
                ) {
                    dialog.dismiss()
                    if (existing == null) renderMainScreen() else renderVehicleDetail(vehicle.id)
                }
            }
        }
        dialog.show()
    }

    private fun showAddFuelEntryDialog(
        vehicle: Vehicle,
        entryType: EnergyEntryType = EnergyEntryType.FUEL,
        existing: FuelEntry? = null,
    ) {
        if (entryType == EnergyEntryType.FUEL && !AssetRules.usesFuelLogs(vehicle)) {
            showToast("Fuel logs are not available for this asset's fuel or energy type.")
            return
        }
        if (entryType == EnergyEntryType.CHARGING && !AssetRules.usesChargingLogs(vehicle)) {
            showToast("Charging logs are not available for this asset's fuel or energy type.")
            return
        }
        val seed = existing?.dateTime ?: LocalDateTime.now()
        val dateInput = createInput("Date", InputType.TYPE_CLASS_DATETIME).apply {
            setText(seed.toLocalDate().format(inputDateFormatter))
        }
        val timeInput = createInput("Time", InputType.TYPE_CLASS_DATETIME).apply {
            setText(seed.toLocalTime().withSecond(0).withNano(0).format(inputTimeFormatter))
        }
        val odometerInput = createInput("Odometer", decimalInputType()).apply {
            setText(formatPlainNumber(existing?.odometer ?: FuelCalculator.buildVehicleSummary(vehicle, data).currentMileage))
        }
        val hoursInput = createInput("Hours", decimalInputType()).apply {
            setText((existing?.hours ?: FuelCalculator.buildVehicleSummary(vehicle, data).currentHours)?.let(::formatPlainNumber).orEmpty())
        }
        val fuelInput = createInput(entryAmountLabel(entryType), decimalInputType()).apply {
            setText(existing?.fuelAmount?.let(::formatPlainNumber).orEmpty())
        }
        val priceInput = createInput("Price per ${FuelCalculator.entryUnitLabel(vehicle, entryType)}", decimalInputType()).apply {
            setText(existing?.pricePerUnit?.let(::formatPlainNumber).orEmpty())
        }
        val gasolineGrades = GasolineGrade.entries.toList()
        val gasolineGradeSpinner = createSpinner(
            gasolineGrades.map { it.displayLabel },
            gasolineGrades.indexOf(existing?.gasolineGrade ?: GasolineGrade.REGULAR).takeIf { it >= 0 } ?: 0,
        )
        val locationLabel = if (entryType == EnergyEntryType.CHARGING) "Location" else "Station"
        val locationInput = createInput(locationLabel, InputType.TYPE_CLASS_TEXT).apply {
            setText(existing?.station.orEmpty())
        }
        var stationSuggestions = vehicle.stationSuggestions
        installStationSuggestionDropdown(input = locationInput, vehicleId = vehicle.id, suggestions = { stationSuggestions }, onSuggestionsChanged = { stationSuggestions = it })
        val oilMixInput = createInput("Oil mix ratio", InputType.TYPE_CLASS_TEXT).apply {
            hint = "50:1"
            setText(existing?.oilMixRatio.orEmpty())
        }
        val notesInput = createInput("Notes", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
            minLines = 2
            setText(existing?.notes.orEmpty())
        }
        val fullTankSwitch = SwitchMaterial(this).apply {
            text = if (entryType == EnergyEntryType.CHARGING) "Full charge" else "Full tank"
            isChecked = existing?.isFullTank ?: true
            setTextColor(color(R.color.text_primary))
        }
        val odometerLayout = labeledView("Odometer (${FuelCalculator.distanceUnitLabel(vehicle)})", odometerInput)
        val hoursLayout = labeledView("Hours (${FuelCalculator.hourUnitLabel()})", hoursInput)
        val gasolineGradeLayout = labeledView("Gasoline grade", gasolineGradeSpinner)
        val oilMixLayout = labeledView("Oil mix ratio", oilMixInput)

        val form = dialogForm().apply {
            addView(labeledView("Date (YYYY-MM-DD)", dateInput))
            addView(labeledView("Time (HH:MM)", timeInput))
            addView(odometerLayout)
            addView(hoursLayout)
            addView(labeledView("${entryAmountLabel(entryType)} (${FuelCalculator.entryUnitLabel(vehicle, entryType)})", fuelInput))
            addView(labeledView("Price per ${FuelCalculator.entryUnitLabel(vehicle, entryType)}", priceInput))
            addView(gasolineGradeLayout)
            addView(labeledView(locationLabel, locationInput))
            addView(oilMixLayout)
            addView(labeledView("Notes", notesInput))
            addView(fullTankSwitch)
        }
        odometerLayout.visibility = if (AssetRules.supportsMileage(vehicle)) View.VISIBLE else View.GONE
        hoursLayout.visibility = if (AssetRules.supportsHours(vehicle)) View.VISIBLE else View.GONE
        gasolineGradeLayout.visibility = if (usesGasolineGrades(vehicle, entryType)) View.VISIBLE else View.GONE
        oilMixLayout.visibility = if (entryType == EnergyEntryType.FUEL && vehicle.fuelType == FuelType.MIXED_GAS) View.VISIBLE else View.GONE

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(
                when {
                    existing != null && entryType == EnergyEntryType.CHARGING -> "Edit Charging"
                    existing != null -> "Edit Fuel"
                    entryType == EnergyEntryType.CHARGING -> "Add Charging"
                    else -> "Add Fuel"
                },
            )
            .setView(scrollDialogView(form))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val dateTime = parseDateTime(dateInput, timeInput) ?: return@setOnClickListener
                val odometer = if (AssetRules.supportsMileage(vehicle)) {
                    parseNonNegativeDouble(odometerInput, "Odometer") ?: return@setOnClickListener
                } else {
                    vehicle.currentMileage
                }
                val hours = if (AssetRules.supportsHours(vehicle)) {
                    if (AssetRules.requiresHours(vehicle)) {
                        parseNonNegativeDouble(hoursInput, "Hours") ?: return@setOnClickListener
                    } else {
                        val parsed = parseOptionalNonNegativeDouble(hoursInput, "Hours") ?: return@setOnClickListener
                        parsed.value
                    }
                } else {
                    null
                }
                val fuelAmount = parsePositiveDouble(fuelInput, entryAmountLabel(entryType)) ?: return@setOnClickListener
                val pricePerUnit = parseNonNegativeDouble(priceInput, "Price per unit") ?: return@setOnClickListener
                val gasolineGrade = if (usesGasolineGrades(vehicle, entryType)) {
                    gasolineGrades[gasolineGradeSpinner.selectedItemPosition]
                } else {
                    GasolineGrade.REGULAR
                }
                val station = locationInput.text.toString().trim()

                val entry = if (existing != null) {
                    existing.copy(
                        dateTime = dateTime,
                        odometer = odometer,
                        hours = hours,
                        fuelAmount = fuelAmount,
                        pricePerUnit = pricePerUnit,
                        isFullTank = fullTankSwitch.isChecked,
                        gasolineGrade = gasolineGrade,
                        station = station,
                        oilMixRatio = if (entryType == EnergyEntryType.FUEL && vehicle.fuelType == FuelType.MIXED_GAS) oilMixInput.text.toString().trim() else "",
                        notes = notesInput.text.toString().trim(),
                        updatedAt = LocalDateTime.now(),
                    )
                } else {
                    FuelEntry(
                        id = UUID.randomUUID().toString(),
                        vehicleId = vehicle.id,
                        dateTime = dateTime,
                        odometer = odometer,
                        hours = hours,
                        fuelAmount = fuelAmount,
                        pricePerUnit = pricePerUnit,
                        isFullTank = fullTankSwitch.isChecked,
                        entryType = entryType,
                        gasolineGrade = gasolineGrade,
                        station = station,
                        oilMixRatio = if (entryType == EnergyEntryType.FUEL && vehicle.fuelType == FuelType.MIXED_GAS) oilMixInput.text.toString().trim() else "",
                        notes = notesInput.text.toString().trim(),
                    )
                }
                val updated = data.copy(
                    vehicles = data.vehicles
                        .updateVehicleMileage(vehicle.id, odometer)
                        .updateVehicleHours(vehicle.id, hours)
                        .rememberStationSuggestion(vehicle.id, station),
                    fuelEntries = if (existing != null) {
                        data.fuelEntries.map { if (it.id == existing.id) entry else it }
                    } else {
                        data.fuelEntries + entry
                    },
                )
                val message = when {
                    existing != null && entryType == EnergyEntryType.CHARGING -> "Charging entry updated."
                    existing != null -> "Fuel entry updated."
                    entryType == EnergyEntryType.CHARGING -> "Charging entry saved."
                    else -> "Fuel entry saved."
                }
                if (persistData(updated, message)) {
                    dialog.dismiss()
                    renderVehicleDetail(vehicle.id, initialDestination = VehicleDashboardDestination.LOGS)
                }
            }
        }
        dialog.show()
    }

    private fun showMaintenanceItemDialog(vehicle: Vehicle, existing: MaintenanceItem? = null) {
        val categories = data.maintenanceCategories
        val importances = MaintenanceImportance.entries.toList()
        val nameInput = createInput("Name", InputType.TYPE_CLASS_TEXT).apply { setText(existing?.name.orEmpty()) }
        val categorySpinner = createSpinner(
            categories.map { it.name },
            categories.indexOfFirst { it.id == existing?.categoryId }.takeIf { it >= 0 } ?: 0,
        )
        val importanceSpinner = createSpinner(
            importances.map { it.displayLabel },
            importances.indexOf(existing?.importance ?: MaintenanceImportance.MEDIUM).takeIf { it >= 0 } ?: 0,
        )
        val intervalMilesInput = createInput("Interval miles", decimalInputType()).apply {
            setText(existing?.intervalMiles?.let(::formatPlainNumber).orEmpty())
        }
        val intervalHoursInput = createInput("Interval hours", decimalInputType()).apply {
            setText(existing?.intervalHours?.let(::formatPlainNumber).orEmpty())
        }
        val intervalDaysInput = createInput("Interval days", InputType.TYPE_CLASS_NUMBER).apply {
            setText(existing?.intervalTimeDays?.toString().orEmpty())
        }
        val notesInput = createInput("Notes", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
            minLines = 2
            setText(existing?.notes.orEmpty())
        }
        val intervalMilesLayout = labeledView("Interval miles", intervalMilesInput)
        val intervalHoursLayout = labeledView("Interval hours", intervalHoursInput)
        intervalMilesLayout.visibility = if (AssetRules.supportsMileage(vehicle)) View.VISIBLE else View.GONE
        intervalHoursLayout.visibility = if (AssetRules.supportsHours(vehicle)) View.VISIBLE else View.GONE

        val form = dialogForm().apply {
            addView(labeledView("Name", nameInput))
            addView(labeledView("Category", categorySpinner))
            addView(labeledView("Importance", importanceSpinner))
            addView(intervalMilesLayout)
            addView(intervalHoursLayout)
            addView(labeledView("Interval days", intervalDaysInput))
            addView(labeledView("Notes", notesInput))
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existing == null) "Add Maintenance Item" else "Edit Maintenance Item")
            .setView(scrollDialogView(form))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                if (name.isBlank()) {
                    showToast("Maintenance item name is required.")
                    return@setOnClickListener
                }
                val parsedIntervalMiles = parseOptionalPositiveDouble(intervalMilesInput, "Interval miles") ?: return@setOnClickListener
                val parsedIntervalHours = parseOptionalPositiveDouble(intervalHoursInput, "Interval hours") ?: return@setOnClickListener
                val parsedIntervalDays = parseOptionalPositiveInt(intervalDaysInput, "Interval days") ?: return@setOnClickListener
                val now = LocalDateTime.now()
                val item = MaintenanceItem(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    vehicleId = vehicle.id,
                    categoryId = categories[categorySpinner.selectedItemPosition].id,
                    name = name,
                    intervalMiles = parsedIntervalMiles.value.takeIf { AssetRules.supportsMileage(vehicle) },
                    intervalHours = parsedIntervalHours.value.takeIf { AssetRules.supportsHours(vehicle) },
                    intervalTimeDays = parsedIntervalDays.value,
                    notes = notesInput.text.toString().trim(),
                    importance = importances[importanceSpinner.selectedItemPosition],
                    active = existing?.active ?: true,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                )
                val updatedItems = if (existing == null) {
                    data.maintenanceItems + item
                } else {
                    data.maintenanceItems.map { if (it.id == existing.id) item else it }
                }
                if (persistData(data.copy(maintenanceItems = updatedItems), "Maintenance item saved.")) {
                    dialog.dismiss()
                    renderVehicleDetail(
                        vehicle.id,
                        initialDestination = VehicleDashboardDestination.MAINTENANCE,
                        focusedMaintenanceItemId = item.id,
                    )
                }
            }
        }
        dialog.show()
    }

    private fun showLogServiceDialog(
        vehicle: Vehicle,
        preselectedItem: MaintenanceItem? = null,
        existingLog: MaintenanceServiceLog? = null,
    ) {
        val items = data.maintenanceItems
            .filter { it.vehicleId == vehicle.id }
            .sortedBy { it.name.lowercase() }
        if (items.isEmpty()) {
            showToast("Add a maintenance item before logging service.")
            return
        }

        val seed = existingLog?.dateTime ?: LocalDateTime.now()
        val selectedIndex = existingLog?.let { existing ->
            items.indexOfFirst { it.id == existing.maintenanceItemId }.takeIf { it >= 0 }
        } ?: preselectedItem?.let { selected ->
            items.indexOfFirst { it.id == selected.id }.takeIf { it >= 0 }
        } ?: 0
        val itemSpinner = createSpinner(items.map { it.name }, selectedIndex)
        val dateInput = createInput("Date", InputType.TYPE_CLASS_DATETIME).apply {
            setText(seed.toLocalDate().format(inputDateFormatter))
        }
        val timeInput = createInput("Time", InputType.TYPE_CLASS_DATETIME).apply {
            setText(seed.toLocalTime().withSecond(0).withNano(0).format(inputTimeFormatter))
        }
        val odometerInput = createInput("Odometer", decimalInputType()).apply {
            setText(formatPlainNumber(existingLog?.odometer ?: FuelCalculator.buildVehicleSummary(vehicle, data).currentMileage))
        }
        val hoursInput = createInput("Hours", decimalInputType()).apply {
            setText((existingLog?.hours ?: FuelCalculator.buildVehicleSummary(vehicle, data).currentHours)?.let(::formatPlainNumber).orEmpty())
        }
        val costInput = createInput("Cost", decimalInputType()).apply {
            setText(existingLog?.cost?.let(::formatPlainNumber) ?: "0")
        }
        val notesInput = createInput("Notes", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
            minLines = 2
            setText(existingLog?.notes.orEmpty())
        }
        var noteSuggestions = vehicle.maintenanceNoteSuggestions
        installSuggestionDropdown(
            input = notesInput,
            suggestions = { noteSuggestions },
            onSuggestionsChanged = { noteSuggestions = it },
            onRemoveSuggestion = { suggestion, onRemoved ->
                confirmRemoveMaintenanceNoteSuggestion(vehicle.id, suggestion, onRemoved)
            },
        )
        val odometerLayout = labeledView("Odometer (${FuelCalculator.distanceUnitLabel(vehicle)})", odometerInput)
        val hoursLayout = labeledView("Hours (${FuelCalculator.hourUnitLabel()})", hoursInput)
        odometerLayout.visibility = if (AssetRules.supportsMileage(vehicle)) View.VISIBLE else View.GONE
        hoursLayout.visibility = if (AssetRules.supportsHours(vehicle)) View.VISIBLE else View.GONE

        val form = dialogForm().apply {
            addView(labeledView("Maintenance item", itemSpinner))
            addView(labeledView("Date (YYYY-MM-DD)", dateInput))
            addView(labeledView("Time (HH:MM)", timeInput))
            addView(odometerLayout)
            addView(hoursLayout)
            addView(labeledView("Cost", costInput))
            addView(labeledView("Notes", notesInput))
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existingLog != null) "Edit Maintenance Log" else "Log Maintenance")
            .setView(scrollDialogView(form))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val item = items[itemSpinner.selectedItemPosition]
                val dateTime = parseDateTime(dateInput, timeInput) ?: return@setOnClickListener
                val odometer = if (AssetRules.supportsMileage(vehicle)) {
                    parseNonNegativeDouble(odometerInput, "Odometer") ?: return@setOnClickListener
                } else {
                    vehicle.currentMileage
                }
                val hours = if (AssetRules.supportsHours(vehicle)) {
                    if (AssetRules.requiresHours(vehicle)) {
                        parseNonNegativeDouble(hoursInput, "Hours") ?: return@setOnClickListener
                    } else {
                        val parsed = parseOptionalNonNegativeDouble(hoursInput, "Hours") ?: return@setOnClickListener
                        parsed.value
                    }
                } else {
                    null
                }
                val cost = parseNonNegativeDouble(costInput, "Cost") ?: return@setOnClickListener
                val notes = notesInput.text.toString().trim()
                val log = if (existingLog != null) {
                    existingLog.copy(
                        maintenanceItemId = item.id,
                        dateTime = dateTime,
                        odometer = odometer,
                        hours = hours,
                        cost = cost,
                        notes = notes,
                        updatedAt = LocalDateTime.now(),
                    )
                } else {
                    MaintenanceServiceLog(
                        id = UUID.randomUUID().toString(),
                        vehicleId = vehicle.id,
                        maintenanceItemId = item.id,
                        dateTime = dateTime,
                        odometer = odometer,
                        hours = hours,
                        cost = cost,
                        notes = notes,
                    )
                }
                val updated = data.copy(
                    vehicles = data.vehicles
                        .updateVehicleMileage(vehicle.id, odometer)
                        .updateVehicleHours(vehicle.id, hours)
                        .rememberMaintenanceNoteSuggestion(vehicle.id, notes),
                    maintenanceServiceLogs = if (existingLog != null) {
                        data.maintenanceServiceLogs.map { if (it.id == existingLog.id) log else it }
                    } else {
                        data.maintenanceServiceLogs + log
                    },
                )
                if (persistData(updated, if (existingLog != null) "Maintenance log updated." else "Maintenance logged.")) {
                    dialog.dismiss()
                    renderVehicleDetail(
                        vehicle.id,
                        initialDestination = VehicleDashboardDestination.MAINTENANCE,
                        focusedMaintenanceItemId = item.id,
                    )
                }
            }
        }
        dialog.show()
    }

    private fun showMeterUpdateDialog(vehicle: Vehicle, existingLog: MeterLog? = null) {
        if (!AssetRules.supportsMileage(vehicle) && !AssetRules.supportsHours(vehicle)) {
            showToast("Meter updates are not available for this asset.")
            return
        }

        val summary = FuelCalculator.buildVehicleSummary(vehicle, data)
        val seed = existingLog?.dateTime ?: LocalDateTime.now()
        val dateInput = createInput("Date", InputType.TYPE_CLASS_DATETIME).apply {
            setText(seed.toLocalDate().format(inputDateFormatter))
        }
        val timeInput = createInput("Time", InputType.TYPE_CLASS_DATETIME).apply {
            setText(seed.toLocalTime().withSecond(0).withNano(0).format(inputTimeFormatter))
        }
        val mileageInput = createInput("Mileage", decimalInputType()).apply {
            setText(
                when {
                    !AssetRules.supportsMileage(vehicle) -> ""
                    existingLog?.mileage != null -> formatPlainNumber(existingLog.mileage)
                    else -> formatPlainNumber(summary.currentMileage)
                },
            )
        }
        val hoursInput = createInput("Hours", decimalInputType()).apply {
            setText((existingLog?.hours ?: summary.currentHours)?.let(::formatPlainNumber).orEmpty())
        }
        val latestElectricDistance = FuelCalculator.meterLogsForVehicle(data.meterLogs, vehicle.id)
            .filter { it.electricDistance != null }
            .maxByOrNull { it.dateTime }
            ?.electricDistance
        val electricDistanceInput = createInput("Accumulated electric distance", decimalInputType()).apply {
            val startingElectricDistance = if (existingLog != null) existingLog.electricDistance else latestElectricDistance
            setText(startingElectricDistance?.let(::formatPlainNumber).orEmpty())
        }
        val notesInput = createInput("Notes", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE).apply {
            minLines = 2
            setText(existingLog?.notes.orEmpty())
        }
        val mileageLayout = labeledView("Mileage (${FuelCalculator.distanceUnitLabel(vehicle)})", mileageInput)
        val hoursLayout = labeledView("Hours (${FuelCalculator.hourUnitLabel()})", hoursInput)
        val electricDistanceLayout = labeledView(
            "Accumulated electric distance (${FuelCalculator.distanceUnitLabel(vehicle)})",
            electricDistanceInput,
        )
        mileageLayout.visibility = if (AssetRules.supportsMileage(vehicle)) View.VISIBLE else View.GONE
        hoursLayout.visibility = if (AssetRules.supportsHours(vehicle)) View.VISIBLE else View.GONE
        electricDistanceLayout.visibility = if (AssetRules.requiresElectricDistanceCheckpoint(vehicle)) View.VISIBLE else View.GONE

        val form = dialogForm().apply {
            addView(labeledView("Date (YYYY-MM-DD)", dateInput))
            addView(labeledView("Time (HH:MM)", timeInput))
            addView(mileageLayout)
            addView(hoursLayout)
            addView(electricDistanceLayout)
            addView(labeledView("Notes", notesInput))
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (existingLog != null) "Edit Meter Update" else "Update Meter")
            .setView(scrollDialogView(form))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val dateTime = parseDateTime(dateInput, timeInput) ?: return@setOnClickListener
                val mileage = if (AssetRules.supportsMileage(vehicle)) {
                    val parsed = parseOptionalNonNegativeDouble(mileageInput, "Mileage") ?: return@setOnClickListener
                    parsed.value
                } else {
                    null
                }
                val hours = if (AssetRules.supportsHours(vehicle)) {
                    val parsed = parseOptionalNonNegativeDouble(hoursInput, "Hours") ?: return@setOnClickListener
                    parsed.value
                } else {
                    null
                }
                val electricDistance = if (AssetRules.requiresElectricDistanceCheckpoint(vehicle)) {
                    val parsed = parseOptionalNonNegativeDouble(electricDistanceInput, "Accumulated electric distance")
                        ?: return@setOnClickListener
                    parsed.value
                } else {
                    null
                }
                if (electricDistance != null && mileage == null) {
                    showToast("An electric-distance checkpoint also requires the odometer value.")
                    return@setOnClickListener
                }
                if (mileage == null && hours == null && electricDistance == null) {
                    showToast("Enter mileage, hours, electric distance, or a supported combination.")
                    return@setOnClickListener
                }

                val meterLog = if (existingLog != null) {
                    existingLog.copy(
                        dateTime = dateTime,
                        mileage = mileage,
                        hours = hours,
                        electricDistance = electricDistance,
                        source = if (hours != null && mileage == null) MeterLogSource.HOUR_METER else MeterLogSource.MANUAL,
                        notes = notesInput.text.toString().trim(),
                        updatedAt = LocalDateTime.now(),
                    )
                } else {
                    MeterLog(
                        id = UUID.randomUUID().toString(),
                        vehicleId = vehicle.id,
                        dateTime = dateTime,
                        mileage = mileage,
                        hours = hours,
                        electricDistance = electricDistance,
                        source = if (hours != null && mileage == null) MeterLogSource.HOUR_METER else MeterLogSource.MANUAL,
                        notes = notesInput.text.toString().trim(),
                    )
                }
                val updatedMeterLogs = if (existingLog != null) {
                    data.meterLogs.map { if (it.id == existingLog.id) meterLog else it }
                } else {
                    data.meterLogs + meterLog
                }
                FuelCalculator.electricDistanceCheckpointError(vehicle, updatedMeterLogs)?.let { error ->
                    showToast(error)
                    return@setOnClickListener
                }
                val updated = data.copy(
                    vehicles = data.vehicles
                        .updateVehicleMileage(vehicle.id, mileage)
                        .updateVehicleHours(vehicle.id, hours),
                    meterLogs = updatedMeterLogs,
                )
                if (persistData(updated, if (existingLog != null) "Meter update edited." else "Meter updated.")) {
                    dialog.dismiss()
                    renderVehicleDetail(vehicle.id, initialDestination = VehicleDashboardDestination.LOGS)
                }
            }
        }
        dialog.show()
    }

    private fun showSettingsDialog() {
        val thresholdInput = createInput("Due soon threshold percent", InputType.TYPE_CLASS_NUMBER).apply {
            setText(data.settings.dueSoonThresholdPercent.toString())
        }
        val remindersSwitch = SwitchMaterial(this).apply {
            text = "Daily maintenance reminders"
            isChecked = data.settings.maintenanceRemindersEnabled
            setTextColor(color(R.color.text_primary))
        }
        val permissionText = TextView(this).apply {
            text = "Notification status: ${notificationStatusText()}"
            textSize = 14f
            setTextColor(color(R.color.text_secondary))
        }

        val form = dialogForm().apply {
            addView(labeledView("Due soon threshold percent", thresholdInput))
            addView(remindersSwitch)
            addView(permissionText)
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Settings")
            .setView(scrollDialogView(form))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val threshold = parseThresholdPercent(thresholdInput) ?: return@setOnClickListener
                val remindersEnabled = remindersSwitch.isChecked
                val updated = data.copy(
                    settings = data.settings.copy(
                        dueSoonThresholdPercent = threshold,
                        maintenanceRemindersEnabled = remindersEnabled,
                    ),
                )
                if (persistData(updated, "Settings saved.")) {
                    dialog.dismiss()
                    if (remindersEnabled) requestNotificationPermissionIfNeeded()
                    selectedVehicleId?.let(::renderVehicleDetail) ?: renderMainScreen()
                }
            }
        }
        dialog.show()
    }

    private fun confirmArchiveVehicle(vehicle: Vehicle) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Archive Asset")
            .setMessage("Archive ${vehicle.name}? Its logs and maintenance history will be kept, and it will be hidden from the home screen by default.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Archive") { _, _ ->
                val updated = data.copy(
                    vehicles = data.vehicles.map {
                        if (it.id == vehicle.id) it.copy(archived = true, updatedAt = LocalDateTime.now()) else it
                    },
                )
                if (persistData(updated, "Asset archived.")) renderMainScreen()
            }
            .show()
    }

    private fun confirmRestoreArchivedVehicle(vehicle: Vehicle) {
        if (!vehicle.archived) {
            showToast("Only archived assets can be restored from Archives.")
            return
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Restore Asset")
            .setMessage("Restore ${vehicle.name}? Its logs and maintenance history will be kept, and it will appear on the main dashboard again.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Restore") { _, _ ->
                val updated = data.copy(
                    vehicles = data.vehicles.map {
                        if (it.id == vehicle.id) it.copy(archived = false, updatedAt = LocalDateTime.now()) else it
                    },
                )
                if (persistData(updated, "Asset restored.")) renderArchiveScreen()
            }
            .show()
    }

    private fun confirmDeleteArchivedVehicle(vehicle: Vehicle) {
        if (!vehicle.archived) {
            showToast("Only archived assets can be permanently deleted.")
            return
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Delete Archived Asset")
            .setMessage(
                "Permanently delete ${vehicle.name} and its local fuel, charging, meter, maintenance item, and service history? " +
                    "This cannot be undone in the app. Create a backup first if you may need to restore it later.",
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                val updated = FuelCalculator.removeVehicleAndRelatedData(data, vehicle.id)
                if (persistData(updated, "Archived asset deleted.")) renderArchiveScreen()
            }
            .show()
    }

    private fun confirmDeleteFuelEntry(vehicle: Vehicle, entry: FuelEntry) {
        MaterialAlertDialogBuilder(this)
            .setTitle(if (entry.entryType == EnergyEntryType.CHARGING) "Delete Charging Entry" else "Delete Fuel Entry")
            .setMessage(
                "Delete the ${if (entry.entryType == EnergyEntryType.CHARGING) "charging" else "fuel"} entry from " +
                    "${entry.dateTime.format(dateFormatter)}?",
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                if (persistData(
                        data.copy(fuelEntries = data.fuelEntries.filterNot { it.id == entry.id }),
                        if (entry.entryType == EnergyEntryType.CHARGING) "Charging entry deleted." else "Fuel entry deleted.",
                    )
                ) {
                    renderVehicleDetail(vehicle.id, initialDestination = VehicleDashboardDestination.LOGS)
                }
            }
            .show()
    }

    private fun confirmDeleteMaintenanceServiceLog(vehicle: Vehicle, log: MaintenanceServiceLog) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete Maintenance Log")
            .setMessage("Delete the maintenance log from ${log.dateTime.format(dateFormatter)}?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                if (persistData(
                        data.copy(maintenanceServiceLogs = data.maintenanceServiceLogs.filterNot { it.id == log.id }),
                        "Maintenance log deleted.",
                    )
                ) {
                    renderVehicleDetail(vehicle.id, initialDestination = VehicleDashboardDestination.LOGS)
                }
            }
            .show()
    }

    private fun confirmDeleteMeterLog(vehicle: Vehicle, log: MeterLog) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete Meter Update")
            .setMessage("Delete the meter update from ${log.dateTime.format(dateFormatter)}?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                if (persistData(
                        data.copy(meterLogs = data.meterLogs.filterNot { it.id == log.id }),
                        "Meter update deleted.",
                    )
                ) {
                    renderVehicleDetail(vehicle.id, initialDestination = VehicleDashboardDestination.LOGS)
                }
            }
            .show()
    }

    private fun confirmDeleteMaintenanceItem(vehicle: Vehicle, item: MaintenanceItem) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Disable Maintenance Item")
            .setMessage("Disable ${item.name}? Existing service history will be preserved, but the item will no longer appear in urgent maintenance.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Disable") { _, _ ->
                val updated = data.copy(
                    maintenanceItems = data.maintenanceItems.map {
                        if (it.id == item.id) it.copy(active = false, updatedAt = LocalDateTime.now()) else it
                    },
                )
                if (persistData(updated, "Maintenance item disabled.")) {
                    renderVehicleDetail(
                        vehicle.id,
                        initialDestination = VehicleDashboardDestination.MAINTENANCE,
                        focusedMaintenanceItemId = item.id,
                    )
                }
            }
            .show()
    }

    private fun enableMaintenanceItem(vehicle: Vehicle, item: MaintenanceItem) {
        val updated = data.copy(
            maintenanceItems = data.maintenanceItems.map {
                if (it.id == item.id) it.copy(active = true, updatedAt = LocalDateTime.now()) else it
            },
        )
        if (persistData(updated, "Maintenance item enabled.")) {
            renderVehicleDetail(
                vehicle.id,
                initialDestination = VehicleDashboardDestination.MAINTENANCE,
                focusedMaintenanceItemId = item.id,
            )
        }
    }

    private fun confirmRestore(restoredData: FuelMathData) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Restore Backup")
            .setMessage(
                "Replace local data with ${restoredData.vehicles.size} vehicles, " +
                    "${restoredData.fuelEntries.size} fuel entries, " +
                    "${restoredData.meterLogs.size} meter logs, " +
                    "${restoredData.maintenanceItems.size} maintenance items, and " +
                    "${restoredData.maintenanceServiceLogs.size} service logs?",
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Restore") { _, _ ->
                if (persistData(restoredData, "Backup restored.")) {
                    renderMainScreen()
                }
            }
            .show()
    }

    private fun confirmImportAsset(importedData: FuelMathData) {
        if (importedData.vehicles.size != 1) {
            showError("Asset import files must contain exactly one asset.")
            return
        }

        val importedVehicle = importedData.vehicles.single()
        val existingVehicle = data.vehicles.firstOrNull { it.id == importedVehicle.id }
        val message = if (existingVehicle == null) {
            "Import ${importedVehicle.name} with its fuel, charging, meter, maintenance item, and service history?"
        } else {
            "Replace local records for ${existingVehicle.name} with the imported ${importedVehicle.name} asset history? Other assets will not be changed."
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Import Asset")
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Import") { _, _ ->
                val updated = mergeImportedAsset(data, importedData)
                if (persistData(updated, "Asset imported.")) {
                    renderMainScreen()
                }
            }
            .show()
    }

    private fun persistData(updatedData: FuelMathData, successMessage: String): Boolean {
        return try {
            if (repository.saveData(updatedData)) {
                data = updatedData
                MaintenanceReminderScheduler.sync(this, data)
                showToast(successMessage)
                true
            } else {
                showError("Unable to save data. SharedPreferences commit returned false.")
                false
            }
        } catch (error: RuntimeException) {
            showError("Unable to save data.", error)
            false
        }
    }

    private fun createDocument(requestCode: Int, mimeType: String, fileName: String) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeType
            putExtra(Intent.EXTRA_TITLE, fileName)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, requestCode)
    }

    private fun createAssetExportDocument(vehicle: Vehicle) {
        pendingAssetExportVehicleId = vehicle.id
        createDocument(
            REQUEST_EXPORT_ASSET_JSON,
            "application/json",
            "fuel-math-${fileSlug(vehicle.name)}-asset.json",
        )
    }

    private fun openRestoreDocument() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_RESTORE_JSON)
    }

    private fun openAssetImportDocument() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_IMPORT_ASSET_JSON)
    }

    @Deprecated("Deprecated by Android; retained here to avoid adding Activity Result dependencies.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, resultData: Intent?) {
        super.onActivityResult(requestCode, resultCode, resultData)
        if (resultCode != Activity.RESULT_OK) return
        val uri = resultData?.data ?: return

        when (requestCode) {
            REQUEST_BACKUP_JSON -> writeDocument(uri, repository.encodeBackup(data), "Backup saved.")
            REQUEST_RESTORE_JSON -> restoreDocument(uri)
            REQUEST_EXPORT_ASSET_JSON -> exportAssetDocument(uri)
            REQUEST_IMPORT_ASSET_JSON -> importAssetDocument(uri)
        }
    }

    private fun writeDocument(uri: Uri, content: String, successMessage: String) {
        try {
            val bytes = content.toByteArray(Charsets.UTF_8)
            val output = contentResolver.openOutputStream(uri)
                ?: throw IOException("Could not open document for writing.")
            output.use { it.write(bytes) }
            showToast(successMessage)
        } catch (error: IOException) {
            showError("Unable to write the selected document.", error)
        } catch (error: SecurityException) {
            showError("Android denied write access to the selected document.", error)
        }
    }

    private fun restoreDocument(uri: Uri) {
        try {
            val input = contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open document for reading.")
            val json = input.use { String(it.readBytes(), Charsets.UTF_8) }
            val restoredData = repository.decodeBackup(json)
            confirmRestore(restoredData)
        } catch (error: IOException) {
            showError("Unable to read the selected backup.", error)
        } catch (error: RuntimeException) {
            showError("The selected backup is invalid and was not restored.", error)
        } catch (error: SecurityException) {
            showError("Android denied read access to the selected backup.", error)
        }
    }

    private fun exportAssetDocument(uri: Uri) {
        val vehicleId = pendingAssetExportVehicleId
        pendingAssetExportVehicleId = null
        val vehicle = data.vehicles.firstOrNull { it.id == vehicleId }
        if (vehicle == null) {
            showError("Unable to export asset because it no longer exists.")
            return
        }
        writeDocument(uri, repository.encodeBackup(assetTransferData(vehicle.id)), "Asset exported.")
    }

    private fun importAssetDocument(uri: Uri) {
        try {
            val input = contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open document for reading.")
            val json = input.use { String(it.readBytes(), Charsets.UTF_8) }
            val importedData = repository.decodeBackup(json)
            confirmImportAsset(importedData)
        } catch (error: IOException) {
            showError("Unable to read the selected asset import.", error)
        } catch (error: RuntimeException) {
            showError("The selected asset import is invalid and was not imported.", error)
        } catch (error: SecurityException) {
            showError("Android denied read access to the selected asset import.", error)
        }
    }

    private fun assetTransferData(vehicleId: String): FuelMathData {
        val vehicle = data.vehicles.firstOrNull { it.id == vehicleId }
            ?: throw IllegalArgumentException("Asset does not exist: $vehicleId")
        val maintenanceItems = data.maintenanceItems.filter { it.vehicleId == vehicleId }
        val categoryIds = maintenanceItems.map { it.categoryId }.toSet()
        return FuelMathData(
            vehicles = listOf(vehicle),
            fuelEntries = data.fuelEntries.filter { it.vehicleId == vehicleId },
            meterLogs = data.meterLogs.filter { it.vehicleId == vehicleId },
            maintenanceCategories = data.maintenanceCategories.filter { it.id in categoryIds },
            maintenanceItems = maintenanceItems,
            maintenanceServiceLogs = data.maintenanceServiceLogs.filter { it.vehicleId == vehicleId },
            settings = AppSettings(),
        )
    }

    private fun mergeImportedAsset(currentData: FuelMathData, importedData: FuelMathData): FuelMathData {
        require(importedData.vehicles.size == 1) { "Asset import files must contain exactly one asset." }
        val importedVehicle = importedData.vehicles.single()
        val importedVehicleId = importedVehicle.id
        val importedCategoryIds = importedData.maintenanceCategories.map { it.id }.toSet()

        return currentData.copy(
            vehicles = currentData.vehicles.filterNot { it.id == importedVehicleId } + importedVehicle,
            fuelEntries = currentData.fuelEntries.filterNot { it.vehicleId == importedVehicleId } + importedData.fuelEntries,
            meterLogs = currentData.meterLogs.filterNot { it.vehicleId == importedVehicleId } + importedData.meterLogs,
            maintenanceCategories = currentData.maintenanceCategories
                .filterNot { it.id in importedCategoryIds } + importedData.maintenanceCategories,
            maintenanceItems = currentData.maintenanceItems
                .filterNot { it.vehicleId == importedVehicleId } + importedData.maintenanceItems,
            maintenanceServiceLogs = currentData.maintenanceServiceLogs
                .filterNot { it.vehicleId == importedVehicleId } + importedData.maintenanceServiceLogs,
        )
    }

    private fun createScreenRoot(toolbarTitle: String, onBack: (() -> Unit)? = null): LinearLayout {
        currentBackAction = onBack
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.app_background))
        }
        ViewCompat.setOnApplyWindowInsetsListener(shell) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, systemBars.top, 0, 0)
            insets
        }
        val toolbar = MaterialToolbar(this).apply {
            title = toolbarTitle
            setTitleTextColor(color(R.color.text_primary))
            setBackgroundColor(color(R.color.app_background))
            if (onBack != null) {
                setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
                setNavigationIconTint(color(R.color.text_primary))
                setNavigationOnClickListener { onBack() }
                navigationContentDescription = "Back"
            }
        }
        shell.addView(
            toolbar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                64.dp(),
            ),
        )

        val scrollView = ScrollView(this).apply {
            isFillViewport = false
            setBackgroundColor(color(R.color.app_background))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp(), 8.dp(), 20.dp(), 28.dp())
        }
        scrollView.addView(
            root,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        shell.addView(
            scrollView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )
        setContentView(shell)
        ViewCompat.requestApplyInsets(shell)
        return root
    }

    private fun buildCard(clickable: Boolean = false): MaterialCardView =
        MaterialCardView(this).apply {
            radius = 8.dp().toFloat()
            cardElevation = 0f
            strokeWidth = 1.dp()
            strokeColor = color(R.color.chart_grid)
            useCompatPadding = false
            setCardBackgroundColor(color(R.color.surface_card))
            isClickable = clickable
            isFocusable = clickable
            rippleColor = ColorStateList.valueOf(color(R.color.fuel_primary_light))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = 14.dp()
            }
        }

    private fun cardContent(compact: Boolean = false): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (compact) {
                setPadding(14.dp(), 10.dp(), 12.dp(), 10.dp())
            } else {
                setPadding(18.dp(), 16.dp(), 18.dp(), 18.dp())
            }
        }

    private fun LinearLayout.addSectionHeader(value: String): TextView =
        addText(
            value = value,
            sizeSp = 15f,
            style = Typeface.BOLD,
            colorRes = R.color.text_secondary,
            bottomMarginDp = 10,
            topMarginDp = 8,
        )

    private fun LinearLayout.addText(
        value: String,
        sizeSp: Float = 14f,
        style: Int = Typeface.NORMAL,
        colorRes: Int = R.color.text_primary,
        bottomMarginDp: Int = 4,
        topMarginDp: Int = 0,
    ): TextView {
        val view = TextView(this@MainActivity).apply {
            text = value
            textSize = sizeSp
            typeface = Typeface.DEFAULT_BOLD.takeIf { style == Typeface.BOLD } ?: Typeface.DEFAULT
            setTextColor(color(colorRes))
            includeFontPadding = true
            letterSpacing = 0f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = topMarginDp.dp()
                bottomMargin = bottomMarginDp.dp()
            }
        }
        addView(view)
        return view
    }

    private fun LinearLayout.addActions(vararg actions: Pair<String, () -> Unit>) {
        val scroll = HorizontalScrollView(this@MainActivity).apply {
            isHorizontalScrollBarEnabled = false
        }
        val row = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        actions.forEach { (label, action) ->
            row.addView(
                MaterialButton(this@MainActivity).apply {
                    text = label
                    isAllCaps = false
                    cornerRadius = 8.dp()
                    insetTop = 0
                    insetBottom = 0
                    minWidth = 0
                    minimumWidth = 0
                    setOnClickListener { action() }
                    minHeight = 40.dp()
                    applyActionTone(label)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        rightMargin = 8.dp()
                        topMargin = 6.dp()
                        bottomMargin = 8.dp()
                    }
                },
            )
        }
        scroll.addView(row)
        addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    private fun dialogForm(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(2.dp(), 8.dp(), 2.dp(), 2.dp())
        }

    private fun scrollDialogView(content: View): View =
        ScrollView(this).apply {
            addView(content)
            setPadding(16.dp(), 0, 16.dp(), 0)
        }

    private fun labeledView(label: String, child: View): View {
        if (child is EditText) {
            return TextInputLayout(this).apply {
                hint = label
                boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
                setBoxCornerRadii(8.dp().toFloat(), 8.dp().toFloat(), 8.dp().toFloat(), 8.dp().toFloat())
                boxStrokeColor = themeColor(com.google.android.material.R.attr.colorOutline, R.color.chart_axis)
                setBoxBackgroundColor(color(R.color.surface_card))
                addView(
                    child,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = 12.dp()
                }
            }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val labelView = TextView(this@MainActivity).apply {
                text = label
                textSize = 13f
                setTextColor(color(R.color.text_secondary))
            }
            addView(labelView)
            addView(child)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = 12.dp()
            }
        }
    }

    private fun createInput(hint: String, inputType: Int): TextInputEditText =
        TextInputEditText(this).apply {
            this.hint = hint
            this.inputType = inputType
            setSingleLine(inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0)
            setTextColor(color(R.color.text_primary))
            setHintTextColor(color(R.color.text_secondary))
            imeOptions = EditorInfo.IME_ACTION_NEXT
        }

    private fun installSuggestionDropdown(
        input: TextInputEditText,
        suggestions: () -> List<String>,
        onSuggestionsChanged: (List<String>) -> Unit,
        onRemoveSuggestion: (String, (List<String>) -> Unit) -> Unit,
    ) {
        fun showDropdown() {
            val currentSuggestions = suggestions()
            if (currentSuggestions.isEmpty()) return

            val popup = ListPopupWindow(this).apply {
                anchorView = input
                width = input.width.takeIf { it > 0 } ?: 280.dp()
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                setAdapter(
                    ArrayAdapter(
                        this@MainActivity,
                        android.R.layout.simple_list_item_1,
                        currentSuggestions,
                    ),
                )
                setOnItemClickListener { _, _, position, _ ->
                    input.setText(currentSuggestions[position])
                    input.setSelection(input.text?.length ?: 0)
                    dismiss()
                }
            }
            popup.show()
            popup.listView?.setOnItemLongClickListener { _, _, position, _ ->
                val suggestion = currentSuggestions[position]
                popup.dismiss()
                onRemoveSuggestion(suggestion, onSuggestionsChanged)
                true
            }
        }

        input.setOnClickListener { showDropdown() }
        input.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) showDropdown()
        }
    }

    private fun installStationSuggestionDropdown(
        input: TextInputEditText,
        vehicleId: String,
        suggestions: () -> List<String>,
        onSuggestionsChanged: (List<String>) -> Unit,
    ) {
        installSuggestionDropdown(
            input = input,
            suggestions = suggestions,
            onSuggestionsChanged = onSuggestionsChanged,
            onRemoveSuggestion = { suggestion, onRemoved ->
                confirmRemoveStationSuggestion(vehicleId, suggestion, onRemoved)
            },
        )
    }

    private fun confirmRemoveStationSuggestion(
        vehicleId: String,
        station: String,
        onRemoved: (List<String>) -> Unit,
    ) {
        val vehicle = data.vehicles.firstOrNull { it.id == vehicleId } ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove Station")
            .setMessage("Remove \"$station\" from ${vehicle.name}'s dropdown? Existing log history will not be changed.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                val updatedSuggestions = normalizedStationSuggestions(
                    vehicle.stationSuggestions.filterNot { it.equals(station, ignoreCase = true) },
                )
                val updated = data.copy(
                    vehicles = data.vehicles.map {
                        if (it.id == vehicleId) {
                            it.copy(stationSuggestions = updatedSuggestions, updatedAt = LocalDateTime.now())
                        } else {
                            it
                        }
                    },
                )
                if (persistData(updated, "Station removed from dropdown.")) {
                    onRemoved(updatedSuggestions)
                }
            }
            .show()
    }

    private fun confirmRemoveMaintenanceNoteSuggestion(
        vehicleId: String,
        note: String,
        onRemoved: (List<String>) -> Unit,
    ) {
        val vehicle = data.vehicles.firstOrNull { it.id == vehicleId } ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove Note")
            .setMessage("Remove \"$note\" from ${vehicle.name}'s maintenance note dropdown? Existing log history will not be changed.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                val updatedSuggestions = normalizedMaintenanceNoteSuggestions(
                    vehicle.maintenanceNoteSuggestions.filterNot { it.equals(note, ignoreCase = true) },
                )
                val updated = data.copy(
                    vehicles = data.vehicles.map {
                        if (it.id == vehicleId) {
                            it.copy(maintenanceNoteSuggestions = updatedSuggestions, updatedAt = LocalDateTime.now())
                        } else {
                            it
                        }
                    },
                )
                if (persistData(updated, "Maintenance note removed from dropdown.")) {
                    onRemoved(updatedSuggestions)
                }
            }
            .show()
    }

    private fun createSpinner(labels: List<String>, selectedIndex: Int = 0): Spinner {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        return Spinner(this).apply {
            this.adapter = adapter
            if (labels.isNotEmpty()) setSelection(selectedIndex.coerceIn(0, labels.lastIndex))
        }
    }

    private fun setSpinnerItems(spinner: Spinner, labels: List<String>, selectedIndex: Int = 0) {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.adapter = adapter
        if (labels.isNotEmpty()) spinner.setSelection(selectedIndex.coerceIn(0, labels.lastIndex))
    }

    private fun <T> createChoiceControl(options: List<Pair<String, T>>, selectedIndex: Int = 0): ChoiceControl<T> {
        require(options.isNotEmpty()) { "Choice controls require at least one option." }
        var selected = options[selectedIndex.coerceIn(0, options.lastIndex)].second
        val valuesById = mutableMapOf<Int, T>()
        val group = MaterialButtonToggleGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        fun applyChoiceStyles() {
            valuesById.keys.forEach { id ->
                val button = group.findViewById<MaterialButton>(id) ?: return@forEach
                val selectedColor = color(R.color.fuel_primary_light)
                val unselectedColor = color(R.color.surface_card)
                button.backgroundTintList = ColorStateList.valueOf(if (button.isChecked) selectedColor else unselectedColor)
                button.setTextColor(if (button.isChecked) color(R.color.fuel_primary_dark) else color(R.color.text_primary))
                button.strokeColor = ColorStateList.valueOf(color(R.color.chart_grid))
                button.strokeWidth = 1.dp()
            }
        }

        options.forEachIndexed { index, (label, value) ->
            val buttonId = View.generateViewId()
            valuesById[buttonId] = value
            group.addView(
                MaterialButton(this).apply {
                    id = buttonId
                    text = label
                    isAllCaps = false
                    isCheckable = true
                    cornerRadius = 8.dp()
                    insetTop = 0
                    insetBottom = 0
                    minWidth = 0
                    minimumWidth = 0
                    minHeight = 48.dp()
                    layoutParams = LinearLayout.LayoutParams(0, 48.dp(), 1f).apply {
                        if (index > 0) leftMargin = 8.dp()
                    }
                },
            )
            if (index == selectedIndex.coerceIn(0, options.lastIndex)) group.check(buttonId)
        }

        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                selected = valuesById.getValue(checkedId)
                applyChoiceStyles()
            }
        }
        applyChoiceStyles()

        return ChoiceControl(group) { selected }
    }

    private fun parseDateTime(dateInput: EditText, timeInput: EditText): LocalDateTime? {
        return try {
            val date = LocalDate.parse(dateInput.text.toString().trim(), inputDateFormatter)
            val time = LocalTime.parse(timeInput.text.toString().trim(), parseTimeFormatter)
            LocalDateTime.of(date, time)
        } catch (error: RuntimeException) {
            showToast("Enter a valid date and time.")
            null
        }
    }

    private fun parsePositiveDouble(input: EditText, label: String): Double? {
        val value = parseDouble(input, label) ?: return null
        if (value <= 0.0) {
            showToast("$label must be greater than 0.")
            return null
        }
        return value
    }

    private fun parseNonNegativeDouble(input: EditText, label: String): Double? {
        val value = parseDouble(input, label) ?: return null
        if (value < 0.0) {
            showToast("$label cannot be negative.")
            return null
        }
        return value
    }

    private fun parseOptionalPositiveDouble(input: EditText, label: String): OptionalValue<Double>? {
        if (input.text.toString().trim().isBlank()) return OptionalValue(null)
        return parsePositiveDouble(input, label)?.let(::OptionalValue)
    }

    private fun parseOptionalNonNegativeDouble(input: EditText, label: String): OptionalValue<Double>? {
        if (input.text.toString().trim().isBlank()) return OptionalValue(null)
        return parseNonNegativeDouble(input, label)?.let(::OptionalValue)
    }

    private fun parseOptionalPositiveInt(input: EditText, label: String): OptionalValue<Int>? {
        val raw = input.text.toString().trim()
        if (raw.isBlank()) return OptionalValue(null)
        val value = raw.toIntOrNull()
        if (value == null || value <= 0) {
            showToast("$label must be a whole number greater than 0.")
            return null
        }
        return OptionalValue(value)
    }

    private fun parseOptionalYear(input: EditText): OptionalValue<Int>? {
        val raw = input.text.toString().trim()
        if (raw.isBlank()) return OptionalValue(null)
        val value = raw.toIntOrNull()
        if (value == null || value < 1886) {
            showToast("Year must be 1886 or later.")
            return null
        }
        return OptionalValue(value)
    }

    private fun parseOptionalDate(input: EditText, label: String): OptionalValue<LocalDate>? {
        val raw = input.text.toString().trim()
        if (raw.isBlank()) return OptionalValue(null)
        return try {
            OptionalValue(LocalDate.parse(raw, inputDateFormatter))
        } catch (error: RuntimeException) {
            showToast("$label must use YYYY-MM-DD.")
            null
        }
    }

    private fun parseThresholdPercent(input: EditText): Int? {
        val value = input.text.toString().trim().toIntOrNull()
        if (value == null || value !in 0..100) {
            showToast("Due soon threshold must be between 0 and 100.")
            return null
        }
        return value
    }

    private fun parseDouble(input: EditText, label: String): Double? {
        val value = input.text.toString().trim().toDoubleOrNull()
        if (value == null || !value.isFinite()) {
            showToast("$label must be a valid number.")
            return null
        }
        return value
    }

    private fun decimalInputType(): Int =
        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL

    private fun List<Vehicle>.updateVehicleMileage(vehicleId: String, odometer: Double?): List<Vehicle> =
        map { vehicle ->
            if (vehicle.id == vehicleId && odometer != null) {
                vehicle.copy(currentMileage = max(vehicle.currentMileage, odometer), updatedAt = LocalDateTime.now())
            } else {
                vehicle
            }
        }

    private fun List<Vehicle>.updateVehicleHours(vehicleId: String, hours: Double?): List<Vehicle> =
        map { vehicle ->
            if (vehicle.id == vehicleId && hours != null) {
                val current = vehicle.currentHours ?: 0.0
                vehicle.copy(currentHours = max(current, hours), updatedAt = LocalDateTime.now())
            } else {
                vehicle
            }
        }

    private fun List<Vehicle>.rememberStationSuggestion(vehicleId: String, station: String): List<Vehicle> =
        map { vehicle ->
            if (vehicle.id == vehicleId && station.isNotBlank()) {
                vehicle.copy(
                    stationSuggestions = normalizedStationSuggestions(vehicle.stationSuggestions + station),
                    updatedAt = LocalDateTime.now(),
                )
            } else {
                vehicle
            }
        }

    private fun List<Vehicle>.rememberMaintenanceNoteSuggestion(vehicleId: String, note: String): List<Vehicle> =
        map { vehicle ->
            if (vehicle.id == vehicleId && note.isNotBlank()) {
                vehicle.copy(
                    maintenanceNoteSuggestions = normalizedMaintenanceNoteSuggestions(vehicle.maintenanceNoteSuggestions + note),
                    updatedAt = LocalDateTime.now(),
                )
            } else {
                vehicle
            }
        }

    private fun normalizedStationSuggestions(stations: List<String>): List<String> {
        val byName = linkedMapOf<String, String>()
        stations.forEach { station ->
            val trimmed = station.trim()
            if (trimmed.isNotBlank()) byName.putIfAbsent(trimmed.lowercase(Locale.US), trimmed)
        }
        return byName.values.toList()
    }

    private fun normalizedMaintenanceNoteSuggestions(notes: List<String>): List<String> {
        val byValue = linkedMapOf<String, String>()
        notes.forEach { note ->
            val trimmed = note.trim()
            if (trimmed.isNotBlank()) byValue.putIfAbsent(trimmed.lowercase(Locale.US), trimmed)
        }
        return byValue.values.toList()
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

    private fun vehicleDetailActions(vehicle: Vehicle): Array<Pair<String, () -> Unit>> =
        buildList {
            if (AssetRules.usesFuelLogs(vehicle)) add("Add Fuel" to { showAddFuelEntryDialog(vehicle, EnergyEntryType.FUEL) })
            if (AssetRules.usesChargingLogs(vehicle)) add("Add Charging" to { showAddFuelEntryDialog(vehicle, EnergyEntryType.CHARGING) })
            if (AssetRules.supportsMileage(vehicle) || AssetRules.supportsHours(vehicle)) add("Update Meter" to { showMeterUpdateDialog(vehicle) })
            add("Add Item" to { showMaintenanceItemDialog(vehicle) })
            add("Log Service" to { showLogServiceDialog(vehicle) })
            add("Edit Asset" to { showAssetDialog(vehicle) })
            add("Settings" to { showSettingsDialog() })
        }.toTypedArray()

    private fun vehicleCardActions(vehicle: Vehicle): Array<Pair<String, () -> Unit>> =
        buildList {
            add("Open" to { renderVehicleDetail(vehicle.id) })
            if (AssetRules.usesFuelLogs(vehicle)) add("Add Fuel" to { showAddFuelEntryDialog(vehicle, EnergyEntryType.FUEL) })
            if (AssetRules.usesChargingLogs(vehicle)) add("Add Charging" to { showAddFuelEntryDialog(vehicle, EnergyEntryType.CHARGING) })
            if (AssetRules.supportsMileage(vehicle) || AssetRules.supportsHours(vehicle)) add("Update Meter" to { showMeterUpdateDialog(vehicle) })
            add("Log Service" to { showLogServiceDialog(vehicle) })
            add("Archive" to { confirmArchiveVehicle(vehicle) })
            add("Export" to { createAssetExportDocument(vehicle) })
        }.toTypedArray()

    private fun entryCountSummary(summary: VehicleSummary): String =
        when {
            AssetRules.usesFuelLogs(summary.vehicle) && AssetRules.usesChargingLogs(summary.vehicle) ->
                "Fuel entries: ${summary.fuelEntryCount}   Charging entries: ${summary.chargingEntryCount}"
            AssetRules.usesChargingLogs(summary.vehicle) -> "Charging entries: ${summary.chargingEntryCount}"
            AssetRules.usesFuelLogs(summary.vehicle) -> "Fuel entries: ${summary.fuelEntryCount}"
            else -> "Energy entries: 0"
        }

    private fun formatMaintenanceSummary(summary: VehicleSummary): String =
        buildString {
            append("Maintenance: ${summary.overdueCount} overdue, ${summary.dueSoonCount} due soon")
            if (summary.unknownCount > 0) append(", ${summary.unknownCount} needs baseline")
        }

    private fun energyCostTitle(vehicle: Vehicle): String =
        when {
            AssetRules.usesFuelLogs(vehicle) && AssetRules.usesChargingLogs(vehicle) -> "Energy Cost"
            AssetRules.usesChargingLogs(vehicle) -> "Charging Cost"
            AssetRules.usesFuelLogs(vehicle) -> "Fuel Cost"
            else -> "Operating Cost"
        }

    private fun entryAmountLabel(entryType: EnergyEntryType): String =
        if (entryType == EnergyEntryType.CHARGING) "Energy added" else "Fuel amount"

    private fun usesGasolineGrades(vehicle: Vehicle, entryType: EnergyEntryType): Boolean =
        entryType == EnergyEntryType.FUEL &&
            vehicle.fuelType in setOf(
                FuelType.GASOLINE,
                FuelType.HYBRID_GASOLINE,
                FuelType.PLUG_IN_HYBRID_GASOLINE,
            )

    private fun fullEntryText(entry: FuelEntry): String =
        when (entry.entryType) {
            EnergyEntryType.CHARGING -> if (entry.isFullTank) "Full charge" else "Partial charge"
            EnergyEntryType.FUEL -> if (entry.isFullTank) "Full tank" else "Partial fill"
        }

    private fun fileSlug(value: String): String =
        value.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "asset" }

    private fun formatRecommendation(state: MaintenanceItemState?): String =
        state?.let {
            if (it.status == MaintenanceStatus.UNKNOWN) {
                "Enter baseline for ${it.item.name}"
            } else {
                "${it.item.name} (${it.status.displayLabel})"
            }
        } ?: "--"

    private fun formatInterval(vehicle: Vehicle, item: MaintenanceItem): String {
        val mileage = item.intervalMiles?.takeIf { AssetRules.supportsMileage(vehicle) }?.let { "${formatDistance(vehicle, it)} interval" }
        val hours = item.intervalHours?.takeIf { AssetRules.supportsHours(vehicle) }?.let { "${formatHours(it)} interval" }
        val days = item.intervalTimeDays?.let { "$it day interval" }
        return listOfNotNull(mileage, hours, days).joinToString(" / ").ifBlank { "No interval set" }
    }

    private fun formatTirePsiReminder(vehicle: Vehicle): String {
        val front = vehicle.recommendedFrontTirePsi?.let { formatNumber(it, 1) } ?: "--"
        val rear = vehicle.recommendedRearTirePsi?.let { formatNumber(it, 1) } ?: "--"
        return "Tire recommended PSI: front $front | rear $rear"
    }

    private fun showsTirePsi(vehicle: Vehicle): Boolean =
        vehicle.assetCategory == AssetCategory.VEHICLE && vehicle.assetType != AssetType.TRAILER

    private fun formatLastService(vehicle: Vehicle, state: MaintenanceItemState): String {
        val log = state.lastServiceLog ?: return "No maintenance logs, please record last maintenance"
        val mileage = if (AssetRules.supportsMileage(vehicle)) formatDistance(vehicle, log.odometer) else null
        val hours = if (AssetRules.supportsHours(vehicle)) formatHours(log.hours) else null
        val date = log.dateTime.toLocalDate().format(dateFormatter)
        val cost = currencyFormatter.format(log.cost)
        return "Last service: ${listOfNotNull(mileage, hours, date, cost).joinToString("   ")}"
    }

    private fun MaintenanceTemplateDefinition.toMaintenanceItem(vehicleId: String): MaintenanceItem =
        MaintenanceItem(
            id = UUID.randomUUID().toString(),
            vehicleId = vehicleId,
            categoryId = categoryId,
            name = name,
            intervalMiles = intervalMiles,
            intervalHours = intervalHours,
            intervalTimeDays = intervalTimeDays,
            importance = importance,
        )

    private fun formatNextDue(vehicle: Vehicle, state: MaintenanceItemState): String {
        if (state.status == MaintenanceStatus.UNKNOWN) {
            return "Needs baseline: log the last known service before due status can be calculated"
        }
        val mileage = state.nextDueMileage?.let { "at ${formatDistance(vehicle, it)}" }
        val hours = state.nextDueHours?.let { "at ${formatHours(it)}" }
        val date = state.nextDueDate?.let { "by ${it.format(dateFormatter)}" }
        val remaining = listOfNotNull(
            state.milesRemaining?.let { "${formatNumber(it, 1)} ${FuelCalculator.distanceUnitLabel(vehicle)} remaining" },
            state.hoursRemaining?.let { "${formatNumber(it, 1)} hours remaining" },
            state.daysRemaining?.let { "$it days remaining" },
        ).joinToString("   ")
        val due = listOfNotNull(mileage, hours, date).joinToString(" or ")
        return when {
            due.isBlank() -> "Next due: no interval set"
            remaining.isBlank() -> "Next due: $due"
            else -> "Next due: $due   $remaining"
        }
    }

    private fun formatEfficiency(vehicle: Vehicle, value: Double?): String =
        value?.let { "${formatNumber(it, 2)} ${FuelCalculator.efficiencyUnitLabel(vehicle)}" } ?: "--"

    private fun formatMeterLogSource(source: MeterLogSource): String =
        source.storageValue.split('_').joinToString(" ") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        }

    private fun formatDistance(vehicle: Vehicle, value: Double?): String =
        value?.let { "${formatNumber(it, 1)} ${FuelCalculator.distanceUnitLabel(vehicle)}" } ?: "--"

    private fun formatHours(value: Double?): String =
        value?.let { "${formatNumber(it, 1)} ${FuelCalculator.hourUnitLabel()}" } ?: "--"

    private fun formatCurrencyPerDistance(value: Double?): String =
        value?.let { currencyFormatter.format(it) } ?: "--"

    private fun formatDistanceAgnostic(value: Double?): String =
        value?.let { formatNumber(it, 1) } ?: "--"

    private fun chartPrimarySummary(unitLabel: String, points: List<ChartPoint>): String {
        val value = points.lastOrNull()?.value ?: return "No data yet"
        return if (unitLabel.equals("USD", ignoreCase = true)) {
            currencyFormatter.format(value)
        } else {
            "${formatNumber(value, if (value >= 100.0) 0 else 1)} $unitLabel".trim()
        }
    }

    private fun chartSecondarySummary(title: String, unitLabel: String, points: List<ChartPoint>): String {
        if (points.isEmpty()) return "No recorded points yet"
        if (points.size == 1) {
            return when {
                title.contains("Maintenance", ignoreCase = true) -> "1 service entry"
                title.contains("Efficiency", ignoreCase = true) -> "1 recorded interval"
                else -> "1 recorded point"
            }
        }

        val delta = points.last().value - points.first().value
        val countSummary = when {
            title.contains("Fuel", ignoreCase = true) || title.contains("Charging", ignoreCase = true) || title.contains("Total Cost", ignoreCase = true) ->
                "${points.size} logged updates"
            title.contains("Maintenance", ignoreCase = true) -> "${points.size} service entries"
            else -> "${points.size} plotted points"
        }
        val deltaSummary = if (unitLabel.equals("USD", ignoreCase = true)) {
            "${if (delta >= 0) "+" else "-"}${currencyFormatter.format(kotlin.math.abs(delta))} since first entry"
        } else {
            "${if (delta >= 0) "+" else "-"}${formatNumber(kotlin.math.abs(delta), 1)} $unitLabel since first entry"
        }
        return "$countSummary   $deltaSummary"
    }

    private fun formatNumber(value: Double, decimals: Int): String =
        "%.${decimals}f".format(Locale.US, value)

    private fun formatPlainNumber(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATIONS) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            MaintenanceReminderScheduler.sync(this, data)
            showToast("Maintenance reminders enabled.")
        } else {
            showToast("Notification permission was denied. In-app maintenance alerts remain available.")
        }
    }

    private fun notificationStatusText(): String =
        when {
            !data.settings.maintenanceRemindersEnabled -> "Off"
            MaintenanceReminderScheduler.notificationsAllowed(this) -> "On"
            else -> "Permission needed"
        }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun showError(message: String, error: Throwable? = null) {
        val detail = error?.message?.takeIf { it.isNotBlank() }
        MaterialAlertDialogBuilder(this)
            .setTitle("Action Failed")
            .setMessage(if (detail == null) message else "$message\n\nDetail: $detail")
            .setPositiveButton("OK", null)
            .show()
    }

    private data class ChoiceControl<T>(
        val view: View,
        val selected: () -> T,
    )

    private data class OptionalValue<T>(
        val value: T?,
    )

    private fun MaterialButton.applyActionTone(label: String) {
        val normalized = label.lowercase(Locale.US)
        when {
            normalized.contains("delete") -> {
                backgroundTintList = ColorStateList.valueOf(color(R.color.action_delete_bg))
                setTextColor(color(R.color.action_delete_fg))
            }
            normalized.contains("archive") -> {
                backgroundTintList = ColorStateList.valueOf(color(R.color.action_archive_bg))
                setTextColor(color(R.color.action_archive_fg))
            }
            normalized.startsWith("add") || normalized.startsWith("log") || normalized.startsWith("update meter") || normalized.startsWith("restore") -> {
                backgroundTintList = ColorStateList.valueOf(color(R.color.fuel_primary_light))
                setTextColor(color(R.color.fuel_primary_dark))
            }
            else -> {
                backgroundTintList = ColorStateList.valueOf(color(R.color.action_standard_bg))
                setTextColor(color(R.color.action_standard_fg))
            }
        }
    }

    private fun color(resId: Int): Int =
        when (resId) {
            R.color.app_background -> themeColor(com.google.android.material.R.attr.colorSurface, resId)
            R.color.surface_card -> themeColor(com.google.android.material.R.attr.colorSurfaceContainer, resId)
            R.color.surface_card_high -> themeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh, resId)
            R.color.text_primary -> themeColor(com.google.android.material.R.attr.colorOnSurface, resId)
            R.color.text_secondary -> themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, resId)
            R.color.fuel_primary -> themeColor(androidx.appcompat.R.attr.colorPrimary, resId)
            R.color.fuel_primary_dark -> themeColor(com.google.android.material.R.attr.colorOnPrimaryContainer, resId)
            R.color.fuel_primary_light -> themeColor(com.google.android.material.R.attr.colorPrimaryContainer, resId)
            R.color.fuel_secondary -> themeColor(com.google.android.material.R.attr.colorSecondary, resId)
            R.color.fuel_secondary_dark -> themeColor(com.google.android.material.R.attr.colorOnSecondaryContainer, resId)
            R.color.fuel_secondary_light -> themeColor(com.google.android.material.R.attr.colorSecondaryContainer, resId)
            R.color.action_standard_bg,
            R.color.action_standard_fg,
            R.color.action_archive_bg,
            R.color.action_archive_fg,
            R.color.action_delete_bg,
            R.color.action_delete_fg,
            -> ContextCompat.getColor(this, resId)
            R.color.chart_grid -> themeColor(com.google.android.material.R.attr.colorOutlineVariant, resId)
            R.color.chart_axis -> themeColor(com.google.android.material.R.attr.colorOutline, resId)
            else -> ContextCompat.getColor(this, resId)
        }

    private fun themeColor(attr: Int, fallbackResId: Int): Int =
        MaterialColors.getColor(this, attr, ContextCompat.getColor(this, fallbackResId))

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_BACKUP_JSON = 1002
        private const val REQUEST_RESTORE_JSON = 1003
        private const val REQUEST_NOTIFICATIONS = 1004
        private const val REQUEST_EXPORT_ASSET_JSON = 1005
        private const val REQUEST_IMPORT_ASSET_JSON = 1006
    }
}
