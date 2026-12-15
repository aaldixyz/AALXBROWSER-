package com.aalx.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BrowserProfile(
    val id: String,
    val name: String,
    val userAgent: String,
    val proxyHostPort: String,
    val desktopMode: Boolean
)

class ProfileManager(context: Context) {
    private val prefs = context.getSharedPreferences("aalx_profiles_prefs", Context.MODE_PRIVATE)

    fun getProfiles(): MutableList<BrowserProfile> {
        val raw = prefs.getString("profiles_json", null)
        val list = mutableListOf<BrowserProfile>()
        if (raw != null) {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    BrowserProfile(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        userAgent = obj.optString("userAgent", DEFAULT_MOBILE_UA),
                        proxyHostPort = obj.optString("proxyHostPort", ""),
                        desktopMode = obj.optBoolean("desktopMode", false)
                    )
                )
            }
        }
        if (list.isEmpty()) {
            val defaultProfile = BrowserProfile(
                id = "default_01",
                name = "Profil Utama",
                userAgent = DEFAULT_MOBILE_UA,
                proxyHostPort = "",
                desktopMode = false
            )
            list.add(defaultProfile)
            saveProfiles(list)
            setActiveProfileId(defaultProfile.id)
        }
        return list
    }

    fun saveProfiles(profiles: List<BrowserProfile>) {
        val arr = JSONArray()
        for (p in profiles) {
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("userAgent", p.userAgent)
                put("proxyHostPort", p.proxyHostPort)
                put("desktopMode", p.desktopMode)
            }
            arr.put(obj)
        }
        prefs.edit().putString("profiles_json", arr.toString()).commit()
    }

    fun getActiveProfileId(): String {
        val profiles = getProfiles()
        val savedId = prefs.getString("active_profile_id", null)
        return if (savedId != null && profiles.any { it.id == savedId }) {
            savedId
        } else {
            val firstId = profiles.first().id
            setActiveProfileId(firstId)
            firstId
        }
    }

    fun setActiveProfileId(id: String) {
        prefs.edit().putString("active_profile_id", id).commit()
    }

    fun getActiveProfile(): BrowserProfile {
        val id = getActiveProfileId()
        return getProfiles().first { it.id == id }
    }

    fun createProfile(name: String, userAgent: String, proxy: String, desktop: Boolean): BrowserProfile {
        val profiles = getProfiles()
        val cleanId = "prof_" + UUID.randomUUID().toString().replace("-", "").take(10)
        val newProfile = BrowserProfile(
            id = cleanId,
            name = name.ifBlank { "Profil ${profiles.size + 1}" },
            userAgent = userAgent.ifBlank { if (desktop) DEFAULT_DESKTOP_UA else DEFAULT_MOBILE_UA },
            proxyHostPort = proxy.trim(),
            desktopMode = desktop
        )
        profiles.add(newProfile)
        saveProfiles(profiles)
        return newProfile
    }

    fun updateProfile(updated: BrowserProfile) {
        val profiles = getProfiles()
        val idx = profiles.indexOfFirst { it.id == updated.id }
        if (idx != -1) {
            profiles[idx] = updated
            saveProfiles(profiles)
        }
    }

    fun deleteProfile(id: String) {
        val profiles = getProfiles()
        if (profiles.size <= 1) return
        profiles.removeAll { it.id == id }
        saveProfiles(profiles)
        if (getActiveProfileId() == id) {
            setActiveProfileId(profiles.first().id)
        }
    }

    companion object {
        const val DEFAULT_MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        const val DEFAULT_DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }
}
