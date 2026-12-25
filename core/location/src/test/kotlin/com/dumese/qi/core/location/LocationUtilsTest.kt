package com.dumese.qi.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.dumese.qi.core.model.LocationProfile

class LocationUtilsTest {
    @Test
    fun `parses decimal geo and dms coordinates`() {
        val dec = CoordinateParser.parse("39.9087, 116.3975")
        assertNotNull(dec)
        assertEquals(39.9087, dec!!.latitude, 0.0001)
        assertEquals(116.3975, dec.longitude, 0.0001)

        val geo = CoordinateParser.parse("geo:35.6762,139.6503")
        assertNotNull(geo)
        assertEquals(35.6762, geo!!.latitude, 0.0001)

        val dms = CoordinateParser.parse("39°54'31\"N 116°23'51\"E")
        assertNotNull(dms)
        assertEquals(39.9086, dms!!.latitude, 0.001)
        assertEquals(116.3975, dms.longitude, 0.001)

        assertNull(CoordinateParser.parse("999.0, 200.0"))
        assertNull(CoordinateParser.parse("not coords"))
    }

    @Test
    fun `generates geolocation timezone and locale spoof script`() {
        val script = LocationScriptGenerator.generate(
            LocationProfile(
                name = "Tokyo",
                latitude = 35.6762,
                longitude = 139.6503,
                timeZone = "Asia/Tokyo",
                locale = "ja-JP",
            ),
        )
        assertTrue(script.contains("35.6762"))
        assertTrue(script.contains("Asia/Tokyo"))
        assertTrue(script.contains("ja-JP"))
        assertTrue(script.contains("navigator.geolocation.getCurrentPosition"))
        assertTrue(script.contains("Date.prototype.getTimezoneOffset"))
    }

    @Test
    fun `generates site override rules and parses tianditu responses`() {
        val script = LocationScriptGenerator.generateWithSiteRules(
            globalProfile = LocationProfile(name = "Global", latitude = 39.9, longitude = 116.4),
            siteRules = mapOf(
                "bank.example.com" to SiteLocationRule.UseReal,
                "ads.example.com" to SiteLocationRule.Block,
            ),
        )
        assertTrue(script.contains("'bank.example.com':{mode:'real'}"))
        assertTrue(script.contains("'ads.example.com':{mode:'block'}"))

        val search = TiandituApi.parseSearchResponse(
            """{"pois":[{"name":"天安门","address":"东城区","lonlat":"116.3975,39.9087"}]}""",
        )
        assertEquals(1, search.size)
        assertEquals(39.9087, search.first().latitude, 0.0001)

        val rev = TiandituApi.parseReverseGeocodeResponse(
            """{"result":{"formatted_address":"北京市东城区","addressComponent":{"nation":"中国"}}}""",
        )
        assertNotNull(rev)
        assertEquals("Asia/Shanghai", rev!!.recommendedTimeZone)
    }
}
