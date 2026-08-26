# Fuel Math: Program Dissection and Contributor Guide

This document is a source-oriented overview of Fuel Math. It explains what the app is trying to do, how the current implementation is divided, where data moves, and which files normally change together. It is intended for contributors who already understand ordinary Android and Kotlin development but have not worked in this repository before.

The source code is authoritative when this guide and the implementation disagree. In particular, use `app/build.gradle.kts` for the current application version and toolchain configuration, and use `Models.kt` for the current persisted schema version.

## 1. Product intent

Fuel Math is an offline-first preventative-maintenance checkbook for personally owned vehicles and equipment. Its main question is:

> What maintenance does this asset need next, how urgent is it, and what has it cost to operate?

An "asset" may be a road vehicle, trailer, mower, generator, skid loader, chainsaw, golf cart, or another piece of equipment. The Kotlin model is still named `Vehicle` for historical reasons, but its semantics are asset-level.

The important product properties are:

- Local records are the source of truth. There is no account, server, or cloud synchronization layer.
- Maintenance history is append-oriented. Completing service creates a `MaintenanceServiceLog`; it does not overwrite the maintenance item.
- Due status, mileage, hours, and cost summaries are derived from records and saved operating profiles whenever possible.
- Liquid fuel remains entry-driven, while routine BEV/PHEV electricity can be estimated from distance, a configured efficiency, and an electricity rate. Charging sessions are optional supplemental records.
- Mileage and hour meters are both first-class. Equipment must not be forced into vehicle-only behavior.
- Fuel type is separate from asset type. What an asset is does not permanently determine how it is powered.
- Unknown maintenance is visible and actionable. Missing baseline data is not treated as "good."
- Archived assets are hidden from the main list but retained. Permanent deletion is a separate, confirmed operation.

Features such as accounts, cloud sync, VIN decoding, OBD integration, manufacturer-specific schedules, marketplaces, and fleet dispatch are intentionally outside the MVP.

## 2. Sixty-second mental model

Fuel Math is a single-activity, single-module Android application. It does not use Room, a service API, dependency injection, Navigation Component, XML screen layouts, fragments, or ViewModels.

The current runtime shape is:

```text
Android launches MainActivity
        |
        v
FuelRepository loads one JSON document from SharedPreferences
        |
        v
MainActivity keeps FuelMathData in memory
        |
        +--> programmatic Android Views: asset list, archive, forms, dialogs
        |
        +--> Compose: selected asset's Overview / Maintenance / Logs dashboard
                    |
                    +--> VehicleDashboardPresenter creates display-ready UI state
                    +--> LineChartView is hosted through Compose AndroidView

Every user write
        |
        v
build an immutable FuelMathData copy
        |
        v
MainActivity.persistData(...)
        |
        +--> FuelJsonCodec.encode(...)
        +--> synchronous SharedPreferences commit
        +--> replace in-memory data only after success
        +--> resynchronize maintenance reminders
        +--> rerender the relevant screen
```

Most business logic is expressed as pure functions in `FuelCalculator` and asset-policy functions in `AssetRules`. `MainActivity` is the orchestration and form-validation owner. The selected asset dashboard separates presentation mapping from Compose rendering, but the rest of the UI is still assembled directly in the activity.

## 3. Repository map

