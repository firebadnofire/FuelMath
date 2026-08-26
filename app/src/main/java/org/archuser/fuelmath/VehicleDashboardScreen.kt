package org.archuser.fuelmath

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDashboardScreen(
    state: VehicleDashboardUiState,
    initialDestination: VehicleDashboardDestination = VehicleDashboardDestination.OVERVIEW,
    initialFocusedMaintenanceItemId: String? = null,
    onBack: () -> Unit,
    onAddFuel: (() -> Unit)?,
    onAddCharging: (() -> Unit)?,
    onUpdateMeter: (() -> Unit)?,
    onAddItem: () -> Unit,
    onLogService: (MaintenanceItem) -> Unit,
    onEditItem: (MaintenanceItem) -> Unit,
    onDisableItem: (MaintenanceItem) -> Unit,
    onEnableItem: (MaintenanceItem) -> Unit,
    onEditFuelEntry: (FuelEntry) -> Unit,
    onDeleteFuelEntry: (FuelEntry) -> Unit,
    onEditServiceLog: (MaintenanceServiceLog) -> Unit,
    onDeleteServiceLog: (MaintenanceServiceLog) -> Unit,
    onEditMeterLog: (MeterLog) -> Unit,
    onDeleteMeterLog: (MeterLog) -> Unit,
    onEditAsset: () -> Unit,
    onSettings: () -> Unit,
) {
    var destination by rememberSaveable(state.vehicle.id) { mutableStateOf(initialDestination) }
    var focusedItemId by rememberSaveable(state.vehicle.id) { mutableStateOf(initialFocusedMaintenanceItemId) }
    val overviewListState = rememberLazyListState()
    val maintenanceListState = rememberLazyListState()
    val logsListState = rememberLazyListState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(state.vehicle.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (state.descriptor.isNotBlank()) {
                            Text(
                                state.descriptor,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    VehicleOverflowMenu(
                        onAddFuel = onAddFuel,
                        onAddCharging = onAddCharging,
                        onUpdateMeter = onUpdateMeter,
                        onAddItem = onAddItem,
                        onEditAsset = onEditAsset,
                        onSettings = onSettings,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            ScrollableTabRow(
                selectedTabIndex = destination.ordinal,
                edgePadding = 12.dp,
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                VehicleDashboardDestination.entries.forEach { tab ->
                    Tab(
                        selected = destination == tab,
                        onClick = { destination = tab },
                        text = { Text(tab.label) },
                    )
                }
            }

            when (destination) {
                VehicleDashboardDestination.OVERVIEW -> OverviewDestination(
                    state = state,
                    listState = overviewListState,
                    onAddFuel = onAddFuel,
                    onAddCharging = onAddCharging,
                    onUpdateMeter = onUpdateMeter,
                    onAddItem = onAddItem,
                    onLogService = onLogService,
                    onOpenMaintenance = { itemId ->
                        focusedItemId = itemId
                        destination = VehicleDashboardDestination.MAINTENANCE
                    },
                    onOpenLogs = { destination = VehicleDashboardDestination.LOGS },
                )
                VehicleDashboardDestination.MAINTENANCE -> MaintenanceDestination(
                    state = state,
                    listState = maintenanceListState,
                    focusedItemId = focusedItemId,
                    onFocusConsumed = { focusedItemId = null },
                    onLogService = onLogService,
                    onEditItem = onEditItem,
                    onDisableItem = onDisableItem,
                    onEnableItem = onEnableItem,
                    onAddItem = onAddItem,
                    onViewServiceHistory = { destination = VehicleDashboardDestination.LOGS },
                )
                VehicleDashboardDestination.LOGS -> LogsDestination(
                    state = state,
                    listState = logsListState,
                    onAddFuel = onAddFuel,
                    onAddCharging = onAddCharging,
                    onUpdateMeter = onUpdateMeter,
                    onEditFuelEntry = onEditFuelEntry,
                    onDeleteFuelEntry = onDeleteFuelEntry,
                    onEditServiceLog = onEditServiceLog,
                    onDeleteServiceLog = onDeleteServiceLog,
                    onEditMeterLog = onEditMeterLog,
                    onDeleteMeterLog = onDeleteMeterLog,
                )
            }
        }
    }
}

@Composable
private fun VehicleOverflowMenu(
    onAddFuel: (() -> Unit)?,
    onAddCharging: (() -> Unit)?,
    onUpdateMeter: (() -> Unit)?,
    onAddItem: () -> Unit,
    onEditAsset: () -> Unit,
    onSettings: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Vehicle actions")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            onAddFuel?.let {
                DropdownMenuItem(
                    text = { Text("Add Fuel") },
                    onClick = {
                        expanded = false
                        it()
                    },
                )
            }
            onAddCharging?.let {
                DropdownMenuItem(
                    text = { Text("Add Charging") },
                    onClick = {
                        expanded = false
                        it()
                    },
                )
            }
            onUpdateMeter?.let {
                DropdownMenuItem(
                    text = { Text("Update Meter") },
                    onClick = {
                        expanded = false
                        it()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Add Item") },
                onClick = {
                    expanded = false
                    onAddItem()
                },
            )
            DropdownMenuItem(
                text = { Text("Edit Asset") },
                onClick = {
                    expanded = false
                    onEditAsset()
                },
            )
            DropdownMenuItem(
                text = { Text("Settings") },
                onClick = {
                    expanded = false
                    onSettings()
                },
            )
        }
    }
}

@Composable
private fun OverviewDestination(
    state: VehicleDashboardUiState,
    listState: LazyListState,
    onAddFuel: (() -> Unit)?,
    onAddCharging: (() -> Unit)?,
    onUpdateMeter: (() -> Unit)?,
    onAddItem: () -> Unit,
    onLogService: (MaintenanceItem) -> Unit,
    onOpenMaintenance: (String?) -> Unit,
    onOpenLogs: () -> Unit,
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            val preferMeter = AssetRules.canInferElectricDistanceFromOdometer(state.vehicle) && onUpdateMeter != null
            VehicleHeaderCard(
                state = state,
                onPrimaryAction = when {
                    preferMeter -> requireNotNull(onUpdateMeter)
                    else -> onAddFuel ?: onAddCharging ?: onUpdateMeter ?: onAddItem
                },
                primaryActionLabel = when {
                    preferMeter -> "Update Meter"
                    onAddFuel != null -> "Add Fuel"
                    onAddCharging != null -> "Add Charging"
                    onUpdateMeter != null -> "Update Meter"
                    else -> "Add Item"
                },
                primaryActionIcon = when {
                    preferMeter -> Icons.Default.Speed
                    onAddFuel != null -> Icons.Default.LocalGasStation
                    onAddCharging != null -> Icons.Default.Add
                    onUpdateMeter != null -> Icons.Default.Speed
                    else -> Icons.Default.Build
                },
                onUpdateMeter = onUpdateMeter,
                onAddItem = onAddItem,
            )
        }
        item {
            MaintenanceAlertCard(
                item = state.attentionItem,
                otherAttentionCount = state.otherAttentionCount,
                onLogService = onLogService,
                onOpenMaintenance = onOpenMaintenance,
            )
        }
        item {
            KeyMetricsGrid(
                metrics = state.keyMetrics,
                onMetricClick = { metric ->
                    if (metric.action == MetricAction.OPEN_MAINTENANCE) onOpenMaintenance(state.attentionItem?.id)
                },
            )
        }
        state.electricUsage?.let { electricUsage ->
            item { ElectricUsageCard(electricUsage) }
        }
        item { TrendCard(trends = state.trendOptions, seasonalSummary = state.seasonalSummary) }
        item { RecentActivityCard(state.recentActivity, onOpenLogs) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { onOpenMaintenance(null) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Maintenance")
                }
                OutlinedButton(
                    onClick = onOpenLogs,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Logs")
                }
            }
        }
        item { VehicleDetailsCard(state.vehicle) }
    }
}

