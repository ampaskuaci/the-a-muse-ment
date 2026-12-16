package id.nanda.musehub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class Slot(
    val id: Int,
    val name: String,
    val pinned: Boolean = false,
    val group: String = "",
    val color: Int = -1,
    val note: String = "",
    val priority: Boolean = false
)

data class Reminder(val id: Int, val slotId: Int, val hour: Int, val minute: Int)

data class LogEntry(val time: Long, val slotId: Int, val text: String)

/** Status hidup satu slot, hanya di memori selama aplikasi berjalan. */
class SlotState {
    var unread = 0
    var approvals = 0
    var vmState = ""
    var vmName = ""
    var expired = false
    var sleeping = false
    var lastActivity = System.currentTimeMillis()
    var lastOpened = System.currentTimeMillis()
    var idleNotified = false
    var progress = 100
    var loadError: String? = null
    var errorThisLoad = false
}

/** Semua data aplikasi di SharedPreferences. */
class SlotStore(context: Context) {
    private val prefs = context.getSharedPreferences("musehub", Context.MODE_PRIVATE)

    // ---------- Pengaturan ----------

    var museUrl: String
        get() = prefs.getString("muse_url", DEFAULT_URL) ?: DEFAULT_URL
        set(value) = prefs.edit().putString("muse_url", value).apply()

    var idleMinutes: Int
        get() = prefs.getInt("idle_minutes", 30)
        set(value) = prefs.edit().putInt("idle_minutes", value).apply()

    var askedNotification: Boolean
        get() = prefs.getBoolean("asked_notif", false)
        set(value) = prefs.edit().putBoolean("asked_notif", value).apply()

    var keepAlive: Boolean
        get() = prefs.getBoolean("keep_alive", true)
        set(value) = prefs.edit().putBoolean("keep_alive", value).apply()

    /** 0 = mati. */
    var sleepMinutes: Int
        get() = prefs.getInt("sleep_minutes", 0)
        set(value) = prefs.edit().putInt("sleep_minutes", value).apply()

    var quietEnabled: Boolean
        get() = prefs.getBoolean("quiet_enabled", false)
        set(value) = prefs.edit().putBoolean("quiet_enabled", value).apply()

    /** Menit sejak tengah malam. */
    var quietStart: Int
        get() = prefs.getInt("quiet_start", 22 * 60)
        set(value) = prefs.edit().putInt("quiet_start", value).apply()

    var quietEnd: Int
        get() = prefs.getInt("quiet_end", 6 * 60)
        set(value) = prefs.edit().putInt("quiet_end", value).apply()

    var forceDark: Boolean
        get() = prefs.getBoolean("force_dark", false)
        set(value) = prefs.edit().putBoolean("force_dark", value).apply()

    var lockEnabled: Boolean
        get() = prefs.getBoolean("lock_enabled", false)
        set(value) = prefs.edit().putBoolean("lock_enabled", value).apply()

    var onboardingDismissed: Boolean
        get() = prefs.getBoolean("onboarding_dismissed", false)
        set(value) = prefs.edit().putBoolean("onboarding_dismissed", value).apply()

    /** Ringkasan untuk widget: aktif/total|pesan|approval|diam. */
    var summary: String
        get() = prefs.getString("summary", "") ?: ""
        set(value) = prefs.edit().putString("summary", value).apply()

    fun isQuietNow(): Boolean {
        if (!quietEnabled) return false
        val c = Calendar.getInstance()
        val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val start = quietStart
        val end = quietEnd
        return if (start <= end) now in start until end else now >= start || now < end
    }

    // ---------- Slot ----------

    fun detectedName(id: Int): String = prefs.getString("detected_$id", "") ?: ""

    fun setDetectedName(id: Int, name: String) = prefs.edit().putString("detected_$id", name).apply()

    fun slots(): List<Slot> {
        val arr = JSONArray(prefs.getString("slots", "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Slot(
                id = o.getInt("id"),
                name = o.optString("name", "Akun"),
                pinned = o.optBoolean("pinned", false),
                group = o.optString("group", ""),
                color = o.optInt("color", -1),
                note = o.optString("note", ""),
                priority = o.optBoolean("priority", false)
            )
        }
    }

    /** Urutan tampil: yang disematkan lebih dulu. */
    fun sortedSlots(): List<Slot> = slots().sortedBy { if (it.pinned) 0 else 1 }

