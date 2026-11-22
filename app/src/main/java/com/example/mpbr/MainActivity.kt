package com.example.mpbr

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.print.PrintHelper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color    = MaterialTheme.colorScheme.background
                ) { MpbrScreen() }
            }
        }
    }
}

/**
 * Inputs captured at the moment Calculate ran, so everything derived from a
 * result (DOPE chart header, drift-column visibility, target-distance energy)
 * describes the conditions that actually produced it — not whatever the user
 * has typed into the fields since. Humidity arrives here already clamped.
 */
/**
 * Imperial → metric conversion factors used throughout the UI and DOPE chart.
 * Internal state and Ballistics.kt are always imperial; these apply only at
 * display/parse boundaries when metric mode is on.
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

@Composable
fun MpbrScreen() {
    val defaultPreset = Ballistics.PRESETS.firstOrNull { it.name.startsWith("M80") }
        ?: Ballistics.PRESETS.first()

    // All user inputs use rememberSaveable so rotation / split-screen resize /
    // any other configuration change doesn't wipe the form.
    var muzzleVel    by rememberSaveable { mutableStateOf(formatNum(defaultPreset.muzzleVelocityFps)) }
    var bc           by rememberSaveable { mutableStateOf("%.3f".format(Locale.US, defaultPreset.ballisticCoeff)) }
    var bulletWeight by rememberSaveable { mutableStateOf(formatNum(defaultPreset.bulletWeightGr)) }
    var sightHeight  by rememberSaveable { mutableStateOf("%.2f".format(Locale.US, defaultPreset.sightHeightIn)) }
    var vitalZone    by rememberSaveable { mutableStateOf("%.1f".format(Locale.US, defaultPreset.vitalZoneIn)) }
    var dragModel    by rememberSaveable { mutableStateOf(defaultPreset.dragModel) }

    // Preset selection is stored by name ("" = Custom) so it survives config
    // changes without needing the data class itself to be Bundle-friendly.
    var selectedPresetName by rememberSaveable { mutableStateOf(defaultPreset.name) }
    val selectedPreset = remember(selectedPresetName) {
        Ballistics.PRESETS.find { it.name == selectedPresetName }
    }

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

    val context = LocalContext.current
    val onPermissionResult = remember { mutableStateOf<(Boolean) -> Unit>({}) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> onPermissionResult.value(granted) }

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
        if (showLoadDialog.value) loadedSessions = loadSessions(context)
    }

    var metricMode by rememberSaveable { mutableStateOf(false) }

    // Display an imperial string in metric units (no-op when metricMode is false).
    // Locale.US keeps the decimal separator a '.', which the parse-back path
    // (toDoubleOrNull in fromMetric/calculate) requires regardless of device locale.
    fun toMetric(s: String, fmt: String = "%.1f", convert: (Double) -> Double): String =
        if (metricMode) s.toDoubleOrNull()?.let { fmt.format(Locale.US, convert(it)) } ?: s else s

    // Convert metric user input back to imperial for storage (no-op when metricMode is false)
    fun fromMetric(s: String, convert: (Double) -> Double): String =
        if (metricMode) s.toDoubleOrNull()?.let { formatNum(convert(it)) } ?: s else s

    // Same as fromMetric but rounds to integer (for yard fields parsed with toIntOrNull)
    fun fromMetricInt(s: String, convert: (Double) -> Double): String =
        if (metricMode) s.toDoubleOrNull()?.let { convert(it).roundToInt().toString() } ?: s else s

    // When the user types in a field, we want the dropdown label to flip to "Custom"
    // so it doesn't lie about what's loaded. These wrap the raw setters.
    fun userEdit(setter: (String) -> Unit, value: String) {
        setter(value)
        selectedPresetName = ""
    }

    fun applyPreset(p: Ballistics.AmmoPreset) {
        selectedPresetName = p.name
        muzzleVel    = formatNum(p.muzzleVelocityFps)
        bc           = "%.3f".format(Locale.US, p.ballisticCoeff)
        bulletWeight = formatNum(p.bulletWeightGr)
        sightHeight  = "%.2f".format(Locale.US, p.sightHeightIn)
        vitalZone    = "%.1f".format(Locale.US, p.vitalZoneIn)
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
        val ammoLabel = selectedPreset?.name ?: "Custom"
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
        selectedReticleName = s.reticleName ?: ""
        // The derived selectedReticle val won't recompute until the next
        // composition, so resolve the restored reticle locally for the
        // magnification fallback.
        val restoredReticle = Ballistics.RETICLE_PRESETS.find { it.name == s.reticleName }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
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
                saveDialogName = buildSessionName(selectedPreset?.name, Date())
                showSaveDialog.value = true
            }) {
                Icon(Icons.Default.Save, contentDescription = "Save session")
            }
            IconButton(onClick = { showLoadDialog.value = true }) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Load session")
            }
        }

        // ---- Ammunition preset ----
        SectionLabel("Ammunition", onSecret = { playGunshot() })
        AmmoPresetDropdown(
            selected = selectedPreset,
            presets  = Ballistics.PRESETS,
            onSelect = { picked ->
                if (picked == null) selectedPresetName = "" else applyPreset(picked)
            }
        )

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
        NumberField(
            if (metricMode) "Muzzle Velocity (m/s)" else "Muzzle Velocity (fps)",
            toMetric(muzzleVel) { it * Units.FT_TO_M },
            Modifier.fillMaxWidth()
        ) { v -> userEdit({ muzzleVel = it }, fromMetric(v) { it / Units.FT_TO_M }) }
        NumberField("Ballistic Coefficient", bc, Modifier.fillMaxWidth()) { v -> userEdit({ bc = it }, v) }
        NumberField("Bullet Weight (gr)",    bulletWeight, Modifier.fillMaxWidth()) { v -> userEdit({ bulletWeight = it }, v) }
        NumberField(
            if (metricMode) "Sight Height over Bore (mm)" else "Sight Height over Bore (in)",
            toMetric(sightHeight) { it * Units.IN_TO_MM },
            Modifier.fillMaxWidth()
        ) { v -> userEdit({ sightHeight = it }, fromMetric(v) { it / Units.IN_TO_MM }) }
        NumberField(
            if (metricMode) "Vital Zone Diameter (cm)" else "Vital Zone Diameter (in)",
            toMetric(vitalZone) { it * Units.IN_TO_CM },
            Modifier.fillMaxWidth()
        ) { v -> userEdit({ vitalZone = it }, fromMetric(v) { it / Units.IN_TO_CM }) }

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
                    buildReticleBitmap(r, reticle, filterRow, magFactor)
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        bitmap             = reticleBmp.asImageBitmap(),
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
            val chartLabel = ins?.ammoLabel ?: (selectedPreset?.name ?: "Custom")
            fun buildChart(): Bitmap = buildDopeChartBitmap(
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
            )

            Button(
                onClick = {
                    fun doSave() {
                        val ok = saveDopeChart(context, buildChart(), chartLabel)
                        android.widget.Toast.makeText(
                            context,
                            if (ok) "Saved to Pictures/MPBR DOPE Charts" else "Save failed",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }

                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        onPermissionResult.value = { granted -> if (granted) doSave() }
                        permLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else {
                        doSave()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save DOPE Chart") }

            Button(
                onClick  = { shareDopeChart(context, buildChart(), chartLabel) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Share DOPE Chart") }

            Button(
                onClick = {
                    PrintHelper(context as android.app.Activity).apply {
                        scaleMode = PrintHelper.SCALE_MODE_FIT
                    }.printBitmap("MPBR DOPE Chart — $chartLabel", buildChart())
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Print DOPE Chart") }
        }
    }

    if (showSaveDialog.value) {
        SaveSessionDialog(
            name         = saveDialogName,
            onNameChange = { saveDialogName = it },
            onSave       = {
                saveSession(context, currentSession(saveDialogName.trim()))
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
                deleteSession(context, it.name)
                loadedSessions = loadSessions(context)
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
                renameSession(context, renameTarget, renameText.trim())
                loadedSessions = loadSessions(context)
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
                                    Icons.Default.Edit,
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
                ResultRow("Near Zero", "%.0f m".format(Locale.US, r.nearZeroYards * Units.YD_TO_M))
                ResultRow("Far Zero",  "%.0f m".format(Locale.US, r.farZeroYards  * Units.YD_TO_M))
                ResultRow("Max Ordinate", "%.2f cm @ %.0f m".format(Locale.US, r.maxOrdinateInches * Units.IN_TO_CM, r.maxOrdinateRangeYards * Units.YD_TO_M))
                if (r.energyAtMuzzleFtLb > 0.0)
                    ResultRow("Muzzle Energy", "%.0f J".format(Locale.US, r.energyAtMuzzleFtLb * Units.FTLB_TO_J))
                ResultRow("Maximum Point Blank Range", "%.0f m".format(Locale.US, r.mpbrYards * Units.YD_TO_M))
                if (r.energyAtMpbrFtLb > 0.0)
                    ResultRow("Energy at MPBR", "%.0f J".format(Locale.US, r.energyAtMpbrFtLb * Units.FTLB_TO_J))
                ResultRow("Velocity at Near Zero", "%.0f m/s".format(Locale.US, r.velocityAtNearZeroFps * Units.FT_TO_M))
                if (r.energyAtNearZeroFtLb > 0.0)
                    ResultRow("Energy at Near Zero", "%.0f J".format(Locale.US, r.energyAtNearZeroFtLb * Units.FTLB_TO_J))
                ResultRow("Velocity at Far Zero",  "%.0f m/s".format(Locale.US, r.velocityAtFarZeroFps * Units.FT_TO_M))
                if (r.energyAtFarZeroFtLb > 0.0)
                    ResultRow("Energy at Far Zero", "%.0f J".format(Locale.US, r.energyAtFarZeroFtLb * Units.FTLB_TO_J))
            } else {
                ResultRow("Near Zero", "%.0f yd".format(Locale.US, r.nearZeroYards))
                ResultRow("Far Zero",  "%.0f yd".format(Locale.US, r.farZeroYards))
                ResultRow("Max Ordinate", "%.2f in @ %.0f yd".format(Locale.US, r.maxOrdinateInches, r.maxOrdinateRangeYards))
                if (r.energyAtMuzzleFtLb > 0.0)
                    ResultRow("Muzzle Energy", "%.0f ft·lb".format(Locale.US, r.energyAtMuzzleFtLb))
                ResultRow("Maximum Point Blank Range", "%.0f yd".format(Locale.US, r.mpbrYards))
                if (r.energyAtMpbrFtLb > 0.0)
                    ResultRow("Energy at MPBR", "%.0f ft·lb".format(Locale.US, r.energyAtMpbrFtLb))
                ResultRow("Velocity at Near Zero", "%.0f fps".format(Locale.US, r.velocityAtNearZeroFps))
                if (r.energyAtNearZeroFtLb > 0.0)
                    ResultRow("Energy at Near Zero", "%.0f ft·lb".format(Locale.US, r.energyAtNearZeroFtLb))
                ResultRow("Velocity at Far Zero",  "%.0f fps".format(Locale.US, r.velocityAtFarZeroFps))
                if (r.energyAtFarZeroFtLb > 0.0)
                    ResultRow("Energy at Far Zero", "%.0f ft·lb".format(Locale.US, r.energyAtFarZeroFtLb))
            }
            ResultRow("Bore Angle Above LOS", "%.2f MOA".format(Locale.US, r.boreAngleMoa))
            if (targetRow != null) {
                val tDist  = targetDistYards.toIntOrNull() ?: 0
                val tLabel = if (metricMode) "%.0f m".format(Locale.US, tDist * Units.YD_TO_M) else "$tDist yd"
                HorizontalDivider()
                ResultRow("Drop @ $tLabel",
                    if (metricMode) "%.2f cm".format(Locale.US, targetRow.dropInches * Units.IN_TO_CM)
                    else           "%.2f in".format(Locale.US, targetRow.dropInches))
                ResultRow("Holdover @ $tLabel",
                    "%.1f MOA  /  %.2f MIL".format(Locale.US, targetRow.holdoverMoa, targetRow.holdoverMil))
                ResultRow("Velocity @ $tLabel",
                    if (metricMode) "%.0f m/s".format(Locale.US, targetRow.velocityFps * Units.FT_TO_M)
                    else            "%.0f fps".format(Locale.US, targetRow.velocityFps))
                if (targetRow.energyFtLb > 0.0)
                    ResultRow("Energy @ $tLabel",
                        if (metricMode) "%.0f J".format(Locale.US, targetRow.energyFtLb * Units.FTLB_TO_J)
                        else            "%.0f ft·lb".format(Locale.US, targetRow.energyFtLb))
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
                    add(if (metricMode) "%.0f m".format(Locale.US, row.rangeYards * Units.YD_TO_M) else "${row.rangeYards} yd")
                    add(if (metricMode) "%.1f cm".format(Locale.US, row.dropInches * Units.IN_TO_CM)  else "%.1f in".format(Locale.US, row.dropInches))
                    if (showMoa) add("%.1f".format(Locale.US, row.holdoverMoa))
                    if (showMil) add("%.2f".format(Locale.US, row.holdoverMil))
                    if (showDrift) {
                        if (showMoa) add("%.1f".format(Locale.US, row.driftMoa))
                        if (showMil) add("%.2f".format(Locale.US, row.driftMil))
                    }
                    add(if (metricMode) "%.0f".format(Locale.US, row.velocityFps * Units.FT_TO_M) else "%.0f fps".format(Locale.US, row.velocityFps))
                    if (showEnergy) add(if (metricMode) "%.0f".format(Locale.US, row.energyFtLb * Units.FTLB_TO_J) else "%.0f ft·lb".format(Locale.US, row.energyFtLb))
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
    var tapCount     by remember { mutableIntStateOf(0) }
    var firstTapTime by remember { mutableLongStateOf(0L) }
    val mod = if (onSecret != null) Modifier.clickable {
        val now = System.currentTimeMillis()
        if (tapCount == 0 || now - firstTapTime > 2000L) {
            tapCount = 1; firstTapTime = now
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
                .menuAnchor()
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReticleDropdown(
    selected: Ballistics.ReticlePreset?,
    onSelect: (Ballistics.ReticlePreset?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value         = selected?.name ?: "None",
            onValueChange = {},
            readOnly      = true,
            label         = { Text("Reticle") },
            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier      = Modifier.fillMaxWidth().menuAnchor()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text    = { Text("None") },
                onClick = { onSelect(null); expanded = false }
            )
            for (r in Ballistics.RETICLE_PRESETS) {
                DropdownMenuItem(
                    text    = { Text(r.name) },
                    onClick = { onSelect(r); expanded = false }
                )
            }
        }
    }
}

/** A single color-coded trajectory callout: 2-D position inside the scope + label. */
/** Renders just the reticle illustration for on-screen display (see [renderReticle]). */
internal fun buildReticleBitmap(
    result: Ballistics.MpbrResult,
    reticle: Ballistics.ReticlePreset,
    targetOnlyRow: Ballistics.TrajectoryRow? = null,
    magFactor: Double = 1.0
): Bitmap {
    lateinit var bmp: Bitmap
    renderReticle({ w, h -> bmp = createBitmap(w, h); AndroidChartCanvas(android.graphics.Canvas(bmp)) },
        result, reticle, targetOnlyRow, magFactor)
    return bmp
}

