package cat.temps.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Meteocat XEMA active station metadata row from Socrata dataset `yqwd-vj5e`.
 * CRITICAL: Socrata serializes ALL numeric columns (`latitud`, `longitud`, `altitud`) as JSON strings.
 */
@Serializable
data class XemaStationDto(
    @SerialName("codi_estacio")
    val codiEstacio: String? = null,
    @SerialName("nom_estacio")
    val nomEstacio: String? = null,
    val latitud: String? = null,
    val longitud: String? = null,
    val altitud: String? = null,
    @SerialName("nom_municipi")
    val nomMunicipi: String? = null,
    @SerialName("nom_comarca")
    val nomComarca: String? = null,
    @SerialName("nom_provincia")
    val nomProvincia: String? = null,
    @SerialName("codi_estat_ema")
    val codiEstatEma: String? = null,
    @SerialName("nom_estat_ema")
    val nomEstatEma: String? = null,
)

/**
 * Meteocat XEMA semi-hourly reading row from Socrata dataset `nzvn-apee`.
 * CRITICAL:
 * - `valor_lectura` is serialized as a JSON String.
 * - `data_lectura` is UTC without a trailing `Z` (e.g. `"2026-12-06T13:00:00.000"`).
 * - `codi_estat` is OMITTED (`null`) on live readings; NEVER filter `codi_estat='V'`.
 */
@Serializable
data class XemaReadingDto(
    val id: String? = null,
    @SerialName("codi_estacio")
    val codiEstacio: String? = null,
    @SerialName("codi_variable")
    val codiVariable: String? = null,
    @SerialName("data_lectura")
    val dataLectura: String? = null,
    @SerialName("data_extrem")
    val dataExtrem: String? = null,
    @SerialName("valor_lectura")
    val valorLectura: String? = null,
    @SerialName("codi_estat")
    val codiEstat: String? = null,
    @SerialName("codi_base")
    val codiBase: String? = null,
)
