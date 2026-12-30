package cu.picta.adminstudio.core.network

object PictaConfig {
    const val API_HOST = "api.picta.cu"
    const val BASE_HOST = "https://$API_HOST"
    const val BASE_V1 = "$BASE_HOST/v1"
    const val BASE_V2 = "$BASE_HOST/v2"
    const val BASE_V3 = "$BASE_HOST/v3"
    const val OAUTH_TOKEN_URL = "$BASE_HOST/o/token/"

    // Public OAuth2 client_id used by the admin.picta.cu web client
    const val CLIENT_ID = "lBNcdmsTc5Om3N9MTP4Dy9Rnzc6eooPU4QVHVvS5"

    const val NATS_WS_URL = "wss://natio.picta.cu/notification"
    const val VIDEO_BASE_URL = "https://videos.picta.cu/"
    const val S3_VIDEO_URL = "https://s3.picta.cu/picta/"
    const val S3_SUBTITLE_URL = "https://s3.picta.cu/sub/"
    const val S3_IMAGE_URL = "https://s3.picta.cu/imagen/"
    const val PUBLIC_WEB_MEDIA_URL = "https://www.picta.cu/medias/"

    val ALLOWED_STORAGE_HOSTS = setOf("s3.picta.cu")

    // Legacy server-compatibility decoding key shipped in the public admin.picta.cu frontend bundle
    // for decoding /v2/usuario/me2/ (AES-128-ECB/PKCS5Padding). This is NOT a secret; transport
    // confidentiality relies on HTTPS (TLS). Do not change without matching server protocol changes.
    const val USER_PAYLOAD_KEY = "8A@bIUzA9Yukz!0G"

    val SKIP_AUTH_PREFIXES = listOf(
        S3_VIDEO_URL,
        S3_SUBTITLE_URL,
        S3_IMAGE_URL,
        VIDEO_BASE_URL,
        "https://image.tmdb.org",
        "https://api.opensubtitles.com",
        "https://s3.amazonaws.com"
    )
}
