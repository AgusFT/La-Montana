package ar.com.lamontana.mobile.data

import java.net.URI

/** La dirección pública de una instalación; nunca acepta credenciales ni rutas internas. */
fun printerAddress(input: String, allowHttp: Boolean): String {
    val uri = try { URI(input.trim()) } catch (_: Exception) { throw IllegalArgumentException("Ingresá la dirección completa de la web de la imprenta.") }
    require(uri.scheme?.lowercase() == "https" || allowHttp && uri.scheme?.lowercase() == "http") {
        "La dirección debe comenzar con https://."
    }
    require(!uri.host.isNullOrBlank() && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
        (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") && uri.port in -1..65535 && uri.port != 0) {
        "Ingresá sólo la dirección principal de la web, sin rutas ni parámetros."
    }
    return "${uri.scheme.lowercase()}://${uri.rawAuthority.lowercase()}"
}