/** Renders a DOPE card to a Bitmap (see [renderDopeChart]); the header date is today's. */
internal fun buildDopeChartBitmap(
    result: Ballistics.MpbrResult,
    ammoLabel: String,
    altFt: Double,
    tempF: Double,
    rhPct: Double,
    windMph: Double,
    vitalZoneIn: Double,
    showEnergy: Boolean,
    showDrift: Boolean,
    reticle: Ballistics.ReticlePreset? = null,
    cardTitle: String = "MPBR DOPE CARD",
    metricMode: Boolean = false,
    notes: String = "",
    magFactor: Double = 1.0,
    headwindMph: Double = 0.0
): Bitmap {
    lateinit var bmp: Bitmap
    renderDopeChart(
        { w, h -> bmp = createBitmap(w, h); AndroidChartCanvas(android.graphics.Canvas(bmp)) },
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
        result, ammoLabel, altFt, tempF, rhPct, windMph, vitalZoneIn, showEnergy, showDrift,
        reticle, cardTitle, metricMode, notes, magFactor, headwindMph
    )
    return bmp
}

/** Saves [bmp] as a JPEG to Pictures/MPBR DOPE Charts via MediaStore. Returns true on success. */
private fun saveDopeChart(
    context: android.content.Context,
    bmp: Bitmap,
    ammoLabel: String
): Boolean {
    val name = "DOPE_${ammoLabel.replace(Regex("[^A-Za-z0-9]"), "_")}_" +
               SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE,    "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MPBR DOPE Charts")
                put(MediaStore.Images.Media.IS_PENDING,    1)
            }
        }
        val uri = context.contentResolver
            .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)
            ?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        true
    } catch (_: Exception) { false }
}

