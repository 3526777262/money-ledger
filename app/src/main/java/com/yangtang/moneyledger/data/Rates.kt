package com.yangtang.moneyledger.data

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Rates {

    private val _fx = MutableStateFlow<Map<String, Double>>(emptyMap())
    val fx: StateFlow<Map<String, Double>> = _fx

    private val _coin = MutableStateFlow<Map<String, Double>>(emptyMap())
    val coin: StateFlow<Map<String, Double>> = _coin

    private val _lastUpdated = MutableStateFlow(0L)
    val lastUpdated: StateFlow<Long> = _lastUpdated

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    fun loadCache(prefs: SharedPreferences) {
        try {
            prefs.getString("fx_cache", null)?.let { s ->
                val o = JSONObject(s)
                _fx.value = o.keys().asSequence().associateWith { o.getDouble(it) }
            }
            prefs.getString("coin_cache", null)?.let { s ->
                val o = JSONObject(s)
                _coin.value = o.keys().asSequence().associateWith { o.getDouble(it) }
            }
            _lastUpdated.value = prefs.getLong("rates_time", 0L)
        } catch (_: Exception) {
        }
    }

    suspend fun refresh(prefs: SharedPreferences): Boolean {
        if (_refreshing.value) return false
        _refreshing.value = true
        var ok = false
        try {
            val fxBody = withContext(Dispatchers.IO) { httpGet("https://open.er-api.com/v6/latest/CNY") }
            if (fxBody != null) {
                try {
                    val rates = JSONObject(fxBody).getJSONObject("rates")
                    val map = mutableMapOf<String, Double>()
                    for (cur in FIAT_CURRENCIES) {
                        if (cur == "CNY") continue
                        val r = rates.optDouble(cur, 0.0)
                        if (r > 0) map[cur] = 1.0 / r
                    }
                    if (map.isNotEmpty()) {
                        _fx.value = map
                        prefs.edit().putString("fx_cache", JSONObject(map as Map<*, *>).toString()).apply()
                        ok = true
                    }
                } catch (_: Exception) {
                }
            }
            val ids = COIN_IDS.values.joinToString(",")
            val coinBody = withContext(Dispatchers.IO) {
                httpGet("https://api.coingecko.com/api/v3/simple/price?ids=$ids&vs_currencies=cny")
            }
            if (coinBody != null) {
                try {
                    val o = JSONObject(coinBody)
                    val map = mutableMapOf<String, Double>()
                    for ((symbol, id) in COIN_IDS) {
                        val p = o.optJSONObject(id)?.optDouble("cny", 0.0) ?: 0.0
                        if (p > 0) map[symbol] = p
                    }
                    if (map.isNotEmpty()) {
                        _coin.value = map
                        prefs.edit().putString("coin_cache", JSONObject(map as Map<*, *>).toString()).apply()
                        ok = true
                    }
                } catch (_: Exception) {
                }
            }
            if (ok) {
                val now = System.currentTimeMillis()
                _lastUpdated.value = now
                prefs.edit().putLong("rates_time", now).apply()
            }
        } finally {
            _refreshing.value = false
        }
        return ok
    }

    fun cnyValue(account: Account): Double? {
        if (account.currency == "CNY") return account.balance
        _coin.value[account.currency]?.let { return account.balance * it }
        _fx.value[account.currency]?.let { return account.balance * it }
        return null
    }

    fun rateToCny(currency: String): Double? = when {
        currency == "CNY" -> 1.0
        else -> _coin.value[currency] ?: _fx.value[currency]
    }

    fun cnyOf(amount: Double, currency: String): Double? = rateToCny(currency)?.let { amount * it }

    /** 按当前汇率/币价折算；缺价返回 null。 */
    fun convert(amount: Double, from: String, to: String): Double? {
        if (from == to) return amount
        val f = rateToCny(from) ?: return null
        val t = rateToCny(to) ?: return null
        return amount * f / t
    }

    private fun httpGet(url: String): String? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("User-Agent", "money-ledger-android")
            if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null
        } catch (_: Exception) {
            null
        }
    }
}