| Path | Intent and responsibility |
| --- | --- |
| `app/src/main/java/org/archuser/fuelmath/Models.kt` | Persisted entities, enums, derived-result types, asset behavior rules, generic maintenance categories/templates, and schema version. Start here for domain changes. |
| `app/src/main/java/org/archuser/fuelmath/FuelCalculator.kt` | Pure filtering, maintenance status, health, recommendation, efficiency, cost, chart, reminder, deletion, and CSV-export logic. |
| `app/src/main/java/org/archuser/fuelmath/FuelRepository.kt` | Very small storage facade over one private `SharedPreferences` JSON value. |
| `app/src/main/java/org/archuser/fuelmath/FuelJsonCodec.kt` | Handwritten JSON encoder/parser, schema migrations, legacy backfills, normalization, and restore validation. This is the persistence compatibility boundary. |
| `app/src/main/java/org/archuser/fuelmath/MainActivity.kt` | App startup, in-memory state, home/archive Views, all add/edit dialogs, confirmations, document import/export, write orchestration, and UI helper functions. |
| `app/src/main/java/org/archuser/fuelmath/VehicleDashboardUiModels.kt` | Display models, locale-aware formatting, and `VehicleDashboardPresenter`, which maps domain state into dashboard-ready state. |
| `app/src/main/java/org/archuser/fuelmath/VehicleDashboardScreen.kt` | Material 3 Compose UI for the selected asset's Overview, Maintenance, and Logs destinations. |
| `app/src/main/java/org/archuser/fuelmath/FuelMathComposeTheme.kt` | Compose color and typography bridge for light/dark and dynamic-color behavior. |
| `app/src/main/java/org/archuser/fuelmath/LineChartView.kt` | Custom Canvas-based chart View used inside Compose through `AndroidView`. |
| `app/src/main/java/org/archuser/fuelmath/MaintenanceReminderScheduler.kt` | Daily alarm scheduling, notification creation, alarm receiver, and reboot rescheduling receiver. |
| `app/src/main/java/org/archuser/fuelmath/FuelMathApplication.kt` | Application entry point; enables Material dynamic colors when available. |
| `app/src/test/java/org/archuser/fuelmath/FuelCalculatorTest.kt` | JVM tests for calculations, templates, schema compatibility, import/export encoding, reminders, and regressions. |
| `app/src/androidTest/.../ExampleInstrumentedTest.kt` | Minimal device/instrumentation test scaffold. Most meaningful coverage is currently in the JVM suite. |
| `app/src/main/AndroidManifest.xml` | Application/activity registration, notification and boot permissions, and reminder receivers. |
| `app/src/main/res/` | Theme, colors, strings, launcher assets, and explicit Android backup exclusions. There are no XML screen layouts. |
| `app/build.gradle.kts` | Android SDK levels, app version, Java/Kotlin targets, Compose enablement, dependencies, and optional release signing. |
| `gradle/libs.versions.toml` | Central dependency and plugin versions. |
| `.forgejo/workflows/release-apk.yml` | Tag-triggered signed APK build and release publication. |
| `.forgejo/docs/release-apk-workflow.md` | Detailed maintenance notes for the release workflow and runner assumptions. |
| `AGENTS.md` | Product specification, domain rules, MVP boundaries, and repository working instructions. Read it before changing product behavior. |

## 4. Domain and persisted state

### 4.1 The aggregate

The app persists one `FuelMathData` aggregate:

```text
FuelMathData
├── schemaVersion
├── vehicles: List<Vehicle>
├── fuelEntries: List<FuelEntry>
├── meterLogs: List<MeterLog>
├── maintenanceCategories: List<MaintenanceCategory>
├── maintenanceItems: List<MaintenanceItem>
├── maintenanceServiceLogs: List<MaintenanceServiceLog>
└── settings: AppSettings
```

Relationships use string IDs rather than object references:

```text
Vehicle.id
  ├── FuelEntry.vehicleId
  ├── MeterLog.vehicleId
  ├── MaintenanceItem.vehicleId
  └── MaintenanceServiceLog.vehicleId

MaintenanceCategory.id
  └── MaintenanceItem.categoryId

MaintenanceItem.id
  └── MaintenanceServiceLog.maintenanceItemId
```

IDs are normally UUID strings. Log-like records also carry `clientGeneratedId`, `createdAt`, and `updatedAt` to make retry-safe writes and a future synchronization layer possible without redesigning the persisted shape.

### 4.2 `Vehicle` means asset

`Vehicle` contains identity and display data plus three separate classifications:

- `assetCategory`: vehicle or equipment.
- `assetType`: category-specific type such as car/truck, trailer, skid loader, generator, or chainsaw.
- `fuelType`: gasoline, diesel, mixed gas, propane, natural gas, electric, hybrid variants, none, or other.

It also stores applicable capacity and meter baselines, units, archive state, tire-pressure reminders, and per-asset suggestion lists for stations and maintenance notes. Electric-capable mileage assets may additionally store nominal and usable battery capacity, expected efficiency in the asset's distance unit per kWh, and a default electricity price per kWh. Battery capacity improves range estimates but is not required for electric cost-per-distance.

`VehicleType` is a legacy compatibility field. New behavior should generally be based on `assetCategory`, `assetType`, and `fuelType`; preserve `VehicleType` encoding/decoding until an explicit migration removes it.

