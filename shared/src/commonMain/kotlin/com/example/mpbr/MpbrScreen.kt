package com.example.mpbr

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/*
 * The app's single screen, shared by Android and iOS (Phase 3 of the iOS port —
 * moved from MainActivity.kt). Everything platform-specific goes through
 * [MpbrPlatform]; the state-management invariants in CLAUDE.md (Locale/'.'-decimal,
 * config-change survival, calculate-time snapshot) apply here unchanged.
 */

/**
 * Inputs captured at the moment Calculate ran, so everything derived from a
 * result (DOPE chart header, drift-column visibility, target-distance energy)
 * describes the conditions that actually produced it — not whatever the user
 * has typed into the fields since. Humidity arrives here already clamped.
 */
private data class CalcInputs(
    val ammoLabel: String,
    val altitudeFt: Double,
    val temperatureF: Double,
    val humidityPct: Double,
    val windSpeedMph: Double,
    val headwindMph: Double,
    val vitalZoneIn: Double,
    val bulletWeightGr: Double
)

/** App root: Material theme + [MpbrScreen]. Hosted by MainActivity (Android) and MainViewController (iOS). */
@Composable
fun MpbrApp(platform: MpbrPlatform) {
    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color    = MaterialTheme.colorScheme.background
        ) { MpbrScreen(platform) }
    }
}

/** What a Custom load is called when the user leaves Load Name blank. */
const val DEFAULT_CUSTOM_NAME = "Bubba's Pissin' Hot Loads"