    private fun save(list: List<Slot>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id).put("name", it.name).put("pinned", it.pinned)
                    .put("group", it.group).put("color", it.color).put("note", it.note)
                    .put("priority", it.priority)
            )
        }
        prefs.edit().putString("slots", arr.toString()).apply()
    }

    fun add(): Slot {
        val id = prefs.getInt("next_id", 1)
        prefs.edit().putInt("next_id", id + 1).apply()
        val slot = Slot(id, "Akun $id")
        save(slots() + slot)
        return slot
    }

    /** Memasukkan kembali slot (dipakai untuk Urungkan hapus). */
    fun insertSlot(index: Int, slot: Slot) {
        val list = slots().toMutableList()
        list.add(index.coerceIn(0, list.size), slot)
        save(list)
    }

    fun update(id: Int, change: (Slot) -> Slot) = save(slots().map { if (it.id == id) change(it) else it })

    fun move(id: Int, delta: Int) {
        val list = slots().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j < 0 || j >= list.size) return
        java.util.Collections.swap(list, i, j)
        save(list)
    }

    fun remove(id: Int) {
        save(slots().filter { it.id != id })
        prefs.edit().remove("detected_$id").apply()
        reminders().filter { it.slotId == id }.forEach { removeReminder(it.id) }
    }

    // ---------- Template pesan ----------

    fun templates(): List<String> {
        val raw = prefs.getString("templates", null)
        if (raw == null) {
            val first = prefs.getString("wake_template", DEFAULT_WAKE) ?: DEFAULT_WAKE
            return listOf(first, DEFAULT_REPORT, DEFAULT_NEXT)
        }
        val arr = JSONArray(raw)
        val list = (0 until arr.length()).map { arr.getString(it) }
        return list.ifEmpty { listOf(DEFAULT_WAKE) }
    }

    fun saveTemplates(list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString("templates", arr.toString()).apply()
    }

    // ---------- Riwayat ----------

    fun logs(): List<LogEntry> {
        val arr = JSONArray(prefs.getString("logs", "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            LogEntry(o.getLong("t"), o.getInt("s"), o.getString("x"))
        }
    }

    fun addLog(slotId: Int, text: String) {
        setLogs((logs() + LogEntry(System.currentTimeMillis(), slotId, text)).takeLast(MAX_LOGS))
    }

    fun setLogs(list: List<LogEntry>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("t", it.time).put("s", it.slotId).put("x", it.text)) }
        prefs.edit().putString("logs", arr.toString()).apply()
    }

    fun clearLogs() = prefs.edit().remove("logs").apply()

    // ---------- Pengingat ----------

    fun reminders(): List<Reminder> {
        val arr = JSONArray(prefs.getString("reminders", "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Reminder(o.getInt("id"), o.getInt("slot"), o.getInt("h"), o.getInt("m"))
        }
    }

    private fun saveReminders(list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("slot", it.slotId).put("h", it.hour).put("m", it.minute)) }
        prefs.edit().putString("reminders", arr.toString()).apply()
    }

    fun addReminder(slotId: Int, hour: Int, minute: Int): Reminder {
        val id = prefs.getInt("next_reminder_id", 1)
        prefs.edit().putInt("next_reminder_id", id + 1).apply()
        val r = Reminder(id, slotId, hour, minute)
        saveReminders(reminders() + r)
        return r
    }

    /** Memasang kembali pengingat dengan id yang sama (dipakai untuk Urungkan). */
    fun putReminder(r: Reminder) = saveReminders(reminders().filter { it.id != r.id } + r)

    fun removeReminder(id: Int) = saveReminders(reminders().filter { it.id != id })

    // ---------- Cadangan ----------

    fun exportJson(): JSONObject {
        val o = JSONObject()
        prefs.all.forEach { (k, v) ->
            when (v) {
                is Int -> o.put(k, JSONObject().put("t", "i").put("v", v))
                is Long -> o.put(k, JSONObject().put("t", "l").put("v", v))
                is Boolean -> o.put(k, JSONObject().put("t", "b").put("v", v))
                is String -> o.put(k, JSONObject().put("t", "s").put("v", v))
                is Float -> o.put(k, JSONObject().put("t", "f").put("v", v.toDouble()))
            }
        }
        return o
    }

    fun importJson(o: JSONObject) {
        val e = prefs.edit().clear()
        o.keys().forEach { k ->
            val x = o.getJSONObject(k)
            when (x.getString("t")) {
                "i" -> e.putInt(k, x.getInt("v"))
                "l" -> e.putLong(k, x.getLong("v"))
                "b" -> e.putBoolean(k, x.getBoolean("v"))
                "s" -> e.putString(k, x.getString("v"))
                "f" -> e.putFloat(k, x.getDouble("v").toFloat())
            }
        }
        e.apply()
    }

    companion object {
        const val MAX = 10
        const val MAX_LOGS = 200
        const val DEFAULT_URL = "https://muse.ai"
        const val DEFAULT_WAKE = "Halo {nama}, tolong lanjutkan tugasmu ya. Kalau sudah selesai, laporkan hasilnya."
        const val DEFAULT_REPORT = "Halo {nama}, tolong kirim laporan singkat progres tugasmu sejauh ini."
        const val DEFAULT_NEXT = "Halo {nama}, tugas sebelumnya beres? Kalau sudah, lanjut ke tugas berikutnya ya."
    }
}
