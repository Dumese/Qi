package com.dumese.qi.core.location

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@Serializable
data class PlaceSearchResult(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
)

@Serializable
data class ReverseGeocodeResult(
    val formattedAddress: String,
    val country: String = "",
    val recommendedTimeZone: String = "",
)

/**
 * URL builders and JSON response parsers for Tianditu Web APIs (search V2.0, geocode, WMTS tiles).
 * Tile URLs strictly use spherical Mercator (_w / EPSG:3857) for MapLibre compatibility.
 */
object TiandituApi {
    private val json = Json { ignoreUnknownKeys = true }

    fun tileUrlTemplate(
        key: String,
        satellite: Boolean = false,
        @Suppress("UNUSED_PARAMETER") englishLabels: Boolean = false,
    ): String {
        val baseLayer = if (satellite) "img" else "vec"
        return "https://t0.tianditu.gov.cn/${baseLayer}_w/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=$baseLayer&STYLE=default&TILEMATRIXSET=w&FORMAT=tiles&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}&tk=$key"
    }

    fun labelTileUrlTemplate(
        key: String,
        satellite: Boolean = false,
        englishLabels: Boolean = false,
    ): String {
        val labelLayer = when {
            satellite && englishLabels -> "eia"
            satellite -> "cia"
            englishLabels -> "eva"
            else -> "cva"
        }
        return "https://t1.tianditu.gov.cn/${labelLayer}_w/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=$labelLayer&STYLE=default&TILEMATRIXSET=w&FORMAT=tiles&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}&tk=$key"
    }

    fun buildSearchUrl(query: String, key: String, mapBound: String = "-180,-90,180,90"): String {
        val postStr = buildJsonObject {
            put("keyWord", query)
            put("level", 12)
            put("mapBound", mapBound)
            put("queryType", 1)
            put("start", 0)
            put("count", 10)
        }.toString()
        val encoded = URLEncoder.encode(postStr, StandardCharsets.UTF_8.name())
        return "https://api.tianditu.gov.cn/v2/search?postStr=$encoded&type=query&tk=${URLEncoder.encode(key, StandardCharsets.UTF_8.name())}"
    }

    fun buildReverseGeocodeUrl(latitude: Double, longitude: Double, key: String): String {
        val postStr = buildJsonObject {
            put("lon", longitude)
            put("lat", latitude)
            put("ver", 1)
        }.toString()
        val encoded = URLEncoder.encode(postStr, StandardCharsets.UTF_8.name())
        return "https://api.tianditu.gov.cn/geocoder?postStr=$encoded&type=geocode&tk=${URLEncoder.encode(key, StandardCharsets.UTF_8.name())}"
    }

    fun parseSearchResponse(body: String): List<PlaceSearchResult> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val pois = root["pois"]?.jsonArray ?: return@runCatching emptyList()
        pois.mapNotNull { el ->
            val obj = el.jsonObject
            val lonlat = obj["lonlat"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val parts = lonlat.split(',', ' ').filter { it.isNotBlank() }
            if (parts.size < 2) return@mapNotNull null
            val lng = parts[0].toDoubleOrNull() ?: return@mapNotNull null
            val lat = parts[1].toDoubleOrNull() ?: return@mapNotNull null
            PlaceSearchResult(
                name = obj["name"]?.jsonPrimitive?.content.orEmpty(),
                address = obj["address"]?.jsonPrimitive?.content.orEmpty(),
                latitude = lat,
                longitude = lng,
            )
        }
    }.getOrDefault(emptyList())

    fun parseReverseGeocodeResponse(body: String): ReverseGeocodeResult? = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val result = root["result"]?.jsonObject ?: return@runCatching null
        val address = result["formatted_address"]?.jsonPrimitive?.content.orEmpty()
        val comp = result["addressComponent"]?.jsonObject
        val nation = comp?.get("nation")?.jsonPrimitive?.content.orEmpty()
        val recommendedTz = if (nation.contains("中国") || nation.equals("China", ignoreCase = true)) {
            "Asia/Shanghai"
        } else {
            ""
        }
        ReverseGeocodeResult(
            formattedAddress = address,
            country = nation,
            recommendedTimeZone = recommendedTz,
        )
    }.getOrNull()
}
