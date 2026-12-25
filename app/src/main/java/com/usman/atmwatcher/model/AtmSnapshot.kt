package com.usman.atmwatcher.model

object DeviceHealthKeys {
    const val CASH_DISPENSER = "Cash Dispenser"
    const val ENCRYPTOR = "Encryptor"
    const val JOURNAL_PRINTER = "Journal Printer"
    const val RECEIPT_PRINTER = "Receipt Printer"

    val ALL = listOf(
        CASH_DISPENSER,
        ENCRYPTOR,
        JOURNAL_PRINTER,
        RECEIPT_PRINTER
    )
}

data class CassetteReading(
    val cassetteNumber: Int,
    val denomination: Int,
    val cashAvailable: Long
)

data class DashboardMetrics(
    val networkPositionPercent: Double? = null,
    val outOfCash: Int = 0,
    val outOfService: Int = 0,
    val nonOperational: Int = 0,
    val lowCash: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Core snapshot of an ATM's observed on-screen state.
 */
data class AtmSnapshot(
    val atmId: String,
    val status: String,
    val deviceHealth: Map<String, Boolean>,
    val cashByDenomination: Map<Int, Long>,
    val timestamp: Long,
    val branchCode: String? = null,
    val branchName: String? = null,
    val atmMake: String? = null,
    val ipAddress: String? = null,
    val configLoad: String? = null,
    val totalCashAvailable: Long? = null,
    val cassettes: Map<Int, CassetteReading> = emptyMap()
) {
    /**
     * Computes notes remaining for a given denomination: cashAvailable / denomination.
     */
    fun notesRemaining(denomination: Int): Long {
        if (denomination <= 0) return 0L
        val cash = cashByDenomination[denomination] ?: return 0L
        return cash / denomination
    }

    /**
     * Returns notes remaining for every denomination present in [cashByDenomination].
     */
    fun allNotesRemaining(): Map<Int, Long> =
        cashByDenomination
            .filterKeys { it > 0 }
            .mapValues { (denom, cash) -> cash / denom }

    /**
     * Best available total cash across all cassettes (prefers explicit Cash Status Summary
     * total if present, otherwise sums all cassettes/denominations).
     */
    fun effectiveTotalCash(): Long? {
        if (totalCashAvailable != null) return totalCashAvailable
        if (cashByDenomination.isNotEmpty()) return cashByDenomination.values.sum()
        if (cassettes.isNotEmpty()) return cassettes.values.sumOf { it.cashAvailable }
        return null
    }
}

enum class AlertSeverity {
    CRITICAL,
    WARNING,
    RECOVERED,
    INFO
}

enum class OverlayState {
    GREEN,
    RED,
    AMBER,
    GRAY
}

data class AlertEvent(
    val atmId: String,
    val conditionKey: String,
    val severity: AlertSeverity,
    val title: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Pure Kotlin bounds representation so parsers stay unit-testable on the JVM.
 */
data class NodeBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val isEmpty: Boolean get() = width <= 0 || height <= 0
}

/**
 * Text/UI element extracted either from AccessibilityNodeInfo or ML Kit OCR.
 * Note: password field text is NEVER stored here.
 */
data class ExtractedNode(
    val text: String,
    val contentDescription: String? = null,
    val hintText: String? = null,
    val viewId: String? = null,
    val className: String? = null,
    val isPassword: Boolean = false,
    val bounds: NodeBounds = NodeBounds(0, 0, 0, 0)
)

data class AtmListRow(
    val atmId: String,
    val status: String,
    val atmMake: String? = null,
    val branch: String? = null
)

data class AtmDetailsParsed(
    val displayId: String?,
    val status: String?,
    val branchCode: String? = null,
    val branchName: String? = null,
    val atmMake: String? = null,
    val ipAddress: String? = null,
    val configLoad: String? = null,
    val totalCashAvailable: Long? = null,
    val cashByDenomination: Map<Int, Long> = emptyMap(),
    val cassettes: List<CassetteReading> = emptyList(),
    val deviceHealthBounds: Map<String, NodeBounds> = emptyMap(),
    val deviceHealthExplicit: Map<String, Boolean> = emptyMap()
)

sealed class ParsedScreen {
    data object LoginRequired : ParsedScreen()
    data class SessionNeedsAttention(
        val matchedText: String,
        val matchedKeyword: String
    ) : ParsedScreen()
    data class Dashboard(val metrics: DashboardMetrics) : ParsedScreen()
    data class AtmList(val rows: List<AtmListRow>) : ParsedScreen()
    data class AtmDetails(val details: AtmDetailsParsed) : ParsedScreen()
    data object Unknown : ParsedScreen()
}