### 4.3 Logs and recurring definitions

- `MaintenanceItem` defines a recurring or manually tracked task. It may have mileage, hour, time, or hybrid intervals and may be disabled without deleting its history.
- `MaintenanceServiceLog` records one completed service event and is the canonical source for last-service mileage, hours, date, and cost.
- `FuelEntry` is intentionally the shared fuel/charging record. `entryType` distinguishes `FUEL` from `CHARGING`; `fuelAmount` therefore means fuel volume or kWh depending on the entry type.
- `MeterLog` records a standalone mileage and/or hour update without inventing a fuel or maintenance event. A mileage-bearing PHEV may also store an accumulated `electricDistance` checkpoint alongside its odometer reading.
- `MaintenanceCategory` is organizational metadata only. It does not determine urgency.

Some historical names remain vehicle- or fuel-oriented (`vehicleId`, `FuelEntry`, `fuelAmount`, `odometer`). Do not create a parallel equipment or charging subsystem merely to improve those names. Evolve the existing shared system and migrate persisted data deliberately.

### 4.4 Derived types are not persisted

`MaintenanceItemState`, `VehicleSummary`, `ElectricUsageSummary`, `EfficiencySegment`, `ChartPoint`, `SeasonalEfficiencyComparison`, and `MaintenanceReminderSnapshot` are calculation outputs. They can be rebuilt from the logs and profiles and must not become a second canonical state store.

## 5. Asset-aware behavior

`AssetRules` is the central answer to questions such as:

- Does this asset support or require mileage?
- Does it support or require operating hours?
- Should fuel logs, charging logs, tank capacity, or battery capacity be visible?
- Is hour-based efficiency more appropriate than distance efficiency?
- Does the asset use electricity, can electric distance be inferred from its odometer, or does it require explicit PHEV checkpoints?

These rules are reused by forms, summaries, calculations, and dashboard formatting. If a new asset or fuel type is added, update and test this policy surface before adding isolated UI conditions.

`MaintenanceDefaults` owns the built-in categories and generic template selection. `templatesForAsset` filters defaults using the asset category, type, and fuel type so impossible suggestions are not seeded—for example, an electric asset should not receive an oil-change template.

When a new asset is saved, `MainActivity.showAssetDialog`:

1. Builds a `Vehicle` from the category/type/fuel-aware form.
2. Seeds applicable `MaintenanceItem` records from `MaintenanceDefaults`.
3. Optionally creates baseline service logs for the new-car flow.
4. Saves the asset, items, and baseline logs together as one aggregate update.

Changing asset classification has cross-cutting consequences. Check at least the creation/edit form, `AssetRules`, default templates, log action availability, efficiency labels, persistence, and tests.

## 6. Maintenance calculation

`FuelCalculator.calculateMaintenanceStates` is the central maintenance engine. It only evaluates active items belonging to the selected asset.

For each item it finds the latest matching service log, then independently computes applicable due points:

```text
next due mileage = last service mileage + interval miles
remaining miles  = next due mileage - current asset mileage

next due hours   = last service hours + interval hours
remaining hours  = next due hours - current asset hours

next due date    = last service date + interval days
remaining days   = next due date - evaluation date
```

The due-soon threshold is stored as a percentage in `AppSettings` and clamped to `0..100`. Each applicable remaining value is divided by its interval. A hybrid item uses the lowest remaining ratio, so whichever dimension becomes urgent first drives status.

Status order and meaning:

- `UNKNOWN`: an applicable interval lacks the required last-service baseline, or an hour interval cannot be evaluated because current hours are unknown.
- `OVERDUE`: any applicable remaining mileage, hours, or days value is negative.
- `DUE_SOON`: the lowest applicable remaining ratio is at or below the configured threshold.
- `GOOD`: none of the above conditions apply.

The dashboard sort order gives immediate attention to overdue, due-soon, and unknown items. `calculateHealthScore` weights statuses by `MaintenanceImportance`; `chooseSmartRecommendation` ranks the most actionable item. Archived assets are excluded from reminder snapshots.

Current mileage and hours are derived conservatively. The calculator takes the maximum valid reading across the asset's stored baseline and applicable fuel/charging, maintenance, and meter logs. This prevents an older edited or imported record from silently rolling the displayed meter backward.

