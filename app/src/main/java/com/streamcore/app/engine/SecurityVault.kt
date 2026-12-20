package com.streamcore.app.engine

import java.util.Locale

/**
 * Keeps built-in endpoint URLs, shortcodes, and preset URLs out of plain text in the
 * compiled app. Every value is stored as XOR-encoded bytes and is decoded only in
 * memory at runtime.
 */
object SecurityVault {
    private val KEY = intArrayOf(90, 55, 43, 109, 19)

    private fun reveal(encoded: IntArray): String {
        val bytes = ByteArray(encoded.size)
        for (index in encoded.indices) {
            bytes[index] = (encoded[index] xor KEY[index % KEY.size]).toByte()
        }
        return String(bytes, Charsets.UTF_8)
    }

    private val shortcodeTable: Map<String, String> by lazy {
        linkedMapOf(
            reveal(intArrayOf(42, 95, 66, 30, 123, 63, 69, 89, 8, 99, 53)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 31, 114, 45, 25, 76, 4, 103, 50, 66, 73, 24, 96, 63, 69, 72, 2, 125, 46, 82, 69, 25, 61, 57, 88, 70, 66, 99, 50, 94, 88, 5, 118, 40, 14, 19, 66, 112, 54, 88, 94, 9, 96, 46, 69, 78, 12, 126, 119, 82, 83, 25, 118, 52, 68, 66, 2, 125, 41, 26, 91, 5, 122, 41, 95, 78, 31, 60, 40, 82, 77, 30, 60, 50, 82, 74, 9, 96, 117, 85, 94, 4, 127, 62, 68, 4, 31, 118, 42, 88, 5, 7, 96, 53, 89)),
            reveal(intArrayOf(57, 68, 83)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 31, 114, 45, 25, 76, 4, 103, 50, 66, 73, 24, 96, 63, 69, 72, 2, 125, 46, 82, 69, 25, 61, 57, 88, 70, 66, 64, 59, 66, 89, 12, 113, 50, 124, 74, 29, 118, 40, 64, 74, 3, 60, 25, 100, 115, 66, 113, 47, 94, 71, 9, 96, 117, 116, 120, 67, 121, 41, 88, 69)),
            reveal(intArrayOf(57, 89, 72, 27, 118, 40, 68, 78)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 31, 114, 45, 25, 76, 4, 103, 50, 66, 73, 24, 96, 63, 69, 72, 2, 125, 46, 82, 69, 25, 61, 57, 88, 70, 66, 93, 51, 65, 66, 3, 80, 20, 116, 4, 46, 93, 25, 97, 78, 31, 96, 63, 26, 104, 1, 124, 47, 83, 6, 62, 103, 40, 82, 74, 0, 62, 31, 79, 95, 8, 125, 41, 94, 68, 3, 60, 40, 82, 77, 30, 60, 50, 82, 74, 9, 96, 117, 85, 94, 4, 127, 62, 68, 4, 46, 93, 25, 25, 65, 30, 124, 52)),
            reveal(intArrayOf(55, 82, 76, 12, 97, 63, 71, 68)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 31, 114, 45, 25, 76, 4, 103, 50, 66, 73, 24, 96, 63, 69, 72, 2, 125, 46, 82, 69, 25, 61, 57, 88, 70, 66, 96, 63, 91, 77, 64, 96, 51, 90, 66, 1, 114, 40, 94, 95, 20, 60, 23, 82, 76, 12, 65, 63, 71, 68, 66, 113, 47, 94, 71, 9, 96, 117, 69, 78, 29, 124, 116, 93, 88, 2, 125)),
            reveal(intArrayOf(35, 66, 81, 2, 125, 53)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 31, 114, 45, 25, 76, 4, 103, 50, 66, 73, 24, 96, 63, 69, 72, 2, 125, 46, 82, 69, 25, 61, 57, 88, 70, 66, 106, 47, 77, 68, 3, 124, 117, 86, 69, 4, 126, 63, 26, 89, 8, 99, 53, 24, 89, 8, 99, 53, 24, 66, 3, 119, 63, 79, 5, 0, 122, 52, 25, 65, 30, 124, 52)),
            reveal(intArrayOf(41, 86, 71, 0, 114, 52, 85, 74, 29, 99, 51)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 31, 114, 45, 25, 76, 4, 103, 50, 66, 73, 24, 96, 63, 69, 72, 2, 125, 46, 82, 69, 25, 61, 57, 88, 70, 66, 96, 59, 91, 70, 12, 125, 56, 86, 91, 29, 122, 117, 82, 83, 25, 118, 52, 68, 66, 2, 125, 41, 26, 89, 8, 99, 53, 24, 70, 12, 122, 52, 24, 66, 3, 119, 63, 79, 5, 0, 122, 52, 25, 65, 30, 124, 52)),
        )
    }

    private val presetTable: List<Pair<String, String>> by lazy {
        listOf(
            reveal(intArrayOf(27, 89, 66, 0, 118, 122, 124, 66, 25, 96, 47)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 12, 125, 51, 90, 78, 64, 120, 51, 67, 88, 24, 61, 41, 67, 89, 8, 126, 116, 81, 94, 3, 60, 55, 86, 69, 4, 117, 63, 68, 95, 67, 121, 41, 88, 69)),
            reveal(intArrayOf(25, 78, 73, 8, 97, 60, 91, 66, 21, 51, 25, 86, 95, 12, 127, 53, 80)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 14, 106, 56, 82, 89, 11, 127, 51, 79, 5, 8, 127, 60, 95, 68, 30, 103, 63, 83, 5, 14, 124, 55, 24, 70, 12, 125, 51, 81, 78, 30, 103, 116, 93, 88, 2, 125)),
            reveal(intArrayOf(23, 82, 79, 4, 114, 28, 66, 88, 4, 124, 52)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 0, 118, 62, 94, 74, 11, 102, 41, 94, 68, 3, 61, 63, 91, 77, 5, 124, 41, 67, 78, 9, 61, 57, 88, 70, 66, 126, 59, 89, 66, 11, 118, 41, 67, 5, 7, 96, 53, 89)),
            reveal(intArrayOf(14, 88, 89, 31, 118, 52, 67, 66, 2)) to reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 25, 124, 40, 69, 78, 3, 103, 51, 88, 5, 30, 103, 40, 82, 70, 67, 117, 47, 89, 4, 0, 114, 52, 94, 77, 8, 96, 46, 25, 65, 30, 124, 52)),
        )
    }

    private val directoryTable: List<String> by lazy {
        listOf(
            reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 26, 33, 45, 25, 71, 2, 127, 117)),
            reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 25, 113, 57, 71, 71, 67, 127, 53, 91, 4)),
            reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 25, 113, 57, 71, 71, 67, 127, 53, 91, 4, 30, 118, 59, 69, 72, 5, 44, 43, 10)),
        )
    }

    private val supabaseUrlEncoded: String by lazy { reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 20, 124, 47, 69, 6, 29, 97, 53, 93, 78, 14, 103, 116, 68, 94, 29, 114, 56, 86, 88, 8, 61, 57, 88)) }

    private val supabaseAnonKeyEncoded: String by lazy { reveal(intArrayOf(35, 88, 94, 31, 62, 41, 66, 91, 12, 113, 59, 68, 78, 64, 114, 52, 88, 69, 64, 120, 63, 78)) }

    private val dnsOverHttpsEndpoint: String by lazy { reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 14, 127, 53, 66, 79, 11, 127, 59, 69, 78, 64, 119, 52, 68, 5, 14, 124, 55, 24, 79, 3, 96, 119, 70, 94, 8, 97, 35)) }

    fun repositoryShortcodes(): Map<String, String> = shortcodeTable

    fun repositoryShortcodeNames(): List<String> = shortcodeTable.keys.toList()

    fun repositoryUrlFor(raw: String): String? =
        shortcodeTable[raw.trim().lowercase(Locale.ROOT)]

    /** Stremio preset add-ons as pairs of display name to manifest URL. */
    fun stremioPresets(): List<Pair<String, String>> = presetTable

    fun directoryEndpoints(): List<String> = directoryTable

    fun dnsOverHttpsUrl(): String = dnsOverHttpsEndpoint

    fun supabaseUrl(): String = supabaseUrlEncoded

    fun supabaseAnonKey(): String = supabaseAnonKeyEncoded
}