@Composable
fun MpbrScreen(platform: MpbrPlatform) {
    val defaultPreset = Ballistics.PRESETS.firstOrNull { it.name.startsWith("M80") }
        ?: Ballistics.PRESETS.first()

    // All user inputs use rememberSaveable so rotation / split-screen resize /
    // any other configuration change doesn't wipe the form.
    var muzzleVel    by rememberSaveable { mutableStateOf(formatNum(defaultPreset.muzzleVelocityFps)) }
    var bc           by rememberSaveable { mutableStateOf("%.3f".fmt(defaultPreset.ballisticCoeff)) }
    var bulletWeight by rememberSaveable { mutableStateOf(formatNum(defaultPreset.bulletWeightGr)) }
    var sightHeight  by rememberSaveable { mutableStateOf("%.2f".fmt(defaultPreset.sightHeightIn)) }
    var vitalZone    by rememberSaveable { mutableStateOf("%.1f".fmt(defaultPreset.vitalZoneIn)) }
    var dragModel    by rememberSaveable { mutableStateOf(defaultPreset.dragModel) }

    // Preset selection is stored by name ("" = Custom) so it survives config
    // changes without needing the data class itself to be Bundle-friendly.
    var selectedPresetName by rememberSaveable { mutableStateOf(defaultPreset.name) }
    val selectedPreset = remember(selectedPresetName) {
        Ballistics.PRESETS.find { it.name == selectedPresetName }
    }
    // Name typed for a Custom load; labels the DOPE chart, session and file names.
    // Left blank, a Custom load is called DEFAULT_CUSTOM_NAME.
    var customName by rememberSaveable { mutableStateOf("") }

    // Atmospheric inputs (defaults = Parma, Idaho conditions)
    var altitude     by rememberSaveable { mutableStateOf("2231") }
    var temperature  by rememberSaveable { mutableStateOf("70") }
    var humidity     by rememberSaveable { mutableStateOf("25") }
    var windSpeed    by rememberSaveable { mutableStateOf("0") }
    var headwind     by rememberSaveable { mutableStateOf("0") }   // + = headwind, − = tailwind

    var tableStart   by rememberSaveable { mutableStateOf("0") }
    var tableEnd     by rememberSaveable { mutableStateOf("500") }
    var tableStep    by rememberSaveable { mutableStateOf("50") }
    var dopeTitle    by rememberSaveable { mutableStateOf("MPBR DOPE CARD") }
    var dopeNotes    by rememberSaveable { mutableStateOf("") }

    var targetDistEnabled   by rememberSaveable { mutableStateOf(false) }
    var targetDistYards     by rememberSaveable { mutableStateOf("100") }
    var targetOnlyCallout   by rememberSaveable { mutableStateOf(false) }

    // The result itself isn't Bundle-saveable (and recomputing takes ~ms), so
    // across a config change we just remember *that* there was one and rerun
    // calculate() — see the LaunchedEffect below applySession().
    var result     by remember { mutableStateOf<Ballistics.MpbrResult?>(null) }
    var hadResult  by rememberSaveable { mutableStateOf(false) }
    var calcInputs by remember { mutableStateOf<CalcInputs?>(null) }

    val targetRow: Ballistics.TrajectoryRow? = remember(result, targetDistEnabled, targetDistYards, calcInputs) {
        if (!targetDistEnabled) return@remember null
        val r    = result ?: return@remember null
        val dist = targetDistYards.toIntOrNull() ?: return@remember null
        if (dist <= 0 || dist > 2000) return@remember null
        Ballistics.trajectoryAt(r.rawTrajectory, dist, calcInputs?.bulletWeightGr ?: 0.0)
    }
    var error  by remember { mutableStateOf<String?>(null) }
    // Transient (deliberately not saveable): true while calculateMpbr runs on a
    // background dispatcher. Gates the Calculate button against double-launch.
    var calculating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val sessionStore = remember(platform) { SessionStore(platform) }
    // Transient messages: native on Android (Toast), snackbar where the platform has none (iOS).
    val snackbar = remember { SnackbarHostState() }
    fun showMessage(text: String) {
        if (!platform.showMessage(text)) scope.launch { snackbar.showSnackbar(text) }
    }

    // Reticle selection is stored by name ("" = None), same reasoning as presets.
    var selectedReticleName by rememberSaveable { mutableStateOf("") }
    val selectedReticle = remember(selectedReticleName) {
        Ballistics.RETICLE_PRESETS.find { it.name == selectedReticleName }
    }
    // Current scope magnification, only used/shown for SFP reticles (sfpMagnification > 0).
    // Defaults to the reticle's calibrated magnification when a new SFP reticle is picked.
    var currentMag by rememberSaveable { mutableStateOf("") }

    val showSaveDialog   = rememberSaveable { mutableStateOf(false) }
    val showLoadDialog   = rememberSaveable { mutableStateOf(false) }
    val showRenameDialog = rememberSaveable { mutableStateOf(false) }
    var saveDialogName   by rememberSaveable { mutableStateOf("") }
    var renameTarget     by rememberSaveable { mutableStateOf("") }
    var renameText       by rememberSaveable { mutableStateOf("") }
    var loadedSessions   by remember { mutableStateOf(listOf<SessionData>()) }

    // (Re)load the session list whenever the Load dialog opens — including when
    // it reopens after a configuration change, when the plain `remember` list
    // above has been reset to empty.
    LaunchedEffect(showLoadDialog.value) {
        if (showLoadDialog.value) loadedSessions = sessionStore.load()
    }

    var metricMode by rememberSaveable { mutableStateOf(false) }

    // Display an imperial string in metric units (no-op when metricMode is false).
    // fmt() always writes a '.' decimal separator, which the parse-back path
    // (toDoubleOrNull in fromMetric/calculate) requires regardless of device locale.
    fun toMetric(s: String, pattern: String = "%.1f", convert: (Double) -> Double): String =
        if (metricMode) s.toDoubleOrNull()?.let { pattern.fmt(convert(it)) } ?: s else s

    // Convert metric user input back to imperial for storage (no-op when metricMode is false)
    fun fromMetric(s: String, convert: (Double) -> Double): String =
        if (metricMode) s.toDoubleOrNull()?.let { formatNum(convert(it)) } ?: s else s

    // Same as fromMetric but rounds to integer (for yard fields parsed with toIntOrNull)
    fun fromMetricInt(s: String, convert: (Double) -> Double): String =
        if (metricMode) s.toDoubleOrNull()?.let { convert(it).roundToInt().toString() } ?: s else s

    // The load's display name: the preset's, or the user's own name for a Custom load.
    // Reads the state vars directly (not the derived selectedPreset), so it's current
    // even when called right after the selection changes, e.g. from applySession().
    fun ammoName(): String =
        Ballistics.PRESETS.find { it.name == selectedPresetName }?.name
            ?: customName.trim().ifEmpty { DEFAULT_CUSTOM_NAME }

    fun applyPreset(p: Ballistics.AmmoPreset) {
        selectedPresetName = p.name
        muzzleVel    = formatNum(p.muzzleVelocityFps)
        bc           = "%.3f".fmt(p.ballisticCoeff)
        bulletWeight = formatNum(p.bulletWeightGr)
        sightHeight  = "%.2f".fmt(p.sightHeightIn)
        vitalZone    = "%.1f".fmt(p.vitalZoneIn)
        dragModel    = p.dragModel
    }

    fun currentSession(name: String) = SessionData(
        name         = name,
        muzzleVel    = muzzleVel,
        bc           = bc,
        bulletWeight = bulletWeight,
        sightHeight  = sightHeight,
        vitalZone    = vitalZone,
        dragModel    = dragModel.name,
        presetName   = selectedPreset?.name,
        customName   = customName,
        altitude     = altitude,
        temperature  = temperature,
        humidity     = humidity,
        windSpeed    = windSpeed,
        headwind     = headwind,
        tableStart   = tableStart,
        tableEnd     = tableEnd,
        tableStep    = tableStep,
        dopeTitle    = dopeTitle,
        dopeNotes    = dopeNotes,
        reticleName  = selectedReticle?.name,
        currentMag   = currentMag,
        targetDistEnabled = targetDistEnabled,
        targetDistYards   = targetDistYards,
        targetOnlyCallout = targetOnlyCallout
    )

    fun calculate() {
        if (calculating) return
        error = null
        // Parse and validate synchronously so field errors surface immediately;
        // only the simulation itself moves off the main thread.
        val mv: Double; val b: Double; val bw: Double; val sh: Double; val vz: Double
        val alt: Double; val temp: Double; val hum: Double; val wind: Double; val hw: Double
        try {
            mv   = muzzleVel.toDouble()
            b    = bc.toDouble()
            bw   = bulletWeight.toDouble()
            sh   = sightHeight.toDouble()
            vz   = vitalZone.toDouble()
            alt  = altitude.toDouble()
            temp = temperature.toDouble()
            hum  = humidity.toDouble().coerceIn(0.0, 100.0)
            wind = windSpeed.toDoubleOrNull() ?: 0.0
            hw   = headwind.toDoubleOrNull() ?: 0.0
        } catch (_: NumberFormatException) {
            error  = "All fields must be numbers"
            result = null; calcInputs = null; hadResult = false
            return
        }
        val tMin  = (tableStart.toIntOrNull() ?: 0).coerceIn(0, 2000)
        val tMax  = (tableEnd.toIntOrNull()   ?: 500).coerceIn(0, 2000)
        val tStep = (tableStep.toIntOrNull()  ?: 50).coerceIn(1, 500)
        if (tMin >= tMax) {
            error  = "Table start must be less than table end"
            result = null; calcInputs = null; hadResult = false
            return
        }
        // Capture click-time values the coroutine needs; the button is disabled
        // while calculating, but capturing keeps the snapshot honest regardless.
        val model     = dragModel
        val ammoLabel = ammoName()
        calculating = true
        scope.launch {
            try {
                val res = withContext(Dispatchers.Default) {
                    Ballistics.calculateMpbr(
                        muzzleVelocity      = mv,
                        ballisticCoeff      = b,
                        sightHeightIn       = sh,
                        vitalZoneDiameterIn = vz,
                        bulletWeightGr      = bw,
                        dragModel           = model,
                        atmosphere          = Ballistics.Atmosphere(alt, temp, hum),
                        windSpeedMph        = wind,
                        headwindMph         = hw,
                        tableStepYards      = tStep,
                        tableMinYards       = tMin,
                        tableMaxYards       = tMax
                    )
                }
                result = res
                // Snapshot the inputs that produced this result so downstream output
                // (DOPE header, drift columns, target-row energy) can't drift out of
                // sync when the user edits fields without recalculating.
                calcInputs = CalcInputs(
                    ammoLabel      = ammoLabel,
                    altitudeFt     = alt,
                    temperatureF   = temp,
                    humidityPct    = hum,
                    windSpeedMph   = wind,
                    headwindMph    = hw,
                    vitalZoneIn    = vz,
                    bulletWeightGr = bw
                )
                hadResult = true
            } catch (e: IllegalArgumentException) {
                error  = e.message
                result = null; calcInputs = null; hadResult = false
            } finally {
                calculating = false
            }
        }
    }

    fun applySession(s: SessionData) {
        muzzleVel       = s.muzzleVel
        bc              = s.bc
        bulletWeight    = s.bulletWeight
        sightHeight     = s.sightHeight
        vitalZone       = s.vitalZone
        dragModel       = if (s.dragModel == "G7") Ballistics.DragModel.G7 else Ballistics.DragModel.G1
        selectedPresetName = s.presetName ?: ""
        customName      = s.customName
        altitude        = s.altitude
        temperature     = s.temperature
        humidity        = s.humidity
        windSpeed       = s.windSpeed
        headwind        = s.headwind
        tableStart      = s.tableStart
        tableEnd        = s.tableEnd
        tableStep       = s.tableStep
        dopeTitle       = s.dopeTitle
        dopeNotes       = s.dopeNotes
        // The derived selectedReticle val won't recompute until the next
        // composition, so resolve the restored reticle locally for the
        // magnification fallback. reticlePreset() also maps the names of
        // presets that have since been removed onto their replacements.
        val restoredReticle = Ballistics.reticlePreset(s.reticleName)
        selectedReticleName = restoredReticle?.name ?: ""
        currentMag      = s.currentMag.ifEmpty {
            restoredReticle?.let { if (it.sfpMagnification > 0.0) formatNum(it.sfpMagnification) else "" } ?: ""
        }
        targetDistEnabled = s.targetDistEnabled
        targetDistYards   = s.targetDistYards
        targetOnlyCallout = s.targetOnlyCallout
        calculate()
    }

    // After a configuration change (rotation, resize, …) the saveable inputs
    // come back but the result object doesn't — recompute it if there was one.
    LaunchedEffect(Unit) {
        if (hadResult && result == null) calculate()
    }

    // Tapping any blank area clears focus, which hides the keyboard. iOS's number pad
    // has no Done/return key and Compose doesn't dismiss on outside taps by itself,
    // so without this the keyboard could not be closed (and covered Calculate).
    // Buttons, fields and menus consume their own taps, so they never reach this.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Outside the scroll, so content stops below the status bar instead of
                // scrolling underneath the clock and icons.
                .statusBarsPadding()
                // Shrink the scroll viewport above the on-screen keyboard so every
                // field and Calculate stay reachable while typing.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Maximum Point Blank Range",
                    style    = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    saveDialogName = buildSessionName(ammoName())
                    showSaveDialog.value = true
                }) {
                    Icon(MpbrIcons.Save, contentDescription = "Save session")
                }
                IconButton(onClick = { showLoadDialog.value = true }) {
                    Icon(MpbrIcons.FolderOpen, contentDescription = "Load session")
                }
            }

            // ---- Ammunition preset ----
            SectionLabel("Ammunition", onSecret = { platform.playGunshot() })
            AmmoPresetDropdown(
                selected = selectedPreset,
                presets  = Ballistics.PRESETS,
                onSelect = { picked ->
                    if (picked == null) selectedPresetName = "" else applyPreset(picked)
                }
            )
            if (selectedPreset == null) {
                OutlinedTextField(
                    value         = customName,
                    onValueChange = { customName = it },
                    label         = { Text("Load Name") },
                    placeholder   = { Text(DEFAULT_CUSTOM_NAME) },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
            }

            // ---- Drag model selector ----
            SectionLabel("Drag Model")
            Row(
                modifier              = Modifier.fillMaxWidth(),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = dragModel == Ballistics.DragModel.G1,
                        onClick  = { dragModel = Ballistics.DragModel.G1; selectedPresetName = "" },
                        label    = { Text("G1") }
                    )
                    FilterChip(
                        selected = dragModel == Ballistics.DragModel.G7,
                        onClick  = { dragModel = Ballistics.DragModel.G7; selectedPresetName = "" },
                        label    = { Text("G7") }
                    )
                }
                FilterChip(
                    selected = false,
                    onClick  = { metricMode = !metricMode },
                    label    = { Text(if (metricMode) "Metric" else "Not Metric") }
                )
            }

            // ---- Reticle (shapes the DOPE chart illustration) ----
            SectionLabel("Reticle")
            ReticleDropdown(
                selected = selectedReticle,
                onSelect = { picked ->
                    selectedReticleName = picked?.name ?: ""
                    currentMag = if (picked != null && picked.sfpMagnification > 0.0)
                        formatNum(picked.sfpMagnification) else ""
                }
            )
            selectedReticle?.let { reticle ->
                if (reticle.sfpMagnification > 0.0) {
                    NumberField(
                        "Current Magnification (${formatNum(reticle.sfpMagnification)}× calibrated)",
                        currentMag,
                        Modifier.fillMaxWidth()
                    ) { v -> currentMag = v }
                }
            }
            // Scales holdover/drift callout positions onto the fixed-size etched reticle when the
            // user isn't at the SFP-calibrated magnification. 1.0 for FFP/always-accurate reticles.
            val magFactor = selectedReticle?.let { reticle ->
                if (reticle.sfpMagnification > 0.0)
                    (currentMag.toDoubleOrNull() ?: reticle.sfpMagnification) / reticle.sfpMagnification
                else 1.0
            } ?: 1.0

            // ---- Bullet & sight ----
            SectionLabel("Bullet & Sight")
            // Editing these keeps the selected load; each field's Default button
            // lights up once its value differs from the load's and restores it.
            val preset = selectedPreset
            DefaultableField(
                if (metricMode) "Muzzle Velocity (m/s)" else "Muzzle Velocity (fps)",
                toMetric(muzzleVel) { it * Units.FT_TO_M },
                presetValue = preset?.muzzleVelocityFps, current = muzzleVel,
                onDefault = { muzzleVel = formatNum(preset!!.muzzleVelocityFps) }
            ) { v -> muzzleVel = fromMetric(v) { it / Units.FT_TO_M } }
            DefaultableField(
                "Ballistic Coefficient", bc,
                presetValue = preset?.ballisticCoeff, current = bc,
                onDefault = { bc = "%.3f".fmt(preset!!.ballisticCoeff) }
            ) { v -> bc = v }
            DefaultableField(
                "Bullet Weight (gr)", bulletWeight,
                presetValue = preset?.bulletWeightGr, current = bulletWeight,
                onDefault = { bulletWeight = formatNum(preset!!.bulletWeightGr) }
            ) { v -> bulletWeight = v }
            DefaultableField(
                if (metricMode) "Sight Height over Bore (mm)" else "Sight Height over Bore (in)",
                toMetric(sightHeight) { it * Units.IN_TO_MM },
                presetValue = preset?.sightHeightIn, current = sightHeight,
                onDefault = { sightHeight = "%.2f".fmt(preset!!.sightHeightIn) }
            ) { v -> sightHeight = fromMetric(v) { it / Units.IN_TO_MM } }
            DefaultableField(
                if (metricMode) "Vital Zone Diameter (cm)" else "Vital Zone Diameter (in)",
                toMetric(vitalZone) { it * Units.IN_TO_CM },
                presetValue = preset?.vitalZoneIn, current = vitalZone,
                onDefault = { vitalZone = "%.1f".fmt(preset!!.vitalZoneIn) }
            ) { v -> vitalZone = fromMetric(v) { it / Units.IN_TO_CM } }

            // ---- Atmosphere ----
            SectionLabel("Atmosphere")
            NumberField(
                if (metricMode) "Altitude (m)" else "Altitude (ft)",
                toMetric(altitude, "%.0f") { it * Units.FT_TO_M },
                Modifier.fillMaxWidth()
            ) { v -> altitude = fromMetric(v) { it / Units.FT_TO_M } }
            NumberField(
                if (metricMode) "Temperature (°C)" else "Temperature (°F)",
                toMetric(temperature) { (it - 32.0) * 5.0 / 9.0 },
                Modifier.fillMaxWidth(),
                allowNegative = true
            ) { v -> temperature = fromMetric(v) { it * 9.0 / 5.0 + 32.0 } }
            NumberField("Humidity (%)", humidity, Modifier.fillMaxWidth()) { humidity = it }
            NumberField(
                if (metricMode) "Crosswind (km/h, + L→R / − R→L)" else "Crosswind (mph, + L→R / − R→L)",
                toMetric(windSpeed) { it * Units.MPH_TO_KMH },
                Modifier.fillMaxWidth(),
                allowNegative = true
            ) { v -> windSpeed = fromMetric(v) { it / Units.MPH_TO_KMH } }
            NumberField(
                if (metricMode) "Headwind (km/h, + head / − tail)" else "Headwind (mph, + head / − tail)",
                toMetric(headwind) { it * Units.MPH_TO_KMH },
                Modifier.fillMaxWidth(),
                allowNegative = true
            ) { v -> headwind = fromMetric(v) { it / Units.MPH_TO_KMH } }

            // ---- Trajectory table range ----
            SectionLabel("Trajectory Table")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(
                    if (metricMode) "Start (m)" else "Start (yd)",
                    toMetric(tableStart, "%.0f") { it * Units.YD_TO_M },
                    Modifier.weight(1f),
                    intOnly = true
                ) { v -> tableStart = fromMetricInt(v) { it / Units.YD_TO_M } }
                NumberField(
                    if (metricMode) "Step (m)" else "Step (yd)",
                    toMetric(tableStep, "%.0f") { it * Units.YD_TO_M },
                    Modifier.weight(1f),
                    intOnly = true
                ) { v -> tableStep = fromMetricInt(v) { it / Units.YD_TO_M } }
                NumberField(
                    if (metricMode) "End (m)" else "End (yd)",
                    toMetric(tableEnd, "%.0f") { it * Units.YD_TO_M },
                    Modifier.weight(1f),
                    intOnly = true
                ) { v -> tableEnd = fromMetricInt(v) { it / Units.YD_TO_M } }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = targetDistEnabled,
                    onCheckedChange = { targetDistEnabled = it }
                )
                Text(
                    if (metricMode) "Target distance (m)" else "Target distance (yd)",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.weight(1f))
                if (targetDistEnabled) {
                    OutlinedTextField(
                        value         = targetDistYards,
                        onValueChange = { targetDistYards = it.filter { c -> c.isDigit() } },
                        singleLine    = true,
                        modifier      = Modifier.width(110.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            }

            if (targetDistEnabled && selectedReticle != null && result != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = targetOnlyCallout,
                        onCheckedChange = { targetOnlyCallout = it }
                    )
                    Text("Show target distance only on reticle", style = MaterialTheme.typography.bodyMedium)
                }
            }

            Button(
                onClick  = { calculate() },
                enabled  = !calculating,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (calculating) "Calculating…" else "Calculate") }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            result?.let { r ->
                ResultsSummaryCard(
                    r            = r,
                    metricMode   = metricMode,
                    targetRow    = if (targetDistEnabled) targetRow else null,
                    targetDistYards = targetDistYards
                )

                // Reticle illustration (on-screen) when a reticle is selected
                selectedReticle?.let { reticle ->
                    val reticleBmp = remember(r, reticle, targetOnlyCallout, targetRow, targetDistEnabled, magFactor) {
                        val filterRow = if (targetDistEnabled && targetOnlyCallout) targetRow else null
                        renderImage { renderReticle(it, r, reticle, filterRow, magFactor) }
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            bitmap             = reticleBmp,
                            contentDescription = null,
                            contentScale       = ContentScale.FillWidth,
                            modifier           = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (r.trajectoryTable.isNotEmpty()) {
                    TrajectoryTableCard(
                        rows       = r.trajectoryTable,
                        showEnergy = r.energyAtNearZeroFtLb > 0.0,
                        // Wind from the snapshot, not the live field: editing the wind
                        // field without recalculating must not hide/show drift columns
                        // for a trajectory computed under different wind.
                        showDrift  = (calcInputs?.windSpeedMph ?: 0.0) != 0.0,
                        showMoa    = selectedReticle == null || selectedReticle.unit == Ballistics.ReticleUnit.MOA,
                        showMil    = selectedReticle == null || selectedReticle.unit == Ballistics.ReticleUnit.MIL,
                        metricMode = metricMode
                    )
                }

                OutlinedTextField(
                    value         = dopeTitle,
                    onValueChange = { dopeTitle = it },
                    label         = { Text("DOPE Card Title") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value         = dopeNotes,
                    onValueChange = { dopeNotes = it },
                    label         = { Text("Notes / Turret Adjustments") },
                    minLines      = 3,
                    modifier      = Modifier.fillMaxWidth()
                )

                // Both export buttons build the identical chart from the inputs
                // snapshotted at Calculate time (title/notes/reticle stay live —
                // they're presentation choices, not trajectory inputs).
                val ins = calcInputs
                val chartLabel = ins?.ammoLabel ?: ammoName()
                // Page 1 is the DOPE card; SFP reticles add a holdovers-by-magnification page.
                fun buildChart(): List<ImageBitmap> = listOfNotNull(renderImage { newCanvas -> renderDopeChart(
                    newCanvas, nowLocal().isoDate(),
                    r, chartLabel,
                    ins?.altitudeFt   ?: 0.0,
                    ins?.temperatureF ?: 59.0,
                    ins?.humidityPct  ?: 0.0,
                    ins?.windSpeedMph ?: 0.0,
                    ins?.vitalZoneIn  ?: 6.0,
                    r.energyAtNearZeroFtLb > 0.0,
                    (ins?.windSpeedMph ?: 0.0) != 0.0,
                    selectedReticle,
                    dopeTitle,
                    metricMode,
                    dopeNotes,
                    magFactor,
                    headwindMph = ins?.headwindMph ?: 0.0
                ) }, selectedReticle?.takeIf { it.sfpMagnification > 0.0 && it.sfpMinMagnification > 0.0 }?.let { ret ->
                    renderImage { newCanvas ->
                        // Same range colors as page 1 and the on-screen card, which default to
                        // dopeChartRangeColors at the current magnification.
                        renderSfpMagnificationPage(newCanvas, nowLocal().isoDate(), r, ret, chartLabel,
                            rangeColors = dopeChartRangeColors(r, ret, magFactor))
                    }
                })

                Button(
                    onClick  = { platform.saveChart(buildChart(), chartLabel) { showMessage(it) } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save DOPE Chart") }

                Button(
                    onClick  = { platform.shareChart(buildChart(), chartLabel) { showMessage(it) } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Share DOPE Chart") }

                Button(
                    onClick  = { platform.printChart(buildChart(), "MPBR DOPE Chart — $chartLabel") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Print DOPE Chart") }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    if (showSaveDialog.value) {
        SaveSessionDialog(
            name         = saveDialogName,
            onNameChange = { saveDialogName = it },
            onSave       = {
                sessionStore.save(currentSession(saveDialogName.trim()))
                showSaveDialog.value = false
            },
            onDismiss    = { showSaveDialog.value = false }
        )
    }

    if (showLoadDialog.value) {
        LoadSessionDialog(
            sessions  = loadedSessions,
            onLoad    = { applySession(it); showLoadDialog.value = false },
            onRename  = {
                renameTarget = it.name
                renameText   = it.name
                showRenameDialog.value = true
            },
            onDelete  = {
                sessionStore.delete(it.name)
                loadedSessions = sessionStore.load()
            },
            onDismiss = { showLoadDialog.value = false }
        )
    }

    if (showRenameDialog.value) {
        RenameSessionDialog(
            currentName  = renameTarget,
            text         = renameText,
            onTextChange = { renameText = it },
            onRename     = {
                sessionStore.rename(renameTarget, renameText.trim())
                loadedSessions = sessionStore.load()
                showRenameDialog.value = false
            },
            onDismiss    = { showRenameDialog.value = false }
        )
    }
}

@Composable
private fun SaveSessionDialog(
    name: String,
    onNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title   = { Text("Save Session") },
        text    = {
            OutlinedTextField(
                value         = name,
                onValueChange = onNameChange,
                label         = { Text("Session name") },
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onSave() },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun LoadSessionDialog(
    sessions: List<SessionData>,
    onLoad: (SessionData) -> Unit,
    onRename: (SessionData) -> Unit,
    onDelete: (SessionData) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title   = { Text("Load Session") },
        text    = {
            if (sessions.isEmpty()) {
                Text("No saved sessions yet.")
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    for (s in sessions) {
                        Row(
                            modifier          = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick  = { onLoad(s) },
                                modifier = Modifier.weight(1f)
                            ) { Text(s.name) }
                            IconButton(onClick = { onRename(s) }) {
                                Icon(
                                    MpbrIcons.Edit,
                                    contentDescription = "Rename",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            TextButton(onClick = { onDelete(s) }) { Text("✕") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun RenameSessionDialog(
    currentName: String,
    text: String,
    onTextChange: (String) -> Unit,
    onRename: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title   = { Text("Rename Session") },
        text    = {
            OutlinedTextField(
                value         = text,
                onValueChange = onTextChange,
                label         = { Text("Name") },
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank() && text.trim() != currentName,
                onClick = onRename
            ) { Text("Rename") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * The post-calculation summary card: zeros, MPBR, ordinate, velocities/energies,
 * bore angle, and the optional target-distance block ([targetRow] non-null).
 */
@Composable
private fun ResultsSummaryCard(
    r: Ballistics.MpbrResult,
    metricMode: Boolean,
    targetRow: Ballistics.TrajectoryRow?,
    targetDistYards: String
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Results", style = MaterialTheme.typography.titleLarge)
            if (metricMode) {
                ResultRow("Near Zero", "%.0f m".fmt(r.nearZeroYards * Units.YD_TO_M))
                ResultRow("Far Zero",  "%.0f m".fmt(r.farZeroYards  * Units.YD_TO_M))
                ResultRow("Max Ordinate", "%.2f cm @ %.0f m".fmt(r.maxOrdinateInches * Units.IN_TO_CM, r.maxOrdinateRangeYards * Units.YD_TO_M))
                if (r.energyAtMuzzleFtLb > 0.0)
                    ResultRow("Muzzle Energy", "%.0f J".fmt(r.energyAtMuzzleFtLb * Units.FTLB_TO_J))
                ResultRow("Maximum Point Blank Range", "%.0f m".fmt(r.mpbrYards * Units.YD_TO_M))
                if (r.energyAtMpbrFtLb > 0.0)
                    ResultRow("Energy at MPBR", "%.0f J".fmt(r.energyAtMpbrFtLb * Units.FTLB_TO_J))
                ResultRow("Velocity at Near Zero", "%.0f m/s".fmt(r.velocityAtNearZeroFps * Units.FT_TO_M))
                if (r.energyAtNearZeroFtLb > 0.0)
                    ResultRow("Energy at Near Zero", "%.0f J".fmt(r.energyAtNearZeroFtLb * Units.FTLB_TO_J))
                ResultRow("Velocity at Far Zero",  "%.0f m/s".fmt(r.velocityAtFarZeroFps * Units.FT_TO_M))
                if (r.energyAtFarZeroFtLb > 0.0)
                    ResultRow("Energy at Far Zero", "%.0f J".fmt(r.energyAtFarZeroFtLb * Units.FTLB_TO_J))
            } else {
                ResultRow("Near Zero", "%.0f yd".fmt(r.nearZeroYards))
                ResultRow("Far Zero",  "%.0f yd".fmt(r.farZeroYards))
                ResultRow("Max Ordinate", "%.2f in @ %.0f yd".fmt(r.maxOrdinateInches, r.maxOrdinateRangeYards))
                if (r.energyAtMuzzleFtLb > 0.0)
                    ResultRow("Muzzle Energy", "%.0f ft·lb".fmt(r.energyAtMuzzleFtLb))
                ResultRow("Maximum Point Blank Range", "%.0f yd".fmt(r.mpbrYards))
                if (r.energyAtMpbrFtLb > 0.0)
                    ResultRow("Energy at MPBR", "%.0f ft·lb".fmt(r.energyAtMpbrFtLb))
                ResultRow("Velocity at Near Zero", "%.0f fps".fmt(r.velocityAtNearZeroFps))
                if (r.energyAtNearZeroFtLb > 0.0)
                    ResultRow("Energy at Near Zero", "%.0f ft·lb".fmt(r.energyAtNearZeroFtLb))
                ResultRow("Velocity at Far Zero",  "%.0f fps".fmt(r.velocityAtFarZeroFps))
                if (r.energyAtFarZeroFtLb > 0.0)
                    ResultRow("Energy at Far Zero", "%.0f ft·lb".fmt(r.energyAtFarZeroFtLb))
            }
            ResultRow("Bore Angle Above LOS", "%.2f MOA".fmt(r.boreAngleMoa))
            if (targetRow != null) {
                val tDist  = targetDistYards.toIntOrNull() ?: 0
                val tLabel = if (metricMode) "%.0f m".fmt(tDist * Units.YD_TO_M) else "$tDist yd"
                HorizontalDivider()
                ResultRow("Drop @ $tLabel",
                    if (metricMode) "%.2f cm".fmt(targetRow.dropInches * Units.IN_TO_CM)
                    else           "%.2f in".fmt(targetRow.dropInches))
                ResultRow("Holdover @ $tLabel",
                    "%.1f MOA  /  %.2f MIL".fmt(targetRow.holdoverMoa, targetRow.holdoverMil))
                ResultRow("Velocity @ $tLabel",
                    if (metricMode) "%.0f m/s".fmt(targetRow.velocityFps * Units.FT_TO_M)
                    else            "%.0f fps".fmt(targetRow.velocityFps))
                if (targetRow.energyFtLb > 0.0)
                    ResultRow("Energy @ $tLabel",
                        if (metricMode) "%.0f J".fmt(targetRow.energyFtLb * Units.FTLB_TO_J)
                        else            "%.0f ft·lb".fmt(targetRow.energyFtLb))
            }
        }
    }
}

@Composable
private fun TrajectoryTableCard(
    rows: List<Ballistics.TrajectoryRow>,
    showEnergy: Boolean,
    showDrift: Boolean,
    showMoa: Boolean = true,
    showMil: Boolean = true,
    metricMode: Boolean = false
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Trajectory Table", style = MaterialTheme.typography.titleLarge)

            val header = buildList {
                add(if (metricMode) "Rng (m)" else "Range")
                add(if (metricMode) "Drop (cm)" else "Drop")
                if (showMoa) add("MOA")
                if (showMil) add("MIL")
                if (showDrift) {
                    if (showMoa) add("W.MOA")
                    if (showMil) add("W.MIL")
                }
                add(if (metricMode) "Vel (m/s)" else "Vel")
                if (showEnergy) add(if (metricMode) "E (J)" else "Energy")
            }
            TrajRow(cells = header, style = MaterialTheme.typography.labelMedium, bold = true)
            HorizontalDivider()

            for (row in rows) {
                val cells = buildList {
                    add(if (metricMode) "%.0f m".fmt(row.rangeYards * Units.YD_TO_M) else "${row.rangeYards} yd")
                    add(if (metricMode) "%.1f cm".fmt(row.dropInches * Units.IN_TO_CM)  else "%.1f in".fmt(row.dropInches))
                    if (showMoa) add("%.1f".fmt(row.holdoverMoa))
                    if (showMil) add("%.2f".fmt(row.holdoverMil))
                    if (showDrift) {
                        if (showMoa) add("%.1f".fmt(row.driftMoa))
                        if (showMil) add("%.2f".fmt(row.driftMil))
                    }
                    add(if (metricMode) "%.0f".fmt(row.velocityFps * Units.FT_TO_M) else "%.0f fps".fmt(row.velocityFps))
                    if (showEnergy) add(if (metricMode) "%.0f".fmt(row.energyFtLb * Units.FTLB_TO_J) else "%.0f ft·lb".fmt(row.energyFtLb))
                }
                TrajRow(cells = cells, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun TrajRow(
    cells: List<String>,
    style: androidx.compose.ui.text.TextStyle,
    bold: Boolean = false,
    highlight: Boolean = false
) {
    val bg = if (highlight) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        for (c in cells) {
            Text(
                text       = c,
                style      = style,
                fontWeight = if (bold || highlight) androidx.compose.ui.text.font.FontWeight.Bold else null,
                modifier   = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String, onSecret: (() -> Unit)? = null) {
    var tapCount by remember { mutableIntStateOf(0) }
    var firstTap by remember { mutableStateOf<TimeMark?>(null) }
    val mod = if (onSecret != null) Modifier.clickable {
        val first = firstTap
        if (tapCount == 0 || first == null || first.elapsedNow() > 2.seconds) {
            tapCount = 1; firstTap = TimeSource.Monotonic.markNow()
        } else if (++tapCount >= 5) {
            tapCount = 0; onSecret()
        }
    } else Modifier
    Column(modifier = mod, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        HorizontalDivider()
    }
}

private fun filterDecimalInput(v: String, allowNegative: Boolean): String {
    val negative = allowNegative && v.startsWith("-")
    val raw = v.removePrefix("-").filter { it.isDigit() || it == '.' }
    val dotIdx = raw.indexOf('.')
    val cleaned = if (dotIdx < 0) raw
                  else raw.substring(0, dotIdx + 1) + raw.substring(dotIdx + 1).filter { it.isDigit() }
    return if (negative) "-$cleaned" else cleaned
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NumberField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    intOnly: Boolean = false,
    allowNegative: Boolean = false,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value           = value,
        onValueChange   = { v ->
            onChange(when {
                intOnly -> v.filter { it.isDigit() }
                else    -> filterDecimalInput(v, allowNegative)
            })
        },
        label           = { Text(label) },
        singleLine      = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (intOnly) KeyboardType.Number else KeyboardType.Decimal),
        modifier        = modifier
    )
}

/**
 * A [NumberField] with a "Default" button beside it, for inputs a preset fills in.
 * [presetValue] is the selected preset's value (null = Custom: no button); [current]
 * is the stored (imperial) text. The button is enabled only while they differ.
 */
@Composable
private fun DefaultableField(
    label: String,
    value: String,
    presetValue: Double?,
    current: String,
    onDefault: () -> Unit,
    onChange: (String) -> Unit
) {
    Row(
        modifier              = Modifier.fillMaxWidth(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NumberField(label, value, Modifier.weight(1f), onChange = onChange)
        if (presetValue != null) {
            val v = current.toDoubleOrNull()
            val changed = v == null || abs(v - presetValue) > 1e-9 * maxOf(1.0, abs(presetValue))
            FilledTonalButton(
                onClick  = onDefault,
                enabled  = changed,
                modifier = Modifier.padding(top = 8.dp)   // line up with the field box below its label
            ) { Text("Default") }
        }
    }
}

@Composable
private fun ResultRow(label: String, value: String) {
    Row(
        modifier              = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun categoryLabel(c: Ballistics.AmmoCategory): String = when (c) {
    Ballistics.AmmoCategory.RIFLE   -> "Rifle"
    Ballistics.AmmoCategory.RIMFIRE -> "Rimfire"
    Ballistics.AmmoCategory.PISTOL  -> "Pistol"
    Ballistics.AmmoCategory.SHOTGUN -> "Shotgun"
}

private fun categoryColor(c: Ballistics.AmmoCategory): Color = when (c) {
    Ballistics.AmmoCategory.RIFLE   -> Color(0x334CAF50)
    Ballistics.AmmoCategory.RIMFIRE -> Color(0x332196F3)
    Ballistics.AmmoCategory.PISTOL  -> Color(0x33FF9800)
    Ballistics.AmmoCategory.SHOTGUN -> Color(0x339C27B0)
}

/**
 * Three-step cascading picker (Type → Caliber → Load) instead of one flat
 * 300+ item list. Each step is a short, plain (non-editable) dropdown, so
 * there's no combined typing+popup focus fight to worry about.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AmmoPresetDropdown(
    selected: Ballistics.AmmoPreset?,
    presets: List<Ballistics.AmmoPreset>,
    onSelect: (Ballistics.AmmoPreset?) -> Unit
) {
    var category by remember { mutableStateOf(selected?.category) }
    var caliber  by remember { mutableStateOf(selected?.caliber) }

    // Keep the pickers in sync when the selection changes from outside
    // (preset picked, session loaded, or a manual edit reset it to Custom).
    LaunchedEffect(selected) {
        category = selected?.category
        caliber  = selected?.caliber
    }

    val calibersInCategory = remember(presets, category) {
        val c = category ?: return@remember emptyList()
        presets.filter { it.category == c }.map { it.caliber }.distinct()
    }
    val loadsInCaliber = remember(presets, category, caliber) {
        val c = category; val cal = caliber
        if (c == null || cal == null) emptyList()
        else presets.filter { it.category == c && it.caliber == cal }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SimpleDropdown(
            label    = "Type",
            display  = category?.let(::categoryLabel) ?: "Custom",
            options  = Ballistics.AmmoCategory.entries.map(::categoryLabel) + "Custom",
            onPick   = { label ->
                if (label == "Custom") {
                    category = null; caliber = null; onSelect(null)
                } else {
                    category = Ballistics.AmmoCategory.entries.first { categoryLabel(it) == label }
                    caliber = null
                }
            }
        )
        if (category != null) {
            SimpleDropdown(
                label   = "Caliber",
                display = caliber ?: "Select…",
                options = calibersInCategory,
                onPick  = { caliber = it }
            )
        }
        if (category != null && caliber != null) {
            SimpleDropdown(
                label    = "Load",
                display  = selected?.takeIf { it.category == category && it.caliber == caliber }?.name ?: "Select…",
                options  = loadsInCaliber.map { it.name },
                onPick   = { name -> onSelect(loadsInCaliber.first { it.name == name }) },
                itemColor = category?.let(::categoryColor)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleDropdown(
    label: String,
    display: String,
    options: List<String>,
    onPick: (String) -> Unit,
    itemColor: Color? = null
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded         = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value         = display,
            onValueChange = {},
            readOnly      = true,
            singleLine    = true,
            label         = { Text(label) },
            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier      = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded         = expanded,
            onDismissRequest = { expanded = false }
        ) {
            for (opt in options) {
                DropdownMenuItem(
                    text     = { Text(opt) },
                    onClick  = { onPick(opt); expanded = false },
                    modifier = itemColor?.let { Modifier.background(it) } ?: Modifier
                )
            }
        }
    }
}

/**
 * Cascading picker (Vendor → Reticle → Version), the reticle counterpart of
 * [AmmoPresetDropdown]. Reticle is the reticle type as its maker names it; Version tells
 * presets of one type apart (unit and focal plane — a scope model only where the same
 * reticle differs between scopes). A step with a single answer is filled in, so most
 * reticles take two picks.
 */
@Composable
private fun ReticleDropdown(
    selected: Ballistics.ReticlePreset?,
    onSelect: (Ballistics.ReticlePreset?) -> Unit
) {
    val presets = Ballistics.RETICLE_PRESETS
    var vendor by remember { mutableStateOf(selected?.vendor) }
    var model  by remember { mutableStateOf(selected?.model) }

    // Keep the pickers in sync when the selection changes from outside (session loaded).
    LaunchedEffect(selected) {
        vendor = selected?.vendor
        model  = selected?.model
    }

    fun modelsOf(v: String?) = presets.filter { it.vendor == v }.map { it.model }.distinct()
    val modelsOfVendor = remember(vendor) { modelsOf(vendor).sortedBy { it.lowercase() } }
    val versionsOfModel = remember(vendor, model) {
        presets.filter { it.vendor == vendor && it.model == model }
    }
    fun pickModel(v: String, m: String) {
        model = m
        presets.singleOrNull { it.vendor == v && it.model == m }?.let(onSelect)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SimpleDropdown(
            label   = "Vendor",
            display = vendor ?: "None",
            options = listOf("None") + Ballistics.RETICLE_VENDORS,
            onPick  = { picked ->
                if (picked == "None") {
                    vendor = null; model = null; onSelect(null)
                } else if (picked != vendor) {
                    vendor = picked; model = null
                    modelsOf(picked).singleOrNull()?.let { pickModel(picked, it) }
                }
            }
        )
        val v = vendor
        if (v != null) {
            SimpleDropdown(
                label   = "Reticle",
                display = model ?: "Select…",
                options = modelsOfVendor,
                onPick  = { pickModel(v, it) }
            )
        }
        if (v != null && model != null) {
            SimpleDropdown(
                label   = "Version",
                display = selected?.takeIf { it.vendor == v && it.model == model }?.version ?: "Select…",
                options = versionsOfModel.map { it.version },
                onPick  = { picked -> onSelect(versionsOfModel.first { it.version == picked }) }
            )
        }
    }
}