@Composable
private fun ElectricUsageCard(model: ElectricUsageUiModel) {
    DashboardCard {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Electric Usage", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            AssistChip(onClick = {}, label = { Text(model.sourceLabel) })
        }
        Text(model.explanation, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (model.details.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            model.details.forEach { (label, value) ->
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    Text(value, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun VehicleHeaderCard(
    state: VehicleDashboardUiState,
    onPrimaryAction: () -> Unit,
    primaryActionLabel: String,
    primaryActionIcon: ImageVector,
    onUpdateMeter: (() -> Unit)?,
    onAddItem: () -> Unit,
) {
    DashboardCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Health", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "${state.summary.healthScore}%",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        state.healthLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = statusContentColor(state.attentionItem?.status ?: MaintenanceUiStatus.GOOD),
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }
                Text(state.maintenanceSummary, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onPrimaryAction) {
                Icon(primaryActionIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(primaryActionLabel)
            }
        }
        if (onUpdateMeter != null) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onUpdateMeter) {
                    Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Update Meter")
                }
                TextButton(onClick = onAddItem) {
                    Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Item")
                }
            }
        }
    }
}

@Composable
private fun MaintenanceAlertCard(
    item: MaintenanceUiModel?,
    otherAttentionCount: Int,
    onLogService: (MaintenanceItem) -> Unit,
    onOpenMaintenance: (String?) -> Unit,
) {
    if (item == null) {
        DashboardCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("All maintenance is up to date.", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("No overdue, due soon, or baseline items need attention.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    imageVector = if (item.status == MaintenanceUiStatus.OVERDUE) Icons.Default.Warning else Icons.Default.Info,
                    contentDescription = null,
                    tint = statusContentColor(item.status),
                )
                Column(Modifier.weight(1f)) {
                    Text(item.item.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    MaintenanceStatusChip(item.status)
                    Spacer(Modifier.height(6.dp))
                    Text(item.collapsedIndicator, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onLogService(item.item) }) { Text("Log Service") }
                OutlinedButton(onClick = { onOpenMaintenance(item.id) }) { Text("View Details") }
            }
            if (otherAttentionCount > 0) {
                TextButton(onClick = { onOpenMaintenance(null) }) {
                    Text("$otherAttentionCount other ${if (otherAttentionCount == 1) "item needs" else "items need"} attention")
                }
            }
        }
    }
}