/**
 * Writes [bmp] as a JPEG into the app cache and opens the system share sheet.
 * The file is served to the receiving app through the FileProvider declared in
 * the manifest (authority "<applicationId>.fileprovider", scope: cache/shared_charts
 * per res/xml/file_paths.xml). Stale share files are dropped first so the cache
 * only ever holds the chart currently being shared.
 */
private fun shareDopeChart(
    context: android.content.Context,
    bmp: Bitmap,
    ammoLabel: String
) {
    try {
        val dir = java.io.File(context.cacheDir, "shared_charts")
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val name = "DOPE_${ammoLabel.replace(Regex("[^A-Za-z0-9]"), "_")}_" +
                   SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        val file = java.io.File(dir, name)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", file
        )
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(send, "Share DOPE Chart"))
    } catch (_: Exception) {
        android.widget.Toast.makeText(context, "Share failed", android.widget.Toast.LENGTH_SHORT).show()
    }
}

// ---- Session persistence ----

data class SessionData(
    val name: String,
    val muzzleVel: String,
    val bc: String,
    val bulletWeight: String,
    val sightHeight: String,
    val vitalZone: String,
    val dragModel: String,
    val presetName: String?,
    val altitude: String,
    val temperature: String,
    val humidity: String,
    val windSpeed: String,
    val headwind: String = "0",
    val tableStart: String,
    val tableEnd: String,
    val tableStep: String,
    val dopeTitle: String,
    val dopeNotes: String,
    val reticleName: String?,
    val currentMag: String = "",
    val targetDistEnabled: Boolean = false,
    val targetDistYards: String = "100",
    val targetOnlyCallout: Boolean = false
)

