package com.example.vpn

/**
 * Official SafeSearch hostname mapping (dynamic upstream resolution — zero hardcoded IPs).
 */
object SafeSearchHelper {

    const val TARGET_GOOGLE = "forcesafesearch.google.com"
    const val TARGET_YOUTUBE = "restrict.youtube.com"
    const val TARGET_BING = "strict.bing.com"

    private val GOOGLE_REGEX = Regex("^(www\\.)?google\\.([a-z]{2,3}|co\\.[a-z]{2}|com\\.[a-z]{2})$")

    /**
     * Returns the official SafeSearch target hostname if [rawDomain] should be rewritten, or null otherwise.
     */
    fun targetHostFor(rawDomain: String): String? {
        val d = rawDomain.trim().trimEnd('.').lowercase()
        if (d.isEmpty()) return null
        return when {
            d == "youtube.com" || d == "www.youtube.com" || d == "m.youtube.com" ||
                d == "youtubei.googleapis.com" || d == "www.youtube-nocookie.com" -> TARGET_YOUTUBE
            d == "bing.com" || d == "www.bing.com" -> TARGET_BING
            GOOGLE_REGEX.matches(d) -> TARGET_GOOGLE
            else -> null
        }
    }
}
