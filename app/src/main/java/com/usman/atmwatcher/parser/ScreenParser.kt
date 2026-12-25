package com.usman.atmwatcher.parser

import com.usman.atmwatcher.model.AtmDetailsParsed
import com.usman.atmwatcher.model.AtmListRow
import com.usman.atmwatcher.model.CassetteReading
import com.usman.atmwatcher.model.DashboardMetrics
import com.usman.atmwatcher.model.DeviceHealthKeys
import com.usman.atmwatcher.model.ExtractedNode
import com.usman.atmwatcher.model.NodeBounds
import com.usman.atmwatcher.model.ParsedScreen

/**
 * Parses extracted UI nodes (from AccessibilityNodeInfo / Flutter Semantics or ML Kit OCR) into
 * structured ATM Watcher screens tailored to the UBL ATM Monitoring app:
 *  - [ParsedScreen.LoginRequired]
 *  - [ParsedScreen.Dashboard]
 *  - [ParsedScreen.AtmDetails] (including scrolled-down Cassette 1..4 views)
 *  - [ParsedScreen.AtmList]
 *  - [ParsedScreen.Unknown]
 */
object ScreenParser {

    private val ATM_ID_INLINE = Regex("""ATM\s*ID\s*[:\-]?\s*([A-Za-z0-9_\-/]+)""", RegexOption.IGNORE_CASE)
    private val ATM_STATUS_INLINE = Regex("""(?:ATM\s*)?Status\s*[:\-]?\s*(.+)""", RegexOption.IGNORE_CASE)
    private val DISPLAY_ID_INLINE = Regex("""Display\s*ID\s*[:\-]?\s*([A-Za-z0-9_\-/]+)""", RegexOption.IGNORE_CASE)
    private val BRANCH_CODE_INLINE = Regex("""Branch\s*Code\s*[:\-]?\s*([A-Za-z0-9_\-/]+)""", RegexOption.IGNORE_CASE)
    private val CONFIG_LOAD_INLINE = Regex("""Config\s*Load\s*[:\-]?\s*([0-9.]+%?)""", RegexOption.IGNORE_CASE)
    private val ATM_MAKE_INLINE = Regex("""ATM\s*Make\s*[:\-]?\s*([A-Za-z0-9_\- ]+)""", RegexOption.IGNORE_CASE)
    private val IP_ADDRESS_INLINE = Regex("""IP\s*Address\s*[:\-]?\s*([0-9.]+)""", RegexOption.IGNORE_CASE)
    private val STATUS_INLINE = Regex("""^(?:ATM\s*)?Status\s*[:\-]?\s*(.+)""", RegexOption.IGNORE_CASE)
    private val BRANCH_INLINE = Regex("""^Branch(?!\s*Code)\s*[:\-]\s*(.+)""", RegexOption.IGNORE_CASE)
    private val PERCENT_REGEX = Regex("""(\d+(?:\.\d+)?)\s*%""")

