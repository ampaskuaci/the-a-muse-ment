package id.nanda.musehub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Slot(val id: Int, val name: String)

/** Menyimpan daftar slot akun dan alamat Muse di SharedPreferences. */
class SlotStore(context: Context) {
    private val prefs = context.getSharedPreferences("musehub", Context.MODE_PRIVATE)

    var museUrl: String
        get() = prefs.getString("muse_url", DEFAULT_URL) ?: DEFAULT_URL
        set(value) = prefs.edit().putString("muse_url", value).apply()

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

    fun remove(id: Int) = save(slots().filter { it.id != id })

    companion object {
        const val MAX = 10
        const val DEFAULT_URL = "https://muse.ai"
    }
}