private fun SessionData.toJson(): org.json.JSONObject = org.json.JSONObject().apply {
    put("name",        name)
    put("muzzleVel",   muzzleVel)
    put("bc",          bc)
    put("bulletWeight",bulletWeight)
    put("sightHeight", sightHeight)
    put("vitalZone",   vitalZone)
    put("dragModel",   dragModel)
    putOpt("presetName",  presetName)
    put("altitude",    altitude)
    put("temperature", temperature)
    put("humidity",    humidity)
    put("windSpeed",   windSpeed)
    put("headwind",    headwind)
    put("tableStart",  tableStart)
    put("tableEnd",    tableEnd)
    put("tableStep",   tableStep)
    put("dopeTitle",   dopeTitle)
    put("dopeNotes",   dopeNotes)
    putOpt("reticleName", reticleName)
    put("currentMag",  currentMag)
    put("targetDistEnabled", targetDistEnabled)
    put("targetDistYards",   targetDistYards)
    put("targetOnlyCallout", targetOnlyCallout)
}

private fun org.json.JSONObject.toSessionData() = SessionData(
    name         = getString("name"),
    muzzleVel    = getString("muzzleVel"),
    bc           = getString("bc"),
    bulletWeight = getString("bulletWeight"),
    sightHeight  = getString("sightHeight"),
    vitalZone    = getString("vitalZone"),
    dragModel    = getString("dragModel"),
    presetName   = optString("presetName").ifEmpty { null },
    altitude     = getString("altitude"),
    temperature  = getString("temperature"),
    humidity     = getString("humidity"),
    windSpeed    = getString("windSpeed"),
    headwind     = optString("headwind").ifEmpty { "0" },
    tableStart   = getString("tableStart"),
    tableEnd     = getString("tableEnd"),
    tableStep    = getString("tableStep"),
    dopeTitle    = getString("dopeTitle"),
    dopeNotes    = optString("dopeNotes"),
    reticleName  = optString("reticleName").ifEmpty { null },
    currentMag   = optString("currentMag"),
    targetDistEnabled = optBoolean("targetDistEnabled", false),
    targetDistYards   = optString("targetDistYards").ifEmpty { "100" },
    targetOnlyCallout = optBoolean("targetOnlyCallout", false)
)

