package app.nimbeat.tidalpoc

/**
 * Datos de la API no oficial de Tidal, tomados de python-tidal (EbbLabs/python-tidal).
 * Los identificadores de cliente van fijos solo en esta prueba (decidido por el usuario).
 */
object TidalConfig {
    const val API_V1 = "https://api.tidal.com/v1/"
    const val TOKEN_URL = "https://auth.tidal.com/v1/oauth2/token"
    const val DEVICE_AUTH_URL = "https://auth.tidal.com/v1/oauth2/device_authorization"
    const val PKCE_AUTH_URL = "https://login.tidal.com/authorize"
    const val PKCE_REDIRECT = "https://tidal.com/android/login/auth"

    // Login con código (como en una TV): llega hasta calidad CD.
    const val DEVICE_CLIENT_ID = "fX2JxdmntZWK0ixT"
    const val DEVICE_CLIENT_SECRET = "1Nn9AfDAjxrgJFJbKNWLeAyKGVGmINuXPPLHVXAvxAg="

    // Login web (PKCE): el único cliente con acceso a Hi-Res.
    const val PKCE_CLIENT_ID = "6BDSRdpK9hqEBTgU"
    const val PKCE_CLIENT_SECRET = "xeuPmY7nbpZ9IIbLAcQ93shka1VNheUAqN6IcszjTG8="

    const val CLIENT_VERSION = "2025.7.16"
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12; wv) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Version/4.0 Chrome/91.0.4472.114 Safari/537.36"
}
