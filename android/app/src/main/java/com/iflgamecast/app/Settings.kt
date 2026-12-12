package com.iflgamecast.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** User preferences (persisted) plus the season being browsed (not persisted). Backed by Compose state so the UI follows changes. */
class AppSettings(private val prefs: SharedPreferences) {
    var base by mutableStateOf(prefs.getString("base", null) ?: Api.DEFAULT_BASE); private set
    var theme by mutableStateOf(prefs.getString("theme", "auto") ?: "auto"); private set          // auto | light | dark
    var favId by mutableStateOf(prefs.getString("favId", null)); private set
    var favColor by mutableStateOf(prefs.getInt("favColor", 0)); private set                        // ARGB of the team's main colour, 0 = none

    // ---- notifications
    var notifyOn by mutableStateOf(prefs.getBoolean("notifyOn", false)); private set
    /** "all" = every game, "teams" = only games of [notifyTeams]. (Older versions had a "my team only" switch: it becomes "teams" with the favourite.) */
    var notifyMode by mutableStateOf(prefs.getString("notifyMode", null) ?: if (prefs.getBoolean("notifyTeamOnly", false)) "teams" else "all"); private set
    var notifyTeams by mutableStateOf(prefs.getStringSet("notifyTeams", null)?.toSet() ?: setOfNotNull(if (prefs.getBoolean("notifyTeamOnly", false)) prefs.getString("favId", null) else null)); private set
    var notifyKickoff by mutableStateOf(prefs.getBoolean("notifyKickoff", true)); private set      // "game starting" alert
    var notifyLive by mutableStateOf(prefs.getBoolean("notifyLive", true)); private set            // score kept up to date in one notification while the game is on
    var notifyFinal by mutableStateOf(prefs.getBoolean("notifyFinal", true)); private set          // final score when it ends
    /** Whose scores go in the notifications: "same" = every game you are notified about, "team" = only games of [scoreTeam]. */
    var scoreMode by mutableStateOf(prefs.getString("scoreMode", "same") ?: "same"); private set
    var scoreTeam by mutableStateOf(prefs.getString("scoreTeam", null)); private set

    // ---- app updates (GitHub releases)
    var updateAuto by mutableStateOf(prefs.getBoolean("updateAuto", true)); private set          // look for updates when the app opens (at most every few hours)
    var updatePre by mutableStateOf(prefs.getBoolean("updatePre", true)); private set            // offer pre-releases (every release so far is an alpha)
    var updateCheckedAt by mutableStateOf(prefs.getLong("updateCheckedAt", 0L)); private set
    var updateSkip by mutableStateOf(prefs.getString("updateSkip", null)); private set           // a version the user said "not now" to: no banner for it

    /** null = the current season, otherwise an archived season number. */
    var season by mutableStateOf<Int?>(null)

    init { Api.base = base }

    fun changeBase(v: String) { base = v; Api.base = v; prefs.edit().putString("base", v).apply() }
    fun resetBase() { base = Api.DEFAULT_BASE; Api.base = base; prefs.edit().remove("base").apply() }
    fun changeTheme(v: String) { theme = v; prefs.edit().putString("theme", v).apply() }
    fun changeFav(id: String?, color: Int) {
        favId = id; favColor = if (id == null) 0 else color
        prefs.edit().apply { if (id == null) remove("favId") else putString("favId", id); putInt("favColor", favColor) }.apply()
    }

    fun changeNotifyOn(v: Boolean) { notifyOn = v; prefs.edit().putBoolean("notifyOn", v).apply() }
    fun changeNotifyMode(v: String) { notifyMode = v; prefs.edit().putString("notifyMode", v).apply() }
    fun toggleNotifyTeam(id: String) {
        notifyTeams = if (id in notifyTeams) notifyTeams - id else notifyTeams + id
        prefs.edit().putStringSet("notifyTeams", notifyTeams).apply()
    }
    fun changeNotifyTeams(ids: Set<String>) { notifyTeams = ids; prefs.edit().putStringSet("notifyTeams", ids).apply() }
    fun changeNotifyKickoff(v: Boolean) { notifyKickoff = v; prefs.edit().putBoolean("notifyKickoff", v).apply() }
    fun changeNotifyLive(v: Boolean) { notifyLive = v; prefs.edit().putBoolean("notifyLive", v).apply() }
    fun changeNotifyFinal(v: Boolean) { notifyFinal = v; prefs.edit().putBoolean("notifyFinal", v).apply() }
    fun changeScoreMode(v: String) { scoreMode = v; prefs.edit().putString("scoreMode", v).apply() }
    fun changeScoreTeam(id: String?) { scoreTeam = id; prefs.edit().apply { if (id == null) remove("scoreTeam") else putString("scoreTeam", id) }.apply() }

    fun changeUpdateAuto(v: Boolean) { updateAuto = v; prefs.edit().putBoolean("updateAuto", v).apply() }
    fun changeUpdatePre(v: Boolean) { updatePre = v; prefs.edit().putBoolean("updatePre", v).apply() }
    fun markUpdateChecked(at: Long) { updateCheckedAt = at; prefs.edit().putLong("updateCheckedAt", at).apply() }
    fun skipUpdate(version: String?) { updateSkip = version; prefs.edit().apply { if (version == null) remove("updateSkip") else putString("updateSkip", version) }.apply() }

    /** Everything the notification scheduler needs to decide which games to alert about and what to put in them. */
    fun notifyOptions() = NotifyOptions(notifyMode, notifyTeams, notifyKickoff, notifyLive, notifyFinal, scoreMode, scoreTeam)

    companion object {
        fun from(ctx: Context) = AppSettings(ctx.getSharedPreferences("ifl_settings", Context.MODE_PRIVATE))
    }
}

val LocalSettings = staticCompositionLocalOf<AppSettings> { error("AppSettings not provided") }