    private val CASSETTE_HEADER = Regex("""CASSETTE\s*#?\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val DENOMINATION_INLINE = Regex("""Denomination\s*[:\-]?\s*(?:Rs\.?|PKR)?\s*([0-9,]+)""", RegexOption.IGNORE_CASE)
    private val CASH_AVAILABLE_INLINE = Regex("""Cash\s*Available\s*[:\-]?\s*(?:Rs\.?|PKR)?\s*([0-9,]+)""", RegexOption.IGNORE_CASE)

    fun extractReadableLines(rawNodes: List<ExtractedNode>): List<String> {
        val sorted = rawNodes.sortedWith(
            compareBy<ExtractedNode> { it.bounds.top / 16 }.thenBy { it.bounds.left }
        )
        return buildLines(sorted)
    }

    val DEFAULT_SESSION_KEYWORDS = listOf(
        "session",
        "expired",
        "timeout",
        "please login again",
        "try again"
    )

    fun parse(
        rawNodes: List<ExtractedNode>,
        sessionKeywords: List<String> = DEFAULT_SESSION_KEYWORDS
    ): ParsedScreen {
        if (rawNodes.isEmpty()) return ParsedScreen.Unknown

        val nodes = rawNodes.sortedWith(
            compareBy<ExtractedNode> { it.bounds.top / 16 }.thenBy { it.bounds.left }
        )

        // 1. Check for Login screen first
        if (isLoginScreen(nodes)) {
            return ParsedScreen.LoginRequired
        }

        val lines = buildLines(nodes)

        // 2. Check for Session-expired / timeout dialog, toast, or snackbar wording
        val sessionMatch = findSessionAttentionMatch(lines, sessionKeywords)
        if (sessionMatch != null) {
            return ParsedScreen.SessionNeedsAttention(
                matchedText = sessionMatch.first,
                matchedKeyword = sessionMatch.second
            )
        }

        // 3. Check for Dashboard screen (ATM Network Position + OutOfCash/OutOfService/NonOperational/LowCash)
        val dashboard = tryParseDashboard(nodes, lines)
        if (dashboard != null) {
            return ParsedScreen.Dashboard(dashboard)
        }

        // 4. Check for ATM Details screen (top view with Display ID/Device Health OR scrolled Cassette view)
        val details = tryParseAtmDetails(nodes, lines)
        if (details != null) {
            return ParsedScreen.AtmDetails(details)
        }

        // 5. Check for ATM List screen (rows with "ATM ID: <id>" and "ATM Status: <status>")
        val listRows = tryParseAtmList(lines)
        if (listRows.isNotEmpty()) {
            return ParsedScreen.AtmList(listRows)
        }

        return ParsedScreen.Unknown
    }

    private fun findSessionAttentionMatch(
        lines: List<String>,
        keywords: List<String>
    ): Pair<String, String>? {
        val cleanKeywords = keywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (cleanKeywords.isEmpty()) return null
        for (line in lines) {
            val lower = line.lowercase()
            for (kw in cleanKeywords) {
                if (lower.contains(kw)) {
                    return line to kw
                }
            }
        }
        return null
    }

    private fun isLoginScreen(nodes: List<ExtractedNode>): Boolean {
        if (nodes.any { it.isPassword }) return true

        val allText = nodes.flatMap { node ->
            listOfNotNull(
                node.text.takeIf { it.isNotBlank() },
                node.contentDescription?.takeIf { it.isNotBlank() },
                node.hintText?.takeIf { it.isNotBlank() }
            )
        }.joinToString(" ").lowercase()

        val hasAtmContent = allText.contains("atm status") ||
            allText.contains("atm network position") ||
            allText.contains("device health") ||
            allText.contains("cassette") ||
            allText.contains("display id")
        if (hasAtmContent) return false

        val hasLoginButton = nodes.any { node ->
            val candidates = listOfNotNull(node.text, node.contentDescription)
            candidates.any { raw ->
                val label = raw.trim().lowercase()
                label == "login" || label == "log in" || label == "sign in"
            }
        }
        val hasCredentialPrompt = allText.contains("password") ||
            allText.contains("username") ||
            allText.contains("user id") ||
            allText.contains("mpin") ||
            allText.contains("enter pin") ||
            allText.contains("fingerprint") ||
            allText.contains("face id") ||
            allText.contains("biometric")

        return hasLoginButton && hasCredentialPrompt
    }

    private fun buildLines(nodes: List<ExtractedNode>): List<String> {
        val result = mutableListOf<String>()
        for (node in nodes) {
            val sources = linkedSetOf<String>()
            if (node.text.isNotBlank()) sources.add(node.text)
            if (!node.contentDescription.isNullOrBlank()) sources.add(node.contentDescription)

            for (raw in sources) {
                raw.lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { result.add(it) }
            }
        }
        return result
    }

    private fun tryParseDashboard(
        nodes: List<ExtractedNode>,
        lines: List<String>
    ): DashboardMetrics? {
        val joinedLower = lines.joinToString("\n").lowercase()
        val isDashboard = joinedLower.contains("atm network position") ||
            (joinedLower.contains("outofcash") && joinedLower.contains("outofservice")) ||
            (joinedLower.contains("out of cash") && joinedLower.contains("out of service"))
        if (!isDashboard) return null

        val pct = lines.firstNotNullOfOrNull { line ->
            PERCENT_REGEX.find(line)?.groupValues?.get(1)?.toDoubleOrNull()
        }

        val outOfCash = extractDashboardCount(nodes, lines, "OutOfCash") ?: 0
        val outOfService = extractDashboardCount(nodes, lines, "OutOfService") ?: 0
        val nonOperational = extractDashboardCount(nodes, lines, "NonOperational") ?: 0
        val lowCash = extractDashboardCount(nodes, lines, "LowCash") ?: 0

        return DashboardMetrics(
            networkPositionPercent = pct,
            outOfCash = outOfCash,
            outOfService = outOfService,
            nonOperational = nonOperational,
            lowCash = lowCash
        )
    }

    private fun extractDashboardCount(
        nodes: List<ExtractedNode>,
        lines: List<String>,
        label: String
    ): Int? {
        // 1. Check inline or next line in reading order
        val inline = Regex("""${label.replace(" ", "\\s*")}\s*[:\-]?\s*(\d+)""", RegexOption.IGNORE_CASE)
        for (i in lines.indices) {
            val line = lines[i]
            val match = inline.find(line)
            if (match != null) {
                return match.groupValues[1].toIntOrNull()
            }
            if (line.replace(" ", "").equals(label, ignoreCase = true)) {
                val next = lines.getOrNull(i + 1)?.trim()
                val num = next?.toIntOrNull()
                if (num != null) return num
            }
        }

        // 2. Spatial row match: find numeric node on the same horizontal row (handles OCR Y-jitter)
        val labelNode = nodes.firstOrNull { node ->
            val txt = node.text.ifBlank { node.contentDescription.orEmpty() }
            txt.replace(" ", "").equals(label, ignoreCase = true) && !node.bounds.isEmpty
        } ?: return null

        val rowNumNode = nodes
            .filter { node ->
                val txt = node.text.ifBlank { node.contentDescription.orEmpty() }.trim()
                txt.toIntOrNull() != null &&
                    !node.bounds.isEmpty &&
                    node.bounds.left > labelNode.bounds.left &&
                    kotlin.math.abs(node.bounds.centerY - labelNode.bounds.centerY) <= 80
            }
            .minByOrNull { kotlin.math.abs(it.bounds.centerY - labelNode.bounds.centerY) }

        return rowNumNode?.let { it.text.ifBlank { it.contentDescription.orEmpty() }.trim().toIntOrNull() }
    }

    private fun tryParseAtmList(lines: List<String>): List<AtmListRow> {
        val rows = mutableListOf<AtmListRow>()
        var currentId: String? = null
        var currentStatus: String? = null
        var currentMake: String? = null
        var currentBranch: String? = null

        fun flushRow() {
            val id = currentId
            val st = currentStatus
            if (id != null && st != null) {
                rows.add(
                    AtmListRow(
                        atmId = id,
                        status = st,
                        atmMake = currentMake,
                        branch = currentBranch
                    )
                )
            }
            currentId = null
            currentStatus = null
            currentMake = null
            currentBranch = null
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]

            val idMatch = ATM_ID_INLINE.find(line)
            if (idMatch != null) {
                val extracted = idMatch.groupValues[1].trim()
                if (extracted.isNotEmpty()) {
                    if (currentId != null && currentStatus != null) flushRow()
                    currentId = extracted
                }
            } else if (line.equals("ATM ID", ignoreCase = true) || line.equals("ATM ID:", ignoreCase = true)) {
                val nextVal = lines.getOrNull(i + 1)?.trim()
                if (!nextVal.isNullOrEmpty() && !nextVal.contains("Status", ignoreCase = true)) {
                    if (currentId != null && currentStatus != null) flushRow()
                    currentId = nextVal
                    i++
                }
            }

            if (currentId != null) {
                val statusMatch = ATM_STATUS_INLINE.find(line)
                if (statusMatch != null) {
                    val statusVal = statusMatch.groupValues[1].trim()
                    if (statusVal.isNotEmpty() && !statusVal.equals("Count", ignoreCase = true)) {
                        currentStatus = statusVal
                    }
                } else if (line.equals("ATM Status", ignoreCase = true) || line.equals("ATM Status:", ignoreCase = true)) {
                    val nextVal = lines.getOrNull(i + 1)?.trim()
                    if (!nextVal.isNullOrEmpty()) {
                        currentStatus = nextVal
                        i++
                    }
                }

                val makeMatch = ATM_MAKE_INLINE.find(line)
                if (makeMatch != null) {
                    currentMake = makeMatch.groupValues[1].substringBefore("Branch").trim().ifEmpty { null }
                }
                val branchMatch = Regex("""Branch\s*[:\-]\s*([A-Za-z0-9_\- ]+)""", RegexOption.IGNORE_CASE).find(line)
                if (branchMatch != null && !line.contains("Branches Wise", ignoreCase = true)) {
                    currentBranch = branchMatch.groupValues[1].trim().ifEmpty { null }
                }
            }

            i++
        }
        flushRow()

        return rows.distinctBy { it.atmId }
    }

    private fun tryParseAtmDetails(
        nodes: List<ExtractedNode>,
        lines: List<String>
    ): AtmDetailsParsed? {
        val joinedLower = lines.joinToString("\n").lowercase()
        val looksLikeDetails = joinedLower.contains("display id") ||
            joinedLower.contains("device health") ||
            joinedLower.contains("cash status") ||
            joinedLower.contains("cassette") ||
            joinedLower.contains("atm details")

        if (!looksLikeDetails) return null

        val displayId = extractField(lines, DISPLAY_ID_INLINE, listOf("Display ID", "Display ID:"))
            ?: extractField(lines, ATM_ID_INLINE, listOf("ATM ID", "ATM ID:"))

        val branchCode = extractField(lines, BRANCH_CODE_INLINE, listOf("Branch Code", "Branch Code:"))
        val configLoad = extractField(lines, CONFIG_LOAD_INLINE, listOf("Config Load", "Config Load:"))
        val atmMake = extractField(lines, ATM_MAKE_INLINE, listOf("ATM Make", "ATM Make:"))
        val ipAddress = extractField(lines, IP_ADDRESS_INLINE, listOf("IP Address", "IP Address:"))
        val status = extractField(lines, STATUS_INLINE, listOf("Status", "Status:", "ATM Status", "ATM Status:"))
        val branchName = extractField(lines, BRANCH_INLINE, listOf("Branch", "Branch:"))

        // Locate Device Health Summary boxes so ColorSampler can sample their background color
        val healthBounds = mutableMapOf<String, NodeBounds>()
        for (deviceName in DeviceHealthKeys.ALL) {
            val matchingNode = nodes.firstOrNull { node ->
                val txt = node.text.ifBlank { node.contentDescription.orEmpty() }
                txt.contains(deviceName, ignoreCase = true) && !node.bounds.isEmpty
            }
            if (matchingNode != null) {
                healthBounds[deviceName] = matchingNode.bounds
            }
        }

        // Parse total Cash Available (before the first CASSETTE card) and per-cassette cards
        var totalCashAvailable: Long? = null
        val cassettes = mutableListOf<CassetteReading>()
        val cashByDenomination = mutableMapOf<Int, Long>()

        var inCassetteSection = false
        var currentCassetteNum: Int? = null
        var pendingDenomination: Int? = null
        var pendingCassetteCash: Long? = null

        fun flushCassette() {
            val denom = pendingDenomination
            val cash = pendingCassetteCash
            if (denom != null && denom > 0 && cash != null && cash >= 0) {
                val cNum = currentCassetteNum ?: (cassettes.size + 1)
                cassettes.add(
                    CassetteReading(
                        cassetteNumber = cNum,
                        denomination = denom,
                        cashAvailable = cash
                    )
                )
                cashByDenomination[denom] = (cashByDenomination[denom] ?: 0L) + cash
            }
            pendingDenomination = null
            pendingCassetteCash = null
        }

        var idx = 0
        while (idx < lines.size) {
            val line = lines[idx]

            val cassetteMatch = CASSETTE_HEADER.find(line)
            if (cassetteMatch != null) {
                flushCassette()
                inCassetteSection = true
                currentCassetteNum = cassetteMatch.groupValues[1].toIntOrNull()
                idx++
                continue
            }

            val denomMatch = DENOMINATION_INLINE.find(line)
            if (denomMatch != null) {
                inCassetteSection = true
                pendingDenomination = parseNumber(denomMatch.groupValues[1])?.toInt()
                if (pendingDenomination != null && pendingCassetteCash != null) {
                    flushCassette()
                }
                idx++
                continue
            } else if (line.equals("Denomination", ignoreCase = true) || line.equals("Denomination:", ignoreCase = true)) {
                inCassetteSection = true
                pendingDenomination = parseNumber(lines.getOrNull(idx + 1))?.toInt()
                if (pendingDenomination != null && pendingCassetteCash != null) {
                    flushCassette()
                }
                idx += 2
                continue
            }

            val cashMatch = CASH_AVAILABLE_INLINE.find(line)
            if (cashMatch != null) {
                val amount = parseNumber(cashMatch.groupValues[1])
                if (amount != null) {
                    if (!inCassetteSection && totalCashAvailable == null) {
                        totalCashAvailable = amount
                    } else {
                        pendingCassetteCash = amount
                        if (pendingDenomination != null) {
                            flushCassette()
                        }
                    }
                }
                idx++
                continue
            } else if (line.equals("Cash Available", ignoreCase = true) || line.equals("Cash Available:", ignoreCase = true)) {
                val amount = parseNumber(lines.getOrNull(idx + 1))
                if (amount != null) {
                    if (!inCassetteSection && totalCashAvailable == null) {
                        totalCashAvailable = amount
                    } else {
                        pendingCassetteCash = amount
                        if (pendingDenomination != null) {
                            flushCassette()
                        }
                    }
                    idx += 2
                    continue
                }
            }

            idx++
        }
        flushCassette()

        // Require either a displayId OR at least one cassette/total cash/health box so we don't match empty headers
        if (displayId == null && cassettes.isEmpty() && totalCashAvailable == null && healthBounds.isEmpty()) {
            return null
        }

        return AtmDetailsParsed(
            displayId = displayId,
            status = status,
            branchCode = branchCode,
            branchName = branchName,
            atmMake = atmMake,
            ipAddress = ipAddress,
            configLoad = configLoad,
            totalCashAvailable = totalCashAvailable,
            cashByDenomination = cashByDenomination,
            cassettes = cassettes,
            deviceHealthBounds = healthBounds
        )
    }

    private fun extractField(
        lines: List<String>,
        inlineRegex: Regex,
        exactLabels: List<String>
    ): String? {
        for (i in lines.indices) {
            val line = lines[i]
            val match = inlineRegex.find(line)
            if (match != null) {
                val v = match.groupValues[1].trim()
                if (v.isNotEmpty() && !v.equals(":", ignoreCase = true)) {
                    return v
                }
            }
            if (exactLabels.any { line.equals(it, ignoreCase = true) }) {
                val next = lines.getOrNull(i + 1)?.trim()
                if (!next.isNullOrEmpty()) {
                    return next
                }
            }
        }
        return null
    }

    private fun parseNumber(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(Regex("[^0-9]"), "")
        return cleaned.toLongOrNull()
    }
}
