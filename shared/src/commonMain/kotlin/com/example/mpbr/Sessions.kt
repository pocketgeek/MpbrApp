package com.example.mpbr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

// ---- Session persistence ----
//
// Stored as one JSON array string (Android: SharedPreferences "mpbr_sessions" /
// key "sessions", as since v1.x; iOS: NSUserDefaults). The format is unchanged from
// the org.json implementation: same keys, insertion order, null presetName/reticleName
// omitted, and the same fallbacks when reading sessions saved by older versions
// (missing headwind → "0", dopeNotes/currentMag/customName → "", targetDistYards → "100",
// booleans → false). SessionsJsonTest pins this.

data class SessionData(
    val name: String,
    val muzzleVel: String,
    val bc: String,
    val bulletWeight: String,
    val sightHeight: String,
    val vitalZone: String,
    val dragModel: String,
    val presetName: String?,
    val customName: String = "",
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

internal fun SessionData.toJson(): JsonObject = buildJsonObject {
    put("name",        name)
    put("muzzleVel",   muzzleVel)
    put("bc",          bc)
    put("bulletWeight",bulletWeight)
    put("sightHeight", sightHeight)
    put("vitalZone",   vitalZone)
    put("dragModel",   dragModel)
    presetName?.let { put("presetName", it) }
    if (customName.isNotEmpty()) put("customName", customName)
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
    reticleName?.let { put("reticleName", it) }
    put("currentMag",  currentMag)
    put("targetDistEnabled", targetDistEnabled)
    put("targetDistYards",   targetDistYards)
    put("targetOnlyCallout", targetOnlyCallout)
}

// org.json semantics: getString throws if absent/null; optString returns "" if
// absent/null; optBoolean accepts true/false or the strings "true"/"false".
private fun JsonObject.getString(key: String): String {
    val v = this[key]
    if (v == null || v is JsonNull) throw IllegalArgumentException("session JSON missing \"$key\"")
    return (v as JsonPrimitive).content
}
private fun JsonObject.optString(key: String): String {
    val v = this[key]
    return if (v == null || v is JsonNull) "" else (v as? JsonPrimitive)?.content ?: v.toString()
}
private fun JsonObject.optBoolean(key: String, fallback: Boolean): Boolean {
    val v = this[key] as? JsonPrimitive ?: return fallback
    return v.booleanOrNull ?: v.content.lowercase().toBooleanStrictOrNull() ?: fallback
}

internal fun JsonObject.toSessionData() = SessionData(
    name         = getString("name"),
    muzzleVel    = getString("muzzleVel"),
    bc           = getString("bc"),
    bulletWeight = getString("bulletWeight"),
    sightHeight  = getString("sightHeight"),
    vitalZone    = getString("vitalZone"),
    dragModel    = getString("dragModel"),
    presetName   = optString("presetName").ifEmpty { null },
    customName   = optString("customName"),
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

internal fun sessionsToJson(sessions: List<SessionData>): String =
    buildJsonArray { sessions.forEach { add(it.toJson()) } }.toString()

internal fun sessionsFromJson(json: String): List<SessionData> =
    Json.parseToJsonElement(json).jsonArray.map { it.jsonObject.toSessionData() }

/** Session list operations over the platform's raw JSON storage. */
class SessionStore(private val platform: MpbrPlatform) {
    fun load(): List<SessionData> = sessionsFromJson(platform.readSessionsJson() ?: "[]")

    private fun persist(sessions: List<SessionData>) = platform.writeSessionsJson(sessionsToJson(sessions))

    /** Saving under an existing name overwrites that session in place. */
    fun save(session: SessionData) {
        val sessions = load().toMutableList()
        val idx = sessions.indexOfFirst { it.name == session.name }
        if (idx >= 0) sessions[idx] = session else sessions.add(session)
        persist(sessions)
    }

    fun delete(name: String) = persist(load().filter { it.name != name })

    fun rename(oldName: String, newName: String) {
        val sessions = load().toMutableList()
        val idx = sessions.indexOfFirst { it.name == oldName }
        if (idx >= 0) sessions[idx] = sessions[idx].copy(name = newName)
        persist(sessions)
    }
}

fun buildSessionName(presetName: String?, now: LocalStamp = nowLocal()): String =
    "${presetName ?: "Custom"} — ${now.monthDay()}"