## 7. Efficiency, cost, charts, and export

`FuelCalculator.buildVehicleSummary` filters all records to one asset, then calculates:

- fuel, charging, maintenance, and combined costs;
- total tracked distance and/or hours;
- cost per distance and/or hour;
- latest reliable efficiency;
- estimated range where meaningful;
- current meter values;
- maintenance health and counts;
- record counts and the smart recommendation.

Efficiency deliberately requires reliable segments:

- Distance-based liquid-fuel efficiency uses full-to-full intervals and includes fuel from intervening partial fills. It does not report misleading MPG from a lone or incomplete interval.
- Metric liquid-fuel efficiency is expressed as liters per 100 km.
- A BEV profile treats the delta between valid mileage checkpoints as electric distance. When the profile is first enabled, the asset form writes an `ELECTRIC_PROFILE_BASELINE` meter record at the current odometer; older mileage history is excluded so pre-profile distance is not retroactively treated as electric use.
- A PHEV profile uses deltas between paired odometer and accumulated-electric-distance checkpoints. Both meters must be monotonic, and the electric delta cannot exceed the odometer delta. With fewer than two valid checkpoints, the estimate is unavailable rather than assuming every mile was electric.
- Profile-based electricity is `electric distance / distance-per-kWh`; estimated cost is that kWh value multiplied by the saved electricity rate. Usable battery capacity, falling back to nominal capacity, supports a full-range estimate.
- Existing charging-entry segments remain available for actual charging detail and the legacy efficiency trend.
- Hour-oriented equipment can use fuel or energy per hour when reliable hour deltas exist.

Electric accounting has one deterministic no-double-count rule: when a valid distance/profile estimate exists, it supplies electric kWh and cost to operating totals, and any charging logs are shown separately as supplemental actual records. When an estimate is unavailable, valid charging logs are the fallback electric kWh/cost source. The app never adds estimated and logged electricity together. Liquid-fuel cost remains based on actual fuel entries. For a PHEV's checkpoint-window energy-cost-per-distance metric, only fuel entries whose odometers fall within that same checkpoint span are combined with estimated electricity; maintenance and older fuel history are excluded.

Chart builders return plain `ChartPoint` lists for efficiency, energy price/cost, maintenance cost, total cost, and seasonal comparisons. `LineChartView` performs the low-level Canvas rendering; Compose supplies it through `AndroidView`.

CSV export is also built in `FuelCalculator`. Electric profile columns (`usable_battery_capacity`, `electric_efficiency_distance_per_kwh`, and `electricity_price_per_kwh`) and the meter-log `electric_distance` column are appended without changing existing column meanings. A persisted model change may therefore require updates to both JSON compatibility and CSV columns.

## 8. UI and navigation

### 8.1 Activity-owned screens

`MainActivity` owns the application's in-memory `FuelMathData` and manually renders the top-level screens:

- The home screen lists active assets ordered by overdue, due-soon, unknown, then name.
- The archive screen lists archived assets and exposes restore or permanent deletion.
- Material dialogs handle asset, fuel/charging, maintenance-item, service-log, meter-log, and settings input.
- Android's document picker handles backup, restore, single-asset export, and single-asset import.

Back behavior is controlled by an activity callback and a `currentBackAction` function rather than Navigation Component.

### 8.2 Compose asset dashboard

Selecting an active asset calls `renderVehicleDetail`, which uses `setContent` and builds a fresh `VehicleDashboardUiState` through `VehicleDashboardPresenter`.

The dashboard has three destinations:

- **Overview**: asset identity, most urgent maintenance, key metrics, a compact electric-usage card when applicable, selectable trends, recent activity, and expandable details. The electric card identifies estimated versus charging-log fallback data and shows PHEV EV/engine distance when known.
- **Maintenance**: summary, all configured items (including disabled items), filtering/grouping, service actions, and baseline prompts.
- **Logs**: combined or filtered fuel/charging, service, and meter history with edit/delete actions.

For routine electric tracking, configure efficiency/rate (and optionally usable battery capacity) in Add/Edit Asset. A BEV then uses ordinary meter updates, which are its primary overview action. A PHEV's meter dialog additionally accepts the accumulated electric-distance checkpoint alongside the odometer. Charging remains available from the action menu for public charging, wall-kWh, location, and price history; it is not the normal required workflow.

