package com.dumese.qi.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.dumese.qi.core.model.LocationProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder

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
        assertNull(CoordinateParser.parse("39°60'0\"N 116°0'0\"E"))
        assertNull(CoordinateParser.parse("39°0'60\"N 116°0'0\"E"))
        assertNull(CoordinateParser.parse("39°0'0\"N 116°60'0\"E"))
        assertNull(CoordinateParser.parse("39°0'0\"N 116°0'60\"E"))
        assertNull(CoordinateParser.parse("NaN, 116.0"))
        assertNull(CoordinateParser.parse("39.0, Infinity"))
        assertNotNull(CoordinateParser.parse("39°59'59.9\"N 116°59'59.9\"E"))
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
        assertTrue(script.contains("Date.prototype.toLocaleString"))
        assertTrue(script.contains("Date.prototype.toLocaleDateString"))
        assertTrue(script.contains("Date.prototype.toLocaleTimeString"))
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

    @Test
    fun `validates profile numeric timezone and locale fields`() {
        assertEquals(15.5f, LocationProfileValidator.parseAccuracy("15.5"))
        assertNull(LocationProfileValidator.parseAccuracy("0"))
        assertNull(LocationProfileValidator.parseAccuracy("-1"))
        assertNull(LocationProfileValidator.parseAccuracy("NaN"))
        assertNull(LocationProfileValidator.parseAccuracy("Infinity"))
        assertNull(LocationProfileValidator.parseAccuracy("1e39"))

        assertEquals(-12.5, LocationProfileValidator.parseAltitude("-12.5")!!, 0.0)
        assertNull(LocationProfileValidator.parseAltitude("NaN"))
        assertNull(LocationProfileValidator.parseAltitude("Infinity"))
        assertNull(LocationProfileValidator.parseAltitude("1e309"))

        assertEquals("", LocationProfileValidator.normalizeTimeZone(""))
        assertEquals("Asia/Tokyo", LocationProfileValidator.normalizeTimeZone(" Asia/Tokyo "))
        assertNull(LocationProfileValidator.normalizeTimeZone("Mars/Olympus"))

        assertEquals("", LocationProfileValidator.normalizeLocale(""))
        assertEquals("ja-JP", LocationProfileValidator.normalizeLocale("ja-JP"))
        assertEquals("zh-Hant-TW", LocationProfileValidator.normalizeLocale("zh-hant-tw"))
        assertNull(LocationProfileValidator.normalizeLocale("en_US"))
        assertNull(LocationProfileValidator.normalizeLocale("not a locale"))

        val valid = LocationProfile(name = "Tokyo", latitude = 35.6, longitude = 139.6)
        assertTrue(LocationProfileValidator.isValid(valid))
        assertFalse(LocationProfileValidator.isValid(valid.copy(accuracy = Float.NaN)))
        assertFalse(LocationProfileValidator.isValid(valid.copy(altitude = Double.POSITIVE_INFINITY)))
        assertFalse(LocationProfileValidator.isValid(valid.copy(latitude = 91.0)))
        assertFalse(LocationProfileValidator.isValid(valid.copy(timeZone = "Bad/Zone")))
        assertFalse(LocationProfileValidator.isValid(valid.copy(locale = "en_US")))
    }

    @Test
    fun `encodes tianditu queries as valid json`() {
        val searchUrl = TiandituApi.buildSearchUrl("quote\" slash\\ line\n中文", "tk", "-1,2,3,4")
        val encoded = URI(searchUrl).rawQuery.substringAfter("postStr=").substringBefore("&")
        val payload = Json.parseToJsonElement(URLDecoder.decode(encoded, "UTF-8")).jsonObject
        assertEquals("quote\" slash\\ line\n中文", payload["keyWord"]!!.jsonPrimitive.content)
        assertEquals("-1,2,3,4", payload["mapBound"]!!.jsonPrimitive.content)
        assertEquals("12", payload["level"]!!.jsonPrimitive.content)

        val reverseUrl = TiandituApi.buildReverseGeocodeUrl(39.9087, 116.3975, "tk")
        val reverseEncoded = URI(reverseUrl).rawQuery.substringAfter("postStr=").substringBefore("&")
        val reversePayload = Json.parseToJsonElement(URLDecoder.decode(reverseEncoded, "UTF-8")).jsonObject
        assertEquals("39.9087", reversePayload["lat"]!!.jsonPrimitive.content)
        assertEquals("116.3975", reversePayload["lon"]!!.jsonPrimitive.content)
    }
}