@Composable
private fun KeyMetricsGrid(
    metrics: List<KeyMetricUiModel>,
    onMetricClick: (KeyMetricUiModel) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        metrics.chunked(2).forEach { rowMetrics ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                rowMetrics.forEach { metric ->
                    MetricCard(metric, onClick = { onMetricClick(metric) }, modifier = Modifier.weight(1f))
                }
                if (rowMetrics.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetricCard(metric: KeyMetricUiModel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .heightIn(min = 92.dp)
            .then(if (metric.action != MetricAction.NONE) Modifier.clickable(onClick = onClick) else Modifier),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(metric.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(metric.value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            metric.supportingText?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TrendCard(trends: List<TrendUiModel>, seasonalSummary: String?) {
    var selectedMetric by rememberSaveable { mutableStateOf(TrendMetric.EFFICIENCY) }
    val selected = trends.firstOrNull { it.metric == selectedMetric } ?: trends.first()

    DashboardCard {
        Text("Trends", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            trends.forEach { trend ->
                FilterChip(
                    selected = selected.metric == trend.metric,
                    onClick = { selectedMetric = trend.metric },
                    label = { Text(trend.metric.label) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(selected.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(selected.primaryText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(selected.secondaryText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        if (selected.points.size >= 2) {
            AndroidView(
                factory = { context -> LineChartView(context) },
                update = {
                    it.setChartData(
                        unitLabel = selected.unitLabel,
                        points = selected.points,
                        showArea = selected.showArea,
                        showPointLabels = true,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .semantics { contentDescription = "${selected.title} chart with ${selected.points.size} points" },
            )
        } else {
            Text(
                selected.emptyMessage,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 18.dp),
            )
        }
        seasonalSummary?.let {
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Text("Seasonal efficiency", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(it)
        }
    }
}

@Composable
private fun RecentActivityCard(activity: List<RecentActivityUiModel>, onOpenLogs: () -> Unit) {
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Recent Activity", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenLogs) { Text("View Logs") }
        }
        if (activity.isEmpty()) {
            Text("No logs yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            activity.forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(item.title, fontWeight = FontWeight.SemiBold)
                Text(item.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun VehicleDetailsCard(vehicle: Vehicle) {
    var expanded by rememberSaveable(vehicle.id) { mutableStateOf(false) }
    DashboardCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
        ) {
            Text("Vehicle Details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (expanded) "Collapse" else "Expand")
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            DetailRow("Category", vehicle.assetCategory.displayLabel)
            DetailRow("Type", vehicle.assetType.displayLabel)
            DetailRow("Fuel / Energy", vehicle.fuelType.displayLabel)
            if (AssetRules.showsTankCapacity(vehicle) && vehicle.tankCapacity > 0.0) DetailRow("Tank capacity", "${vehicle.tankCapacity} ${vehicle.volumeUnit.displayLabel}")
            vehicle.batteryCapacity?.takeIf { AssetRules.showsBatteryCapacity(vehicle) }?.let { DetailRow("Battery capacity", "$it ${vehicle.energyUnit.displayLabel}") }
            vehicle.recommendedFrontTirePsi?.let { DetailRow("Front tire PSI", it.toString()) }
            vehicle.recommendedRearTirePsi?.let { DetailRow("Rear tire PSI", it.toString()) }
        }
    }
}

@Composable
private fun MaintenanceDestination(
    state: VehicleDashboardUiState,
    listState: LazyListState,
    focusedItemId: String?,
    onFocusConsumed: () -> Unit,
    onLogService: (MaintenanceItem) -> Unit,
    onEditItem: (MaintenanceItem) -> Unit,
    onDisableItem: (MaintenanceItem) -> Unit,
    onEnableItem: (MaintenanceItem) -> Unit,
    onAddItem: () -> Unit,
    onViewServiceHistory: () -> Unit,
) {
    val expanded = remember(state.vehicle.id) { mutableStateMapOf<String, Boolean>() }
    val groups = MaintenanceUiStatus.entries.mapNotNull { status ->
        val items = state.maintenanceItems.filter { it.status == status }
        if (items.isEmpty()) null else status to items
    }

    LaunchedEffect(focusedItemId, state.maintenanceItems) {
        val id = focusedItemId ?: return@LaunchedEffect
        expanded[id] = true
        val index = state.maintenanceItems.indexOfFirst { it.id == id }
        if (index >= 0) listState.animateScrollToItem(index.coerceAtLeast(0))
        onFocusConsumed()
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            MaintenanceSummaryCard(state, onAddItem)
        }
        if (state.maintenanceItems.isEmpty()) {
            item { EmptyMaintenanceState(onAddItem) }
        } else {
            groups.forEach { (status, itemsForStatus) ->
                item {
                    Text(
                        status.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(itemsForStatus, key = { it.id }) { item ->
                    MaintenanceListItem(
                        model = item,
                        expanded = expanded[item.id] == true,
                        onExpandedChange = { expanded[item.id] = it },
                        onLogService = onLogService,
                        onEditItem = onEditItem,
                        onDisableItem = onDisableItem,
                        onEnableItem = onEnableItem,
                        onViewServiceHistory = onViewServiceHistory,
                    )
                }
            }
        }
    }
}

@Composable
private fun MaintenanceSummaryCard(state: VehicleDashboardUiState, onAddItem: () -> Unit) {
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Maintenance", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(state.maintenanceSummary, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = onAddItem) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Item")
            }
        }
    }
}

@Composable
private fun MaintenanceListItem(
    model: MaintenanceUiModel,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onLogService: (MaintenanceItem) -> Unit,
    onEditItem: (MaintenanceItem) -> Unit,
    onDisableItem: (MaintenanceItem) -> Unit,
    onEnableItem: (MaintenanceItem) -> Unit,
    onViewServiceHistory: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onExpandedChange(!expanded) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(model.item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${model.status.label} · ${model.collapsedIndicator}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse ${model.item.name}" else "Expand ${model.item.name}",
                )
            }
            if (expanded) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = {}, label = { Text(model.categoryLabel) })
                    AssistChip(onClick = {}, label = { Text(model.priorityLabel) })
                    MaintenanceStatusChip(model.status)
                }
                Spacer(Modifier.height(12.dp))
                DetailSection("Next service", model.nextServiceText)
                DetailSection("Last serviced", model.lastServiceText)
                DetailSection("Interval", model.intervalText)
                if (model.notes.isNotBlank()) DetailSection("Notes", model.notes)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (model.status != MaintenanceUiStatus.DISABLED) {
                        Button(onClick = { onLogService(model.item) }) { Text("Log Service") }
                    } else {
                        OutlinedButton(onClick = { onEnableItem(model.item) }) { Text("Enable") }
                    }
                    Spacer(Modifier.weight(1f))
                    MaintenanceOverflowMenu(
                        model = model,
                        onEditItem = onEditItem,
                        onDisableItem = onDisableItem,
                        onEnableItem = onEnableItem,
                        onViewServiceHistory = onViewServiceHistory,
                    )
                }
            }
        }
    }
}

@Composable
private fun MaintenanceOverflowMenu(
    model: MaintenanceUiModel,
    onEditItem: (MaintenanceItem) -> Unit,
    onDisableItem: (MaintenanceItem) -> Unit,
    onEnableItem: (MaintenanceItem) -> Unit,
    onViewServiceHistory: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "${model.item.name} actions")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Edit") }, onClick = { expanded = false; onEditItem(model.item) })
            DropdownMenuItem(text = { Text("View service history") }, onClick = { expanded = false; onViewServiceHistory() })
            if (model.status == MaintenanceUiStatus.DISABLED) {
                DropdownMenuItem(text = { Text("Enable") }, onClick = { expanded = false; onEnableItem(model.item) })
            } else {
                DropdownMenuItem(text = { Text("Disable") }, onClick = { expanded = false; onDisableItem(model.item) })
            }
        }
    }
}

@Composable
private fun LogsDestination(
    state: VehicleDashboardUiState,
    listState: LazyListState,
    onAddFuel: (() -> Unit)?,
    onAddCharging: (() -> Unit)?,
    onUpdateMeter: (() -> Unit)?,
    onEditFuelEntry: (FuelEntry) -> Unit,
    onDeleteFuelEntry: (FuelEntry) -> Unit,
    onEditServiceLog: (MaintenanceServiceLog) -> Unit,
    onDeleteServiceLog: (MaintenanceServiceLog) -> Unit,
    onEditMeterLog: (MeterLog) -> Unit,
    onDeleteMeterLog: (MeterLog) -> Unit,
) {
    var filter by rememberSaveable(state.vehicle.id) { mutableStateOf(LogFilter.ALL) }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            DashboardCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Logs", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Fuel, service, and meter history.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    onAddFuel?.let {
                        Button(onClick = it) { Text("Add Fuel") }
                    } ?: onAddCharging?.let {
                        Button(onClick = it) { Text("Add Charging") }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    LogFilter.entries.forEach { option ->
                        FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option.label) })
                    }
                }
                onUpdateMeter?.let {
                    TextButton(onClick = it) {
                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Update Meter")
                    }
                }
            }
        }
        if (filter == LogFilter.ALL || filter == LogFilter.FUEL) {
            logSection(
                title = FuelCalculator.energyLogLabel(state.vehicle),
                isEmpty = state.fuelLogs.isEmpty(),
                emptyText = "No fuel or charging entries yet.",
            ) {
                items(state.fuelLogs, key = { "fuel-${it.id}" }) { item ->
                    FuelLogItem(item, onEditFuelEntry, onDeleteFuelEntry)
                }
            }
        }
        if (filter == LogFilter.ALL || filter == LogFilter.SERVICE) {
            logSection(
                title = "Service History",
                isEmpty = state.serviceLogs.isEmpty(),
                emptyText = "No maintenance service logs yet.",
            ) {
                items(state.serviceLogs, key = { "service-${it.id}" }) { item ->
                    ServiceLogItem(item, onEditServiceLog, onDeleteServiceLog)
                }
            }
        }
        if (filter == LogFilter.ALL || filter == LogFilter.METER) {
            logSection(
                title = "Meter History",
                isEmpty = state.meterLogs.isEmpty(),
                emptyText = "No meter updates yet.",
            ) {
                items(state.meterLogs, key = { "meter-${it.id}" }) { item ->
                    MeterLogItem(item, onEditMeterLog, onDeleteMeterLog)
                }
            }
        }
    }
}