`VehicleDashboardUiModels.kt` is the boundary between domain values and display text. It owns locale-aware dates/currency, units, compact summaries, attention ordering, and mapping raw logs into expandable rows. Keep pure display mapping there when practical; keep actual business calculations in `FuelCalculator`.

Compose state such as the selected destination, log filter, trend, and expanded rows is local UI state. Canonical records stay in `MainActivity.data` and the repository.

### 8.3 Why the UI is hybrid

The asset dashboard has been modernized to Compose, while established form and confirmation flows remain programmatic Views. This lets the project improve the high-information dashboard without rewriting all working dialogs at once.

When changing an existing logged event, inspect both sides:

- its form and save/edit logic in `MainActivity.kt`;
- its dashboard presentation and actions in `VehicleDashboardUiModels.kt` and `VehicleDashboardScreen.kt`.

## 9. Write lifecycle and error handling

All ordinary mutations follow the same pattern:

1. Validate and parse the form in `MainActivity`.
2. Create or replace immutable data-class instances and lists with `copy`.
3. Pass the complete candidate aggregate to `persistData`.
4. Encode and synchronously `commit` the JSON through `FuelRepository`.
5. Replace the in-memory aggregate only when `commit` succeeds.
6. Resynchronize reminder scheduling and show a success message.
7. Rerender the relevant screen.

`commit`, rather than asynchronous `apply`, is intentional: the activity can surface a failed write and avoid claiming that unsaved state succeeded.

Do not mutate only the in-memory `data` property or write directly to `SharedPreferences` from a feature. Use the existing persistence path so failures, reminders, and rerendering stay consistent.

Deletion semantics matter:

- "Delete" on a maintenance item currently disables it, retaining prior service logs.
- Archiving an asset retains every related record and removes it from active dashboards/reminders.
- Permanently deleting an archived asset calls `removeVehicleAndRelatedData`, which removes the asset and its fuel, meter, item, and service records together after confirmation.

## 10. Persistence, migrations, backup, and import

### 10.1 On-device storage

`FuelRepository` stores the encoded aggregate under one key in private app `SharedPreferences`. There is no database transaction layer because the complete dataset is encoded and committed as a single value.

This design is simple and atomic enough for the current personal-use scope, but it means every write serializes the complete dataset. Consider size and main-thread cost before adding large blobs, images, receipts, or unbounded auxiliary data. Receipt files are not currently managed by the repository.

Android automatic backup is intentionally disabled. The manifest sets `allowBackup=false`, and both backup rule files exclude shared preferences from cloud backup and device transfer. Users must use the app's explicit JSON backup/export features to preserve data outside the app sandbox.

### 10.2 JSON compatibility boundary

`FuelJsonCodec` is handwritten and has four jobs:

1. Encode current `FuelMathData` using stable storage values.
2. Parse JSON without an external serialization library.
3. Migrate older schemas and backfill fields from historical records.
4. Validate referential integrity, uniqueness, required values, numeric ranges, and normalized suggestion lists before accepting restored data.

The current schema version is `CURRENT_SCHEMA_VERSION` in `Models.kt` (schema 8 at the time of this update). Schema 8 adds the electric profile fields to `Vehicle` and accumulated electric distance to `MeterLog`. Schemas 1 through 7 decode these fields as absent, so old fuel and charging records remain intact. Current-schema validation rejects non-finite/invalid profile values, usable capacity above nominal capacity, electric checkpoints on inapplicable assets, missing paired odometers, backward checkpoint movement, and electric deltas larger than odometer deltas. Unknown future schemas are still rejected before restore. Default maintenance categories are normalized back into decoded data.

For any persisted field or enum change:

1. Change the model with a backward-compatible default where reasonable.
2. Increment `CURRENT_SCHEMA_VERSION` when the stored shape changes.
3. Encode the field.
4. Decode it in the current schema path.
5. Decide how each older schema obtains a safe value or migration.
6. Extend `validateData` and normalization if needed.
7. Add round-trip, missing-field/backfill, invalid-input, and old-schema tests.

