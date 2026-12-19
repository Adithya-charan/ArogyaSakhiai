package com.hc05.companion.anm

import android.content.Context
import com.hc05.companion.core.p2p.Role
import kotlinx.coroutines.flow.MutableStateFlow

enum class Duty { ON_DUTY, OFF_DUTY, TEMPORARILY_UNAVAILABLE }

/**
 * The signed-in account on this phone. The role is written when the device identity is created and cleared only by a sign-out
 * (which also revokes every pairing), so it is not a screen setting. The cryptographic identity in the Keystore vault remains the
 * authority for what the phone may send or receive; this copy only chooses which application experience starts.
 */
object AccountStore {
    private const val FILE = "hc_account"
    val role = MutableStateFlow<Role?>(null)
    val workerId = MutableStateFlow("")
    val duty = MutableStateFlow(Duty.ON_DUTY)
    @Volatile private var loaded = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        val p = prefs(c)
        role.value = p.getString("role", null)?.let { runCatching { Role.valueOf(it) }.getOrNull() }
        workerId.value = p.getString("worker", "").orEmpty()
        duty.value = runCatching { Duty.valueOf(p.getString("duty", Duty.ON_DUTY.name)!!) }.getOrDefault(Duty.ON_DUTY)
        loaded = true
    }

    fun set(c: Context, r: Role, worker: String) { prefs(c).edit().putString("role", r.name).putString("worker", worker).commit(); role.value = r; workerId.value = worker; loaded = true }
    fun clear(c: Context) { prefs(c).edit().clear().commit(); role.value = null; workerId.value = ""; duty.value = Duty.ON_DUTY; loaded = true }
    fun setDuty(c: Context, d: Duty) { prefs(c).edit().putString("duty", d.name).apply(); duty.value = d }
    fun isOnDuty(c: Context): Boolean { load(c); return duty.value == Duty.ON_DUTY }

    // ---- ANM settings kept on the phone: nothing here is a medically approved value ----
    fun escalateAfterMinutes(c: Context) = prefs(c).getInt("escalate_min", 10)
    fun setEscalateAfterMinutes(c: Context, m: Int) { prefs(c).edit().putInt("escalate_min", m.coerceIn(1, 240)).apply() }
    fun contact(c: Context, key: String): Pair<String, String> = prefs(c).let { it.getString("c_${key}_n", "").orEmpty() to it.getString("c_${key}_p", "").orEmpty() }
    fun setContact(c: Context, key: String, name: String, phone: String) { prefs(c).edit().putString("c_${key}_n", name.take(60)).putString("c_${key}_p", phone.filter { it.isDigit() || it == '+' }.take(16)).apply() }
}

class PrefsKv(private val c: Context, private val key: String) : MutableKeyValue {
    private val p get() = c.applicationContext.getSharedPreferences("hc_anm_ledger", Context.MODE_PRIVATE)
    override fun read(): String = p.getString(key, "").orEmpty()
    override fun write(value: String) { p.edit().putString(key, value).commit() }
}
