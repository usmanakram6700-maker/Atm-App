package com.usman.atmwatcher

import com.usman.atmwatcher.model.DeviceHealthKeys
import com.usman.atmwatcher.model.ExtractedNode
import com.usman.atmwatcher.model.NodeBounds
import com.usman.atmwatcher.model.ParsedScreen
import com.usman.atmwatcher.parser.ScreenParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenParserTest {

    @Test
    fun parsesLoginScreenWhenPasswordNodePresent() {
        val nodes = listOf(
            ExtractedNode(text = "Username", bounds = NodeBounds(0, 100, 400, 150)),
            ExtractedNode(text = "", isPassword = true, bounds = NodeBounds(0, 200, 400, 250)),
            ExtractedNode(text = "Login", bounds = NodeBounds(0, 300, 400, 360))
        )
        val result = ScreenParser.parse(nodes)
        assertTrue(result is ParsedScreen.LoginRequired)
    }

    @Test
    fun parsesAtmListRows() {
        val nodes = listOf(
            ExtractedNode(text = "ATM ID: 0451-01", bounds = NodeBounds(10, 100, 500, 140)),
            ExtractedNode(text = "ATM Status: In Service", bounds = NodeBounds(10, 150, 500, 190)),
            ExtractedNode(text = "ATM ID: 0451-02", bounds = NodeBounds(10, 250, 500, 290)),
            ExtractedNode(text = "ATM Status: Out of Service", bounds = NodeBounds(10, 300, 500, 340))
        )
        val result = ScreenParser.parse(nodes) as ParsedScreen.AtmList
        assertEquals(2, result.rows.size)
        assertEquals("0451-01", result.rows[0].atmId)
        assertEquals("In Service", result.rows[0].status)
        assertEquals("0451-02", result.rows[1].atmId)
        assertEquals("Out of Service", result.rows[1].status)
    }

    @Test
    fun parsesAtmDetailsAndSumsCassettesWithSameDenomination() {
        val nodes = listOf(
            ExtractedNode(text = "Display ID: UBL-1024", bounds = NodeBounds(10, 50, 500, 90)),
            ExtractedNode(text = "Branch Code: 0451", bounds = NodeBounds(10, 100, 500, 140)),
            ExtractedNode(text = "ATM Make: NCR", bounds = NodeBounds(10, 150, 500, 190)),
            ExtractedNode(text = "IP Address: 10.1.2.3", bounds = NodeBounds(10, 200, 500, 240)),
            ExtractedNode(text = "Status: In Service", bounds = NodeBounds(10, 250, 500, 290)),
            ExtractedNode(text = "Branch: Shahrah-e-Faisal", bounds = NodeBounds(10, 300, 500, 340)),
            ExtractedNode(text = "Device Health Summary", bounds = NodeBounds(10, 360, 500, 400)),
            ExtractedNode(text = "Cash Dispenser", bounds = NodeBounds(20, 420, 240, 500)),
            ExtractedNode(text = "Encryptor", bounds = NodeBounds(260, 420, 480, 500)),
            ExtractedNode(text = "Journal Printer", bounds = NodeBounds(20, 520, 240, 600)),
            ExtractedNode(text = "Receipt Printer", bounds = NodeBounds(260, 520, 480, 600)),
            ExtractedNode(text = "Cash Status Summary", bounds = NodeBounds(10, 620, 500, 660)),
            ExtractedNode(text = "Cash Available: 1,250,000", bounds = NodeBounds(10, 670, 500, 710)),
            ExtractedNode(text = "CASSETTE 1", bounds = NodeBounds(10, 740, 500, 780)),
            ExtractedNode(text = "Denomination: 5000", bounds = NodeBounds(10, 790, 500, 830)),
            ExtractedNode(text = "Cash Available: 1,000,000", bounds = NodeBounds(10, 840, 500, 880)),
            ExtractedNode(text = "CASSETTE 2", bounds = NodeBounds(10, 900, 500, 940)),
            ExtractedNode(text = "Denomination: 1000", bounds = NodeBounds(10, 950, 500, 990)),
            ExtractedNode(text = "Cash Available: 150,000", bounds = NodeBounds(10, 1000, 500, 1040)),
            ExtractedNode(text = "CASSETTE 3", bounds = NodeBounds(10, 1060, 500, 1100)),
            ExtractedNode(text = "Denomination: 1000", bounds = NodeBounds(10, 1110, 500, 1150)),
            ExtractedNode(text = "Cash Available: 100,000", bounds = NodeBounds(10, 1160, 500, 1200))
        )

        val result = ScreenParser.parse(nodes) as ParsedScreen.AtmDetails
        val d = result.details
        assertEquals("UBL-1024", d.displayId)
        assertEquals("0451", d.branchCode)
        assertEquals("NCR", d.atmMake)
        assertEquals("10.1.2.3", d.ipAddress)
        assertEquals("In Service", d.status)
        assertEquals("Shahrah-e-Faisal", d.branchName)
        assertEquals(1_250_000L, d.totalCashAvailable)
        assertEquals(4, d.deviceHealthBounds.size)
        assertTrue(d.deviceHealthBounds.containsKey(DeviceHealthKeys.CASH_DISPENSER))

        // Cassette 2 (150,000) + Cassette 3 (100,000) must sum to 250,000 for Rs 1000
        assertEquals(1_000_000L, d.cashByDenomination[5000])
        assertEquals(250_000L, d.cashByDenomination[1000])
    }

    @Test
    fun parsesFlutterMultiLineContentDescriptionAtmList() {
        val nodes = listOf(
            ExtractedNode(
                text = "",
                contentDescription = "ATM ID: 0999-01\nATM Status: Link Down",
                bounds = NodeBounds(10, 100, 900, 220)
            ),
            ExtractedNode(
                text = "",
                contentDescription = "ATM ID: 0999-02\nATM Status: In Service",
                bounds = NodeBounds(10, 240, 900, 360)
            )
        )
        val result = ScreenParser.parse(nodes) as ParsedScreen.AtmList
        assertEquals(2, result.rows.size)
        assertEquals("0999-01", result.rows[0].atmId)
        assertEquals("Link Down", result.rows[0].status)
        assertEquals("0999-02", result.rows[1].atmId)
        assertEquals("In Service", result.rows[1].status)
    }

    @Test
    fun parsesUblDashboardScreen() {
        val nodes = listOf(
            ExtractedNode(text = "Dashboard", bounds = NodeBounds(0, 20, 400, 60)),
            ExtractedNode(text = "ATM Network Position", bounds = NodeBounds(0, 120, 400, 160)),
            ExtractedNode(text = "100.0%", bounds = NodeBounds(0, 220, 400, 260)),
            ExtractedNode(text = "OutOfCash", bounds = NodeBounds(20, 400, 200, 440)),
            ExtractedNode(text = "1", bounds = NodeBounds(350, 400, 400, 440)),
            ExtractedNode(text = "OutOfService", bounds = NodeBounds(20, 480, 200, 520)),
            ExtractedNode(text = "0", bounds = NodeBounds(350, 480, 400, 520)),
            ExtractedNode(text = "NonOperational", bounds = NodeBounds(20, 560, 200, 600)),
            ExtractedNode(text = "0", bounds = NodeBounds(350, 560, 400, 600)),
            ExtractedNode(text = "LowCash", bounds = NodeBounds(20, 640, 200, 680)),
            ExtractedNode(text = "2", bounds = NodeBounds(350, 640, 400, 680))
        )
        val result = ScreenParser.parse(nodes) as ParsedScreen.Dashboard
        assertEquals(100.0, result.metrics.networkPositionPercent!!, 0.01)
        assertEquals(1, result.metrics.outOfCash)
        assertEquals(0, result.metrics.outOfService)
        assertEquals(2, result.metrics.lowCash)
    }

    @Test
    fun parsesScrolledCassetteScreenWithoutDisplayId() {
        val nodes = listOf(
            ExtractedNode(text = "ATM Details", bounds = NodeBounds(0, 20, 400, 60)),
            ExtractedNode(text = "CASSETTE 3", bounds = NodeBounds(10, 200, 400, 240)),
            ExtractedNode(text = "Denomination: 1000", bounds = NodeBounds(10, 250, 400, 290)),
            ExtractedNode(text = "Cash Available: 0", bounds = NodeBounds(10, 450, 400, 490)),
            ExtractedNode(text = "CASSETTE 4", bounds = NodeBounds(10, 550, 400, 590)),
            ExtractedNode(text = "Denomination: 500", bounds = NodeBounds(10, 600, 400, 640)),
            ExtractedNode(text = "Cash Available: 264500", bounds = NodeBounds(10, 800, 400, 840))
        )
        val result = ScreenParser.parse(nodes) as ParsedScreen.AtmDetails
        assertEquals(null, result.details.displayId)
        assertEquals(2, result.details.cassettes.size)
        assertEquals(0L, result.details.cashByDenomination[1000])
        assertEquals(264_500L, result.details.cashByDenomination[500])
    }

    @Test
    fun parsesSessionNeedsAttentionDialogWithoutMisclassifyingAsLoginOrDown() {
        val nodes = listOf(
            ExtractedNode(text = "Alert", bounds = NodeBounds(40, 300, 500, 340)),
            ExtractedNode(text = "Your session has expired. Please login again.", bounds = NodeBounds(40, 360, 500, 420)),
            ExtractedNode(text = "OK", bounds = NodeBounds(200, 460, 340, 510))
        )
        val result = ScreenParser.parse(nodes)
        assertTrue(result is ParsedScreen.SessionNeedsAttention)
        val s = result as ParsedScreen.SessionNeedsAttention
        assertEquals("session", s.matchedKeyword)
    }
}