Never change an enum's `storageValue` as a display-only cleanup. Storage values are part of the backup format. One notable compatibility spelling is `mini_excvator`; changing it requires an explicit migration.

### 10.3 Full backup versus single-asset transfer

- Full backup encodes the entire aggregate, including settings.
- Full restore validates the selected JSON, asks for confirmation, then replaces the complete local aggregate.
- Single-asset export includes exactly one asset and only its related entries, meter logs, maintenance items, relevant categories, and service logs. Settings are reset in the transfer document.
- Single-asset import requires exactly one asset. If its ID already exists, that asset's related local records are replaced; unrelated assets and local settings remain unchanged.

Import behavior is ID-based. If a copied asset is meant to coexist with its source, it needs new IDs and consistently rewritten foreign keys rather than a normal import.

## 11. Maintenance reminders

Reminders are opt-in through `AppSettings.maintenanceRemindersEnabled`.

`MaintenanceReminderScheduler.sync` either schedules or cancels an inexact repeating alarm. The next alarm is set for 9:00 AM in the device's current time zone, then repeats daily. On Android 13 and newer, notification permission is requested when needed.

At alarm time, `MaintenanceReminderReceiver` reloads persisted data, ignores disabled reminders, asks `FuelCalculator` for a due snapshot, and posts only when at least one active asset has overdue or due-soon work. Unknown baseline items do not currently produce a notification by themselves.

`MaintenanceBootReceiver` handles `BOOT_COMPLETED` and restores the configured schedule after reboot. Both receivers are non-exported. Reminder behavior depends on the manifest permission/receiver declarations and the calculator, so test changes across those layers.

## 12. Build and runtime constraints

The app module currently targets:

- package/application ID `org.archuser.fuelmath`;
- minimum SDK 26;
- compile and target SDK 36;
- Kotlin 2.0.x and Android Gradle Plugin 8.13.x;
- Java/Kotlin bytecode target 11;
- Android Views, Material Components, and Jetpack Compose Material 3.

Use a modern JDK supported by the configured Android Gradle Plugin. This checkout is known to build reliably with JDK 21; the bytecode target of 11 is not the same thing as the JDK required to run Gradle.

On Windows PowerShell:

```powershell
.\gradlew.bat --no-daemon assembleDebug
.\gradlew.bat --no-daemon testDebugUnitTest
```

To build the release variant locally:

```powershell
.\gradlew.bat --no-daemon assembleRelease
```

Release builds are signed only when all four environment variables are present:

- `RELEASE_KEYSTORE_PATH`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Without the complete set, Gradle produces the normal unsigned release output. Never put signing material in the repository.

## 13. Tests and validation strategy

The main JVM suite in `FuelCalculatorTest.kt` acts as both calculation coverage and persistence compatibility coverage. It currently exercises:

- reliable full-to-full liquid-fuel efficiency;
- metric and electric efficiency;
- asset/fuel-aware behavior and maintenance templates;
- mileage, hour, time, and hybrid due status;
- unknown baselines, health score, and recommendations;
- archive/reminder and cascading deletion behavior;
- JSON round trips, backfills, historical schema migrations, and future-schema rejection;
- station and maintenance-note suggestions;
- CSV export;
- new-asset seeded maintenance baselines.

Use the smallest relevant test first, then the complete unit suite, then build the affected variant. Examples:

```powershell
# One class (currently the complete meaningful JVM suite)
.\gradlew.bat --no-daemon testDebugUnitTest --tests org.archuser.fuelmath.FuelCalculatorTest

# Complete JVM unit tests
.\gradlew.bat --no-daemon testDebugUnitTest

# Compile and package the app
.\gradlew.bat --no-daemon assembleDebug
```

UI behavior is not deeply automated yet. For form, navigation, notification, import/export, theme, or Compose/View integration changes, add focused tests where practical and perform device/emulator validation. At minimum, manually exercise both a mileage vehicle and an hour-based or electric equipment asset when changing asset-aware behavior.

## 14. Common change paths

### Add or change a persisted asset field

Usually inspect and update:

1. `Models.kt` for the field and schema version.
2. `FuelJsonCodec.kt` for encode, decode, migration/backfill, and validation.
3. `MainActivity.kt` for create/edit inputs and save behavior.
4. `VehicleDashboardUiModels.kt` and `VehicleDashboardScreen.kt` if displayed.
5. `FuelCalculator.kt` if it affects derived behavior or CSV.
6. `FuelCalculatorTest.kt` for round-trip and behavior coverage.