private inline fun androidx.compose.foundation.lazy.LazyListScope.logSection(
    title: String,
    isEmpty: Boolean,
    emptyText: String,
    crossinline content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    if (!isEmpty) {
        item {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        content()
    } else {
        item {
            DashboardCard {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FuelLogItem(
    model: FuelLogUiModel,
    onEdit: (FuelEntry) -> Unit,
    onDelete: (FuelEntry) -> Unit,
) {
    ExpandableLogCard(
        title = model.collapsedTitle,
        summary = model.collapsedSummary,
        details = model.details,
        contentDescription = "Fuel log ${model.collapsedTitle}",
        onEdit = { onEdit(model.entry) },
        onDelete = { onDelete(model.entry) },
    )
}

@Composable
private fun ServiceLogItem(
    model: ServiceLogUiModel,
    onEdit: (MaintenanceServiceLog) -> Unit,
    onDelete: (MaintenanceServiceLog) -> Unit,
) {
    ExpandableLogCard(
        title = model.title,
        summary = model.summary,
        details = model.details,
        contentDescription = "Service log ${model.title}",
        onEdit = { onEdit(model.log) },
        onDelete = { onDelete(model.log) },
    )
}

@Composable
private fun MeterLogItem(
    model: MeterLogUiModel,
    onEdit: (MeterLog) -> Unit,
    onDelete: (MeterLog) -> Unit,
) {
    ExpandableLogCard(
        title = model.title,
        summary = model.summary,
        details = model.details,
        contentDescription = "Meter log ${model.title}",
        onEdit = { onEdit(model.log) },
        onDelete = { onDelete(model.log) },
    )
}

@Composable
private fun ExpandableLogCard(
    title: String,
    summary: String,
    details: List<Pair<String, String>>,
    contentDescription: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.contentDescription = contentDescription },
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
            ) {
                Icon(Icons.Default.Receipt, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (expanded) "Collapse" else "Expand")
            }
            if (expanded) {
                Spacer(Modifier.height(12.dp))
                details.forEach { (label, value) -> DetailRow(label, value) }
                Spacer(Modifier.height(6.dp))
                LogOverflowActions(onEdit = onEdit, onDelete = onDelete)
            }
        }
    }
}

@Composable
private fun LogOverflowActions(onEdit: () -> Unit, onDelete: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Log actions")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Edit") }, onClick = { expanded = false; onEdit() })
            DropdownMenuItem(text = { Text("Delete") }, onClick = { expanded = false; onDelete() })
        }
    }
}

