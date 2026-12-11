package id.nanda.musehub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Slot(val id: Int, val name: String)

/** Status hidup satu slot, hanya di memori selama aplikasi berjalan. */
class SlotState {
    var unread = 0
    var approvals = 0
    var vmState = ""
    var vmName = ""
    var expired = false
    var lastActivity = System.currentTimeMillis()
    var idleNotified = false
}

/** Menyimpan daftar slot, nama terdeteksi, dan pengaturan di SharedPreferences. */
class SlotStore(context: Context) {
    private val prefs = context.getSharedPreferences("musehub", Context.MODE_PRIVATE)

    var museUrl: String
        get() = prefs.getString("muse_url", DEFAULT_URL) ?: DEFAULT_URL
        set(value) = prefs.edit().putString("muse_url", value).apply()

    var idleMinutes: Int
        get() = prefs.getInt("idle_minutes", 30)
        set(value) = prefs.edit().putInt("idle_minutes", value).apply()

    var wakeTemplate: String
        get() = prefs.getString("wake_template", DEFAULT_WAKE) ?: DEFAULT_WAKE
        set(value) = prefs.edit().putString("wake_template", value).apply()

    var askedNotification: Boolean
        get() = prefs.getBoolean("asked_notif", false)
        set(value) = prefs.edit().putBoolean("asked_notif", value).apply()

    fun detectedName(id: Int): String = prefs.getString("detected_$id", "") ?: ""

    fun setDetectedName(id: Int, name: String) = prefs.edit().putString("detected_$id", name).apply()

    fun slots(): List<Slot> {
        val arr = JSONArray(prefs.getString("slots", "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Slot(o.getInt("id"), o.getString("name"))
        }
    }

    private fun save(list: List<Slot>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)) }
        prefs.edit().putString("slots", arr.toString()).apply()
    }

    fun add(): Slot {
        val id = prefs.getInt("next_id", 1)
        prefs.edit().putInt("next_id", id + 1).apply()
        val slot = Slot(id, "Akun $id")
        save(slots() + slot)
        return slot
    }

    fun rename(id: Int, name: String) = save(slots().map { if (it.id == id) it.copy(name = name) else it })

    fun remove(id: Int) {
        save(slots().filter { it.id != id })
        prefs.edit().remove("detected_$id").apply()
    }

    companion object {
        const val MAX = 10
        const val DEFAULT_URL = "https://muse.ai"
        const val DEFAULT_WAKE = "Halo {nama}, tolong lanjutkan tugasmu ya. Kalau sudah selesai, laporkan hasilnya."
    }
}