### Add an asset type or fuel type

Usually inspect and update:

1. The stable enums and compatibility mappings in `Models.kt`.
2. `AssetRules` for meters, capacities, and available log types.
3. `MaintenanceDefaults` for safe, filtered templates.
4. Asset and energy-entry dialogs in `MainActivity.kt`.
5. Efficiency labels/calculations in `FuelCalculator.kt`.
6. Dashboard formatting and actions.
7. JSON migration tests and asset-awareness tests.

### Change maintenance urgency

Keep the rule in `FuelCalculator.calculateMaintenanceStates`, not in a Composable or card builder. Then verify health scoring, recommendation ordering, home ordering, dashboard presentation, and reminder snapshots.

### Add a new log field or action

Trace the complete lifecycle:

```text
model -> form validation -> add/edit copy -> persistence codec/migration
      -> calculation/export -> dashboard presenter -> Compose row/actions -> tests
```

### Change the dashboard only

- Domain-to-display mapping belongs in `VehicleDashboardUiModels.kt`.
- Reusable visual composition belongs in `VehicleDashboardScreen.kt`.
- Chart drawing belongs in `LineChartView.kt` unless it is deliberately replaced.
- Canonical calculations should remain in `FuelCalculator.kt`.
- Dialog launching and persisted writes remain activity callbacks.

### Change backup or import

Treat backup JSON as a public compatibility format. Preserve older decoders, validate all references before mutation, reject unknown future schemas, and test both full restore and single-asset merge semantics.

## 15. Conventions and contributor guardrails

- Prefer immutable `copy` operations and complete aggregate writes.
- Keep important failures visible. Form errors, invalid imports, and failed commits should explain what the user can do next.
- Do not store derived "last service" fields as canonical state; derive them from service logs.
- Do not delete maintenance history while editing a recurring item.
- Keep archived assets out of active dashboards and reminders.
- Use stable lowercase storage values and separate human-readable labels.
- Preserve `clientGeneratedId` when editing an existing log.
- Keep asset rules centralized instead of scattering type checks through UI code.
- Do not show mileage, hours, tank, battery, fuel, charging, or efficiency fields when they do not make sense for the selected asset.
- Avoid introducing a new architecture layer unless it solves a demonstrated problem in this deliberately small application.
- Avoid large binary data in the aggregate JSON. The whole document is rewritten on each save.
- Keep scripts, workflows, and publication steps safe to rerun.
- Preserve unrelated working-tree changes and validate the smallest functional unit before proceeding.

## 16. Release flow

Pushing a tag matching `v*` or `V*` triggers `.forgejo/workflows/release-apk.yml`. The workflow runs in the configured Ubuntu 22.04 Forgejo runner/container environment, validates signing inputs, decodes a temporary keystore, builds one signed release APK, and publishes or updates the corresponding Forgejo release. GitHub mirror publication is optional when its token is configured.

The release publisher is designed to be rerunnable: it updates an existing release and replaces an asset with the same deterministic filename. If product code changes the APK count through flavors or splits, the workflow's intentional "exactly one APK" check must be redesigned at the same time.

Read `.forgejo/docs/release-apk-workflow.md` before modifying runner bootstrapping, signing, tag handling, or publishing.

## 17. A safe first-contribution workflow

1. Read `AGENTS.md`, this guide, and the files in the relevant change path above.
2. Update the checkout and confirm `git status` before editing.
3. State a narrow file-level plan and identify persistence or compatibility impact.
4. Add or adjust one functional unit at a time.
5. Run the smallest relevant unit test immediately.
6. If persistence changes, test current round trip, old-schema migration/backfill, and rejection of invalid data.
7. Run the full unit suite and `assembleDebug` with a supported JDK.
8. Manually test UI-sensitive behavior on an emulator/device, including an asset whose rules differ from the common gasoline car path.
9. Review `git diff`, run `git diff --check`, and report tests, builds, manual checks, and any limitations separately.

If you retain one architectural rule after reading this document, use this one: **logs and the persisted aggregate are canonical; calculators derive meaning; presenters derive display state; UI code collects intent and renders the result.**