private const val PREFS_NAME = "mpbr_sessions"

private fun persistSessions(context: android.content.Context, sessions: List<SessionData>) {
    val arr = org.json.JSONArray()
    sessions.forEach { arr.put(it.toJson()) }
    context.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
        .edit { putString("sessions", arr.toString()) }
}

private fun loadSessions(context: android.content.Context): List<SessionData> {
    val prefs = context.getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
    val json  = prefs.getString("sessions", "[]") ?: "[]"
    val arr   = org.json.JSONArray(json)
    return (0 until arr.length()).map { arr.getJSONObject(it).toSessionData() }
}

private fun saveSession(context: android.content.Context, session: SessionData) {
    val sessions = loadSessions(context).toMutableList()
    val idx = sessions.indexOfFirst { it.name == session.name }
    if (idx >= 0) sessions[idx] = session else sessions.add(session)
    persistSessions(context, sessions)
}

private fun deleteSession(context: android.content.Context, name: String) {
    persistSessions(context, loadSessions(context).filter { it.name != name })
}

private fun renameSession(context: android.content.Context, oldName: String, newName: String) {
    val sessions = loadSessions(context).toMutableList()
    val idx = sessions.indexOfFirst { it.name == oldName }
    if (idx >= 0) sessions[idx] = sessions[idx].copy(name = newName)
    persistSessions(context, sessions)
}

