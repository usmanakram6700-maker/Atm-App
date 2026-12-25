package com.usman.atmwatcher.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.usman.atmwatcher.model.AtmSnapshot
import com.usman.atmwatcher.model.CassetteReading
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single table persisting the last observed snapshot and currently open alert condition keys
 * per ATM ID (plus special "__SESSION__" and "__DASHBOARD__" rows).
 */
@Entity(tableName = "atm_snapshots")
data class AtmSnapshotEntity(
    @PrimaryKey
    val atmId: String,
    val status: String,
    val deviceHealthJson: String,
    val cashByDenominationJson: String,
    val activeConditionsJson: String,
    val timestamp: Long,
    val branchCode: String? = null,
    val branchName: String? = null,
    val atmMake: String? = null,
    val ipAddress: String? = null,
    val configLoad: String? = null,
    val totalCashAvailable: Long? = null,
    val cassettesJson: String = "",
    val lastConfirmedTimestamp: Long = 0L
) {
    fun toSnapshot(): AtmSnapshot = AtmSnapshot(
        atmId = atmId,
        status = status,
        deviceHealth = parseHealthMap(deviceHealthJson),
        cashByDenomination = parseCashMap(cashByDenominationJson),
        timestamp = timestamp,
        branchCode = branchCode,
        branchName = branchName,
        atmMake = atmMake,
        ipAddress = ipAddress,
        configLoad = configLoad,
        totalCashAvailable = totalCashAvailable,
        cassettes = parseCassettesMap(cassettesJson)
    )

    fun activeConditions(): Set<String> = parseStringSet(activeConditionsJson)

    companion object {
        const val SESSION_ROW_ID = "__SESSION__"
        const val DASHBOARD_ROW_ID = "__DASHBOARD__"

        fun fromSnapshot(
            snapshot: AtmSnapshot,
            activeConditions: Set<String>,
            lastConfirmedTimestamp: Long = snapshot.timestamp
        ): AtmSnapshotEntity = AtmSnapshotEntity(
            atmId = snapshot.atmId,
            status = snapshot.status,
            deviceHealthJson = serializeHealthMap(snapshot.deviceHealth),
            cashByDenominationJson = serializeCashMap(snapshot.cashByDenomination),
            activeConditionsJson = serializeStringSet(activeConditions),
            timestamp = snapshot.timestamp,
            branchCode = snapshot.branchCode,
            branchName = snapshot.branchName,
            atmMake = snapshot.atmMake,
            ipAddress = snapshot.ipAddress,
            configLoad = snapshot.configLoad,
            totalCashAvailable = snapshot.totalCashAvailable,
            cassettesJson = serializeCassettesMap(snapshot.cassettes),
            lastConfirmedTimestamp = lastConfirmedTimestamp
        )

        private fun serializeHealthMap(map: Map<String, Boolean>): String {
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, v) }
            return obj.toString()
        }

        private fun parseHealthMap(json: String): Map<String, Boolean> {
            if (json.isBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(json)
                val result = mutableMapOf<String, Boolean>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    result[key] = obj.getBoolean(key)
                }
                result
            }.getOrDefault(emptyMap())
        }

        private fun serializeCashMap(map: Map<Int, Long>): String {
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k.toString(), v) }
            return obj.toString()
        }

        private fun parseCashMap(json: String): Map<Int, Long> {
            if (json.isBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(json)
                val result = mutableMapOf<Int, Long>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val denom = key.toIntOrNull()
                    if (denom != null) {
                        result[denom] = obj.getLong(key)
                    }
                }
                result
            }.getOrDefault(emptyMap())
        }

        private fun serializeCassettesMap(map: Map<Int, CassetteReading>): String {
            val arr = JSONArray()
            map.values.sortedBy { it.cassetteNumber }.forEach { c ->
                val obj = JSONObject()
                obj.put("n", c.cassetteNumber)
                obj.put("d", c.denomination)
                obj.put("c", c.cashAvailable)
                arr.put(obj)
            }
            return arr.toString()
        }

        private fun parseCassettesMap(json: String): Map<Int, CassetteReading> {
            if (json.isBlank()) return emptyMap()
            return runCatching {
                val arr = JSONArray(json)
                val result = linkedMapOf<Int, CassetteReading>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val n = obj.getInt("n")
                    result[n] = CassetteReading(
                        cassetteNumber = n,
                        denomination = obj.getInt("d"),
                        cashAvailable = obj.getLong("c")
                    )
                }
                result
            }.getOrDefault(emptyMap())
        }

        private fun serializeStringSet(set: Set<String>): String {
            val arr = JSONArray()
            set.forEach { arr.put(it) }
            return arr.toString()
        }

        private fun parseStringSet(json: String): Set<String> {
            if (json.isBlank()) return emptySet()
            return runCatching {
                val arr = JSONArray(json)
                val result = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    result.add(arr.getString(i))
                }
                result
            }.getOrDefault(emptySet())
        }
    }
}