@Composable
private fun MaintenanceStatusChip(status: MaintenanceUiStatus) {
    AssistChip(
        onClick = {},
        label = { Text(status.label) },
        leadingIcon = {
            Icon(
                imageVector = when (status) {
                    MaintenanceUiStatus.OVERDUE -> Icons.Default.Warning
                    MaintenanceUiStatus.DUE_SOON -> Icons.Default.Info
                    MaintenanceUiStatus.NEEDS_BASELINE -> Icons.Default.Info
                    MaintenanceUiStatus.GOOD -> Icons.Default.CheckCircle
                    MaintenanceUiStatus.DISABLED -> Icons.Default.Info
                },
                contentDescription = null,
                tint = statusContentColor(status),
                modifier = Modifier.size(18.dp),
            )
        },
    )
}

@Composable
private fun statusContentColor(status: MaintenanceUiStatus): Color =
    when (status) {
        MaintenanceUiStatus.OVERDUE -> MaterialTheme.colorScheme.error
        MaintenanceUiStatus.DUE_SOON -> MaterialTheme.colorScheme.tertiary
        MaintenanceUiStatus.NEEDS_BASELINE -> MaterialTheme.colorScheme.secondary
        MaintenanceUiStatus.GOOD -> MaterialTheme.colorScheme.primary
        MaintenanceUiStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

@Composable
private fun EmptyMaintenanceState(onAddItem: () -> Unit) {
    DashboardCard {
        Text("No maintenance items yet.", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "Add recurring maintenance to track overdue work, due-soon service, and baseline records.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = onAddItem) { Text("Add Maintenance Item") }
    }
}

@Composable
private fun DetailSection(label: String, value: String) {
    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    value.lines().forEach { line ->
        Text(line, style = MaterialTheme.typography.bodyLarge)
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.45f))
        Text(value, modifier = Modifier.weight(0.55f), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DashboardCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content,
        )
    }
}