private val gunshotPlaying = java.util.concurrent.atomic.AtomicBoolean(false)

private fun playGunshot() {
    if (!gunshotPlaying.compareAndSet(false, true)) return
    Thread {
        val sampleRate = 44100
        val numSamples = sampleRate / 2          // 500 ms
        val buf = ShortArray(numSamples)
        val rng = java.util.Random()
        for (i in buf.indices) {
            val t     = i.toDouble() / sampleRate
            // sharp crack: white noise with fast decay
            val crack = rng.nextGaussian() * exp(-t * 40.0)
            // low-frequency boom underneath
            val boom  = sin(2 * PI * 65.0 * t) * exp(-t * 10.0) * 0.55
            val s     = ((crack + boom) * Short.MAX_VALUE * 0.85)
                .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            buf[i] = s.toShort()
        }
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        @Suppress("DEPRECATION")
        val track = AudioTrack(
            AudioManager.STREAM_MUSIC, sampleRate,
            AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, buf.size * 2), AudioTrack.MODE_STATIC
        )
        track.write(buf, 0, buf.size)
        track.play()
        Thread.sleep(600)
        track.stop()
        track.release()
        gunshotPlaying.set(false)
    }.start()
}

private fun buildSessionName(presetName: String?, date: Date): String {
    val datePart = SimpleDateFormat("MM/dd", Locale.US).format(date)
    return "${presetName ?: "Custom"} — $datePart"
}
