package com.streamcore.app

/**
 * Single central configuration file for StreamCore.
 * Update the constants here to rotate keys or change links.
 */
object AppConfig {
    // Supabase Auth project (email + password)
    const val SUPABASE_URL = "https://wejdgwlcnxkgdvmjiogj.supabase.co"
    const val SUPABASE_ANON_KEY = "sb_publishable_Ig_nZOGArI1GtE47xUNeXQ_mokA8ZRl"

    // Monetag Direct Link used by the 12h unlock gate
    const val SPONSOR_DIRECT_LINK_URL = "https://uplcm.com/4/12543455"
    const val SUPPORT_SECONDS = 13

    // StreamCore release channel
    const val UPDATE_API_URL = "https://api.github.com/repos/ialex4u/Streamcore/releases/latest"
    const val RELEASES_URL = "https://github.com/ialex4u/Streamcore/releases"
}
