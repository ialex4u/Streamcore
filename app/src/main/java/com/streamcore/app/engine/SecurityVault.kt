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

    fun directoryEndpoints(): List<String> = directoryTable

    fun dnsOverHttpsUrl(): String = dnsOverHttpsEndpoint

    fun supabaseUrl(): String = supabaseUrlEncoded

    fun supabaseAnonKey(): String = supabaseAnonKeyEncoded

    private val providerDomainTable: List<String> by lazy {
        listOf(
            reveal(intArrayOf(107, 64, 74, 27, 118, 41, 25, 76, 9)),
            reveal(intArrayOf(107, 81, 71, 2, 100, 116, 68, 95)),
            reveal(intArrayOf(107, 67, 94, 15, 118, 116, 88, 89, 10)),
            reveal(intArrayOf(55, 82, 68, 26, 103, 44, 25, 89, 24)),
            reveal(intArrayOf(57, 94, 69, 8, 127, 51, 67, 78, 67, 96, 46)),
            reveal(intArrayOf(40, 94, 93, 2, 61, 41, 67)),
            reveal(intArrayOf(40, 94, 93, 8, 96, 46, 69, 78, 12, 126, 116, 86, 91, 29)),
            reveal(intArrayOf(60, 91, 66, 14, 120, 35, 68, 95, 31, 118, 59, 90, 5, 0, 124, 44)),
            reveal(intArrayOf(57, 94, 69, 8, 126, 59, 25, 73, 23)),
            reveal(intArrayOf(42, 69, 66, 0, 118, 60, 91, 66, 21, 61, 46, 88)),
            reveal(intArrayOf(52, 82, 91, 24, 61, 57, 84)),
            reveal(intArrayOf(60, 91, 66, 21, 116, 59, 77, 78, 67, 112, 53, 90)),
            reveal(intArrayOf(55, 88, 93, 20, 61, 41, 79)),
            reveal(intArrayOf(57, 94, 69, 8, 121, 53, 78, 5, 29, 120)),
            reveal(intArrayOf(50, 88, 71, 1, 106, 55, 88, 93, 4, 118, 50, 83, 5, 14, 112)),
            reveal(intArrayOf(54, 82, 70, 2, 101, 51, 82, 5, 30, 122, 46, 82)),
            reveal(intArrayOf(53, 89, 71, 20, 117, 54, 94, 83, 67, 103, 53)),
            reveal(intArrayOf(56, 94, 69, 10, 97, 116, 68, 95)),
            reveal(intArrayOf(42, 88, 91, 14, 124, 40, 89, 70, 2, 101, 51, 82, 88, 67, 96, 46)),
            reveal(intArrayOf(54, 88, 68, 6, 126, 53, 65, 66, 8, 33, 116, 67, 68)),
            reveal(intArrayOf(62, 66, 71, 2, 61, 55, 88, 93)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 94, 69, 10, 102, 52, 94, 95, 20, 61, 62, 86, 82)),
            reveal(intArrayOf(52, 82, 95, 29, 127, 59, 78, 81, 67, 103, 53, 71)),
            reveal(intArrayOf(59, 67, 71, 12, 125, 46, 94, 72, 67, 113, 32)),
            reveal(intArrayOf(56, 82, 95, 12, 61, 57, 89, 68, 67, 103, 53)),
            reveal(intArrayOf(42, 69, 70, 2, 101, 51, 82, 88, 67, 117, 59, 69, 70)),
            reveal(intArrayOf(62, 82, 88, 4, 112, 51, 89, 78, 0, 114, 41, 25, 91, 6)),
            reveal(intArrayOf(55, 88, 93, 4, 118, 41, 85, 74, 23, 114, 40, 25, 88, 24)),
            reveal(intArrayOf(52, 82, 92, 92, 61, 56, 88, 71, 1, 106, 60, 91, 66, 21, 61, 46, 88, 94, 31, 96)),
            reveal(intArrayOf(52, 82, 95, 3, 114, 51, 93, 74, 67, 117, 51, 91, 70)),
            reveal(intArrayOf(55, 88, 93, 4, 118, 45, 86, 71, 12, 61, 46, 65)),
            reveal(intArrayOf(111, 90, 68, 27, 122, 63, 69, 94, 1, 105, 116, 85, 68, 24, 103, 51, 70, 94, 8)),
            reveal(intArrayOf(107, 65, 78, 10, 114, 55, 88, 93, 4, 118, 41, 25, 73, 12, 113, 35)),
            reveal(intArrayOf(50, 94, 69, 9, 122, 54, 94, 69, 6, 96, 110, 66, 5, 14, 114, 60, 82)),
            reveal(intArrayOf(55, 66, 71, 25, 122, 55, 88, 93, 4, 118, 41, 25, 92, 25, 117)),
            reveal(intArrayOf(49, 90, 70, 2, 101, 51, 82, 88, 67, 98, 47, 82, 88, 25)),
            reveal(intArrayOf(52, 82, 92, 92, 43, 116, 95, 79, 5, 102, 56, 3, 94, 67, 112, 54)),
            reveal(intArrayOf(55, 88, 93, 4, 118, 41, 3, 94, 67, 120, 61)),
            reveal(intArrayOf(55, 88, 93, 4, 118, 41, 90, 68, 9, 61, 60, 69, 78, 8)),
            reveal(intArrayOf(45, 88, 89, 1, 119, 110, 66, 77, 31, 118, 63, 25, 69, 10)),
            reveal(intArrayOf(52, 82, 95, 92, 34, 116, 84, 72)),
            reveal(intArrayOf(60, 94, 95, 3, 102, 40, 25, 72, 2, 126)),
            reveal(intArrayOf(46, 95, 78, 3, 118, 34, 67, 91, 1, 114, 52, 82, 95, 67, 96, 47, 69, 77)),
            reveal(intArrayOf(35, 66, 91, 11, 127, 51, 79, 5, 14, 124, 55)),
            reveal(intArrayOf(107, 67, 74, 0, 122, 54, 85, 71, 12, 96, 46, 82, 89, 30, 61, 41, 95, 68, 29)),
            reveal(intArrayOf(57, 94, 69, 8, 99, 50, 94, 71, 8, 61, 54, 94, 93, 8)),
            reveal(intArrayOf(50, 94, 69, 9, 122, 62, 69, 74, 0, 114, 116, 89, 78, 25)),
            reveal(intArrayOf(40, 82, 74, 3, 122, 55, 82, 5, 14, 105)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 42, 86, 67, 8, 61, 42, 64)),
            reveal(intArrayOf(59, 89, 66, 6, 124, 46, 88, 95, 27, 61, 56, 77)),
            reveal(intArrayOf(63, 89, 70, 12, 61, 54, 88, 71)),
            reveal(intArrayOf(55, 94, 89, 24, 97, 53, 25, 95, 2)),
            reveal(intArrayOf(59, 89, 66, 67, 99, 55)),
            reveal(intArrayOf(59, 89, 66, 9, 97, 63, 86, 70, 67, 103, 53)),
            reveal(intArrayOf(61, 88, 95, 12, 120, 47, 25, 95, 2)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 116, 89, 78, 21, 102, 41)),
            reveal(intArrayOf(59, 89, 66, 6, 114, 61, 82, 5, 14, 112)),
            reveal(intArrayOf(59, 89, 66, 9, 114, 42, 25, 71, 2, 127)),
            reveal(intArrayOf(48, 93, 73, 12, 61, 54, 88, 71)),
            reveal(intArrayOf(59, 89, 66, 11, 127, 51, 79, 5, 24, 125, 53)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 34, 25, 68, 3, 118)),
            reveal(intArrayOf(59, 89, 66, 30, 103, 40, 82, 74, 0, 61, 53, 89, 78)),
            reveal(intArrayOf(49, 86, 74, 67, 114, 54)),
            reveal(intArrayOf(59, 89, 66, 14, 127, 53, 65, 78, 31, 61, 57, 84)),
            reveal(intArrayOf(48, 66, 88, 25, 114, 52, 94, 70, 8, 61, 46, 88)),
            reveal(intArrayOf(59, 89, 66, 26, 114, 44, 82, 5, 14, 107)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 50, 82, 74, 27, 118, 52, 25, 70, 8)),
            reveal(intArrayOf(59, 89, 66, 25, 114, 49, 66, 5, 4, 124)),
            reveal(intArrayOf(54, 66, 69, 12, 97, 34, 25, 72, 23)),
            reveal(intArrayOf(60, 86, 69, 4, 126, 63, 25, 95, 27)),
            reveal(intArrayOf(49, 86, 89, 25, 124, 53, 89, 88, 67, 103, 53)),
            reveal(intArrayOf(59, 80, 31, 85, 114, 52, 94, 70, 8, 61, 60, 66, 69)),
            reveal(intArrayOf(45, 86, 95, 14, 123, 59, 89, 66, 0, 118, 45, 88, 89, 1, 119, 116, 88, 69, 8)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 48, 88, 64, 8, 97, 116, 84, 68, 0)),
            reveal(intArrayOf(41, 66, 73, 9, 102, 56, 86, 69, 4, 126, 63, 25, 88, 4, 103, 63)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 110, 66, 5, 30, 122, 46, 82)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 62, 69, 66, 27, 118, 116, 94, 69)),
            reveal(intArrayOf(50, 94, 69, 9, 122, 59, 89, 66, 0, 118, 41, 77, 68, 3, 118, 116, 84, 68, 0)),
            reveal(intArrayOf(46, 88, 68, 3, 100, 53, 69, 71, 9, 39, 59, 91, 71, 67, 126, 63)),
            reveal(intArrayOf(62, 82, 88, 4, 119, 47, 85, 74, 3, 122, 55, 82, 5, 0, 118)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 54, 88, 64, 67, 112, 57)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 41, 86, 71, 25, 61, 57, 79)),
            reveal(intArrayOf(40, 86, 89, 8, 114, 52, 94, 70, 8, 96, 116, 81, 68, 2)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 41, 88, 76, 2, 61, 46, 88)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 40, 66, 71, 23, 61, 57, 88, 5, 4, 125)),
            reveal(intArrayOf(62, 91, 88, 25, 97, 63, 86, 70, 30, 61, 42, 92)),
            reveal(intArrayOf(53, 89, 79, 8, 126, 59, 89, 79, 67, 96, 46)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 82, 79, 67, 99, 49)),
            reveal(intArrayOf(63, 89, 18, 90, 61, 41, 71, 68, 31, 103, 42, 91, 94, 30, 61, 45, 86, 95, 14, 123)),
            reveal(intArrayOf(52, 82, 92, 67, 103, 50, 82, 95, 27, 114, 42, 71, 5, 29, 127, 47, 68)),
            reveal(intArrayOf(52, 67, 93, 67, 112, 34)),
            reveal(intArrayOf(42, 66, 73, 1, 122, 57, 94, 91, 25, 101, 116, 84, 68, 0)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 92, 66, 3, 116, 116, 84, 83)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 82, 74, 30, 103, 116, 84, 68, 2, 127)),
            reveal(intArrayOf(44, 5, 5, 30, 99, 53, 69, 95, 30, 102, 40, 80, 78, 67, 125, 63, 67)),
            reveal(intArrayOf(60, 86, 70, 8, 127, 59, 84, 64, 67, 112, 53, 90)),
            reveal(intArrayOf(40, 94, 93, 8, 96, 46, 69, 78, 12, 126, 116, 86, 91, 29)),
            reveal(intArrayOf(41, 71, 68, 31, 103, 41, 85, 66, 25, 118, 116, 88, 89, 10)),
            reveal(intArrayOf(41, 67, 70, 4, 117, 35, 25, 72, 2, 126)),
            reveal(intArrayOf(42, 71, 93, 67, 96, 46)),
            reveal(intArrayOf(61, 88, 74, 1, 105, 63, 89, 5, 30, 122, 46, 82)),
            reveal(intArrayOf(60, 94, 77, 30, 103, 40, 82, 74, 0, 34, 116, 80, 95, 67, 103, 57)),
            reveal(intArrayOf(60, 69, 78, 8, 103, 44, 80, 74, 31, 119, 63, 89, 5, 14, 124, 55)),
            reveal(intArrayOf(46, 86, 89, 12, 125, 61, 71, 71, 24, 96, 116, 94, 69)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 56, 86, 71, 1, 61, 52, 82, 95)),
            reveal(intArrayOf(59, 67, 88, 24, 61, 55, 88, 78)),
            reveal(intArrayOf(53, 89, 66, 30, 114, 61, 86, 5, 14, 124, 55)),
            reveal(intArrayOf(49, 86, 76, 12, 125, 63, 25, 68, 31, 116)),
            reveal(intArrayOf(59, 70, 94, 12, 97, 63, 86, 79, 8, 97, 116, 88, 89, 10)),
            reveal(intArrayOf(57, 88, 70, 4, 112, 49, 25, 79, 8, 101)),
            reveal(intArrayOf(57, 88, 70, 4, 107, 116, 67, 68)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 62, 88, 95, 67, 125, 63, 67)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 56, 66, 79, 9, 106, 107, 25, 72, 2, 61, 47, 92)),
            reveal(intArrayOf(43, 67, 68, 2, 125, 116, 88, 89, 10)),
            reveal(intArrayOf(41, 71, 78, 14, 103, 63, 69, 88, 14, 114, 52, 68, 5, 14, 124, 55)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 61, 88, 5, 0, 118)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 60, 94, 89, 8, 61, 46, 88)),
            reveal(intArrayOf(59, 91, 71, 0, 114, 52, 80, 74, 67, 103, 53)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 61, 88, 64, 24, 61, 57, 88, 70)),
            reveal(intArrayOf(59, 68, 94, 31, 114, 41, 84, 74, 3, 96, 116, 84, 68, 0)),
            reveal(intArrayOf(56, 86, 95, 14, 114, 44, 82, 5, 15, 122, 32)),
            reveal(intArrayOf(40, 82, 74, 9, 112, 53, 90, 66, 14, 96, 53, 89, 71, 4, 125, 63, 25, 89, 24)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 50, 66, 73, 67, 122, 53)),
            reveal(intArrayOf(45, 82, 78, 15, 112, 63, 89, 95, 31, 114, 54, 25, 72, 2, 126)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 49, 86, 95, 12, 125, 59, 25, 72, 2, 126)),
            reveal(intArrayOf(55, 80, 89, 8, 114, 62, 25, 66, 2)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 34, 88, 5, 14, 124, 55)),
            reveal(intArrayOf(49, 94, 69, 10, 124, 60, 68, 67, 2, 121, 53, 25, 72, 2, 126)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 49, 25, 66, 2)),
            reveal(intArrayOf(41, 86, 66, 20, 114, 52, 90, 74, 3, 116, 59, 25, 72, 2, 126)),
        )
    }

    fun providerDomains(): List<String> = providerDomainTable
    private val tbcplDomainTable: List<String> by lazy {
        listOf(
            reveal(intArrayOf(107, 64, 74, 27, 118, 41, 25, 76, 9)),
            reveal(intArrayOf(107, 81, 71, 2, 100, 116, 68, 95)),
            reveal(intArrayOf(107, 67, 94, 15, 118, 116, 88, 89, 10)),
            reveal(intArrayOf(55, 82, 68, 26, 103, 44, 25, 89, 24)),
            reveal(intArrayOf(57, 94, 69, 8, 127, 51, 67, 78, 67, 96, 46)),
            reveal(intArrayOf(40, 94, 93, 2, 61, 41, 67)),
            reveal(intArrayOf(40, 94, 93, 8, 96, 46, 69, 78, 12, 126, 116, 86, 91, 29)),
            reveal(intArrayOf(60, 91, 66, 14, 120, 35, 68, 95, 31, 118, 59, 90, 5, 0, 124, 44)),
            reveal(intArrayOf(57, 94, 69, 8, 126, 59, 25, 73, 23)),
            reveal(intArrayOf(42, 69, 66, 0, 118, 60, 91, 66, 21, 61, 46, 88)),
            reveal(intArrayOf(52, 82, 91, 24, 61, 57, 84)),
            reveal(intArrayOf(60, 91, 66, 21, 116, 59, 77, 78, 67, 112, 53, 90)),
            reveal(intArrayOf(55, 88, 93, 20, 61, 41, 79)),
            reveal(intArrayOf(57, 94, 69, 8, 121, 53, 78, 5, 29, 120)),
            reveal(intArrayOf(50, 88, 71, 1, 106, 55, 88, 93, 4, 118, 50, 83, 5, 14, 112)),
            reveal(intArrayOf(54, 82, 70, 2, 101, 51, 82, 5, 30, 122, 46, 82)),
            reveal(intArrayOf(53, 89, 71, 20, 117, 54, 94, 83, 67, 103, 53)),
            reveal(intArrayOf(56, 94, 69, 10, 97, 116, 68, 95)),
            reveal(intArrayOf(42, 88, 91, 14, 124, 40, 89, 70, 2, 101, 51, 82, 88, 67, 96, 46)),
            reveal(intArrayOf(54, 88, 68, 6, 126, 53, 65, 66, 8, 33, 116, 67, 68)),
            reveal(intArrayOf(62, 66, 71, 2, 61, 55, 88, 93)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 94, 69, 10, 102, 52, 94, 95, 20, 61, 62, 86, 82)),
            reveal(intArrayOf(52, 82, 95, 29, 127, 59, 78, 81, 67, 103, 53, 71)),
            reveal(intArrayOf(59, 67, 71, 12, 125, 46, 94, 72, 67, 113, 32)),
            reveal(intArrayOf(56, 82, 95, 12, 61, 57, 89, 68, 67, 103, 53)),
            reveal(intArrayOf(42, 69, 70, 2, 101, 51, 82, 88, 67, 117, 59, 69, 70)),
            reveal(intArrayOf(62, 82, 88, 4, 112, 51, 89, 78, 0, 114, 41, 25, 91, 6)),
            reveal(intArrayOf(55, 88, 93, 4, 118, 41, 85, 74, 23, 114, 40, 25, 88, 24)),
            reveal(intArrayOf(52, 82, 92, 92, 61, 56, 88, 71, 1, 106, 60, 91, 66, 21, 61, 46, 88, 94, 31, 96)),
            reveal(intArrayOf(52, 82, 95, 3, 114, 51, 93, 74, 67, 117, 51, 91, 70)),
            reveal(intArrayOf(55, 88, 93, 4, 118, 45, 86, 71, 12, 61, 46, 65)),
            reveal(intArrayOf(111, 90, 68, 27, 122, 63, 69, 94, 1, 105, 116, 85, 68, 24, 103, 51, 70, 94, 8)),
            reveal(intArrayOf(107, 65, 78, 10, 114, 55, 88, 93, 4, 118, 41, 25, 73, 12, 113, 35)),
            reveal(intArrayOf(50, 94, 69, 9, 122, 54, 94, 69, 6, 96, 110, 66, 5, 14, 114, 60, 82)),
            reveal(intArrayOf(55, 66, 71, 25, 122, 55, 88, 93, 4, 118, 41, 25, 92, 25, 117)),
            reveal(intArrayOf(49, 90, 70, 2, 101, 51, 82, 88, 67, 98, 47, 82, 88, 25)),
            reveal(intArrayOf(52, 82, 92, 92, 43, 116, 95, 79, 5, 102, 56, 3, 94, 67, 112, 54)),
            reveal(intArrayOf(55, 88, 93, 4, 118, 41, 3, 94, 67, 120, 61)),
            reveal(intArrayOf(55, 88, 93, 4, 118, 41, 90, 68, 9, 61, 60, 69, 78, 8)),
            reveal(intArrayOf(45, 88, 89, 1, 119, 110, 66, 77, 31, 118, 63, 25, 69, 10)),
            reveal(intArrayOf(52, 82, 95, 92, 34, 116, 84, 72)),
            reveal(intArrayOf(60, 94, 95, 3, 102, 40, 25, 72, 2, 126)),
            reveal(intArrayOf(46, 95, 78, 3, 118, 34, 67, 91, 1, 114, 52, 82, 95, 67, 96, 47, 69, 77)),
            reveal(intArrayOf(35, 66, 91, 11, 127, 51, 79, 5, 14, 124, 55)),
            reveal(intArrayOf(107, 67, 74, 0, 122, 54, 85, 71, 12, 96, 46, 82, 89, 30, 61, 41, 95, 68, 29)),
            reveal(intArrayOf(57, 94, 69, 8, 99, 50, 94, 71, 8, 61, 54, 94, 93, 8)),
            reveal(intArrayOf(50, 94, 69, 9, 122, 62, 69, 74, 0, 114, 116, 89, 78, 25)),
            reveal(intArrayOf(40, 82, 74, 3, 122, 55, 82, 5, 14, 105)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 42, 86, 67, 8, 61, 42, 64)),
            reveal(intArrayOf(59, 89, 66, 6, 124, 46, 88, 95, 27, 61, 56, 77)),
            reveal(intArrayOf(63, 89, 70, 12, 61, 54, 88, 71)),
            reveal(intArrayOf(55, 94, 89, 24, 97, 53, 25, 95, 2)),
            reveal(intArrayOf(59, 89, 66, 67, 99, 55)),
            reveal(intArrayOf(59, 89, 66, 9, 97, 63, 86, 70, 67, 103, 53)),
            reveal(intArrayOf(61, 88, 95, 12, 120, 47, 25, 95, 2)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 116, 89, 78, 21, 102, 41)),
            reveal(intArrayOf(59, 89, 66, 6, 114, 61, 82, 5, 14, 112)),
            reveal(intArrayOf(59, 89, 66, 9, 114, 42, 25, 71, 2, 127)),
            reveal(intArrayOf(48, 93, 73, 12, 61, 54, 88, 71)),
            reveal(intArrayOf(59, 89, 66, 11, 127, 51, 79, 5, 24, 125, 53)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 34, 25, 68, 3, 118)),
            reveal(intArrayOf(59, 89, 66, 30, 103, 40, 82, 74, 0, 61, 53, 89, 78)),
            reveal(intArrayOf(49, 86, 74, 67, 114, 54)),
            reveal(intArrayOf(59, 89, 66, 14, 127, 53, 65, 78, 31, 61, 57, 84)),
            reveal(intArrayOf(48, 66, 88, 25, 114, 52, 94, 70, 8, 61, 46, 88)),
            reveal(intArrayOf(59, 89, 66, 26, 114, 44, 82, 5, 14, 107)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 50, 82, 74, 27, 118, 52, 25, 70, 8)),
            reveal(intArrayOf(59, 89, 66, 25, 114, 49, 66, 5, 4, 124)),
            reveal(intArrayOf(54, 66, 69, 12, 97, 34, 25, 72, 23)),
            reveal(intArrayOf(60, 86, 69, 4, 126, 63, 25, 95, 27)),
            reveal(intArrayOf(49, 86, 89, 25, 124, 53, 89, 88, 67, 103, 53)),
            reveal(intArrayOf(59, 80, 31, 85, 114, 52, 94, 70, 8, 61, 60, 66, 69)),
            reveal(intArrayOf(45, 86, 95, 14, 123, 59, 89, 66, 0, 118, 45, 88, 89, 1, 119, 116, 88, 69, 8)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 48, 88, 64, 8, 97, 116, 84, 68, 0)),
            reveal(intArrayOf(41, 66, 73, 9, 102, 56, 86, 69, 4, 126, 63, 25, 88, 4, 103, 63)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 110, 66, 5, 30, 122, 46, 82)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 62, 69, 66, 27, 118, 116, 94, 69)),
            reveal(intArrayOf(50, 94, 69, 9, 122, 59, 89, 66, 0, 118, 41, 77, 68, 3, 118, 116, 84, 68, 0)),
            reveal(intArrayOf(46, 88, 68, 3, 100, 53, 69, 71, 9, 39, 59, 91, 71, 67, 126, 63)),
            reveal(intArrayOf(62, 82, 88, 4, 119, 47, 85, 74, 3, 122, 55, 82, 5, 0, 118)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 54, 88, 64, 67, 112, 57)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 41, 86, 71, 25, 61, 57, 79)),
            reveal(intArrayOf(40, 86, 89, 8, 114, 52, 94, 70, 8, 96, 116, 81, 68, 2)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 41, 88, 76, 2, 61, 46, 88)),
            reveal(intArrayOf(59, 89, 66, 0, 118, 40, 66, 71, 23, 61, 57, 88, 5, 4, 125)),
            reveal(intArrayOf(62, 91, 88, 25, 97, 63, 86, 70, 30, 61, 42, 92)),
            reveal(intArrayOf(53, 89, 79, 8, 126, 59, 89, 79, 67, 96, 46)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 82, 79, 67, 99, 49)),
            reveal(intArrayOf(63, 89, 18, 90, 61, 41, 71, 68, 31, 103, 42, 91, 94, 30, 61, 45, 86, 95, 14, 123)),
            reveal(intArrayOf(52, 82, 92, 67, 103, 50, 82, 95, 27, 114, 42, 71, 5, 29, 127, 47, 68)),
            reveal(intArrayOf(52, 67, 93, 67, 112, 34)),
            reveal(intArrayOf(42, 66, 73, 1, 122, 57, 94, 91, 25, 101, 116, 84, 68, 0)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 92, 66, 3, 116, 116, 84, 83)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 82, 74, 30, 103, 116, 84, 68, 2, 127)),
            reveal(intArrayOf(44, 5, 5, 30, 99, 53, 69, 95, 30, 102, 40, 80, 78, 67, 125, 63, 67)),
            reveal(intArrayOf(60, 86, 70, 8, 127, 59, 84, 64, 67, 112, 53, 90)),
            reveal(intArrayOf(40, 94, 93, 8, 96, 46, 69, 78, 12, 126, 116, 86, 91, 29)),
            reveal(intArrayOf(41, 71, 68, 31, 103, 41, 85, 66, 25, 118, 116, 88, 89, 10)),
            reveal(intArrayOf(41, 67, 70, 4, 117, 35, 25, 72, 2, 126)),
            reveal(intArrayOf(42, 71, 93, 67, 96, 46)),
            reveal(intArrayOf(61, 88, 74, 1, 105, 63, 89, 5, 30, 122, 46, 82)),
            reveal(intArrayOf(60, 94, 77, 30, 103, 40, 82, 74, 0, 34, 116, 80, 95, 67, 103, 57)),
            reveal(intArrayOf(60, 69, 78, 8, 103, 44, 80, 74, 31, 119, 63, 89, 5, 14, 124, 55)),
            reveal(intArrayOf(46, 86, 89, 12, 125, 61, 71, 71, 24, 96, 116, 94, 69)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 56, 86, 71, 1, 61, 52, 82, 95)),
            reveal(intArrayOf(59, 67, 88, 24, 61, 55, 88, 78)),
            reveal(intArrayOf(53, 89, 66, 30, 114, 61, 86, 5, 14, 124, 55)),
            reveal(intArrayOf(49, 86, 76, 12, 125, 63, 25, 68, 31, 116)),
            reveal(intArrayOf(59, 70, 94, 12, 97, 63, 86, 79, 8, 97, 116, 88, 89, 10)),
            reveal(intArrayOf(57, 88, 70, 4, 112, 49, 25, 79, 8, 101)),
            reveal(intArrayOf(57, 88, 70, 4, 107, 116, 67, 68)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 62, 88, 95, 67, 125, 63, 67)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 56, 66, 79, 9, 106, 107, 25, 72, 2, 61, 47, 92)),
            reveal(intArrayOf(43, 67, 68, 2, 125, 116, 88, 89, 10)),
            reveal(intArrayOf(41, 71, 78, 14, 103, 63, 69, 88, 14, 114, 52, 68, 5, 14, 124, 55)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 61, 88, 5, 0, 118)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 60, 94, 89, 8, 61, 46, 88)),
            reveal(intArrayOf(59, 91, 71, 0, 114, 52, 80, 74, 67, 103, 53)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 61, 88, 64, 24, 61, 57, 88, 70)),
            reveal(intArrayOf(59, 68, 94, 31, 114, 41, 84, 74, 3, 96, 116, 84, 68, 0)),
            reveal(intArrayOf(56, 86, 95, 14, 114, 44, 82, 5, 15, 122, 32)),
            reveal(intArrayOf(40, 82, 74, 9, 112, 53, 90, 66, 14, 96, 53, 89, 71, 4, 125, 63, 25, 89, 24)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 50, 66, 73, 67, 122, 53)),
            reveal(intArrayOf(45, 82, 78, 15, 112, 63, 89, 95, 31, 114, 54, 25, 72, 2, 126)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 49, 86, 95, 12, 125, 59, 25, 72, 2, 126)),
            reveal(intArrayOf(55, 80, 89, 8, 114, 62, 25, 66, 2)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 34, 88, 5, 14, 124, 55)),
            reveal(intArrayOf(49, 94, 69, 10, 124, 60, 68, 67, 2, 121, 53, 25, 72, 2, 126)),
            reveal(intArrayOf(55, 86, 69, 10, 114, 49, 25, 66, 2)),
            reveal(intArrayOf(41, 86, 66, 20, 114, 52, 90, 74, 3, 116, 59, 25, 72, 2, 126)),
        ).distinct()
    }

    private val w2wUrlEncoded: String by lazy { reveal(intArrayOf(50, 67, 95, 29, 96, 96, 24, 4, 26, 33, 45, 25, 71, 2, 127)) }

    fun tbcplDomains(): List<String> = tbcplDomainTable
    fun w2wUrl(): String = w2wUrlEncoded

    private val liveTvSourceTable: List<String> by lazy {
        listOf(
            reveal(intArrayOf(62, 91, 88, 25, 97, 63, 86, 70, 30, 61, 42, 92)),
            reveal(intArrayOf(53, 89, 79, 8, 126, 59, 89, 79, 67, 96, 46)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 82, 79, 67, 99, 49)),
            reveal(intArrayOf(63, 89, 18, 90, 61, 41, 71, 68, 31, 103, 42, 91, 94, 30, 61, 45, 86, 95, 14, 123)),
            reveal(intArrayOf(52, 82, 92, 67, 103, 50, 82, 95, 27, 114, 42, 71, 5, 29, 127, 47, 68)),
            reveal(intArrayOf(52, 67, 93, 67, 112, 34)),
            reveal(intArrayOf(42, 66, 73, 1, 122, 57, 94, 91, 25, 101, 116, 84, 68, 0)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 92, 66, 3, 116, 116, 84, 83)),
            reveal(intArrayOf(41, 67, 89, 8, 114, 55, 82, 74, 30, 103, 116, 84, 68, 2, 127)),
            reveal(intArrayOf(44, 5, 5, 30, 99, 53, 69, 95, 30, 102, 40, 80, 78, 67, 125, 63, 67)),
            reveal(intArrayOf(60, 86, 70, 8, 127, 59, 84, 64, 67, 112, 53, 90)),
            reveal(intArrayOf(40, 94, 93, 8, 96, 46, 69, 78, 12, 126, 116, 86, 91, 29)),
            reveal(intArrayOf(41, 71, 68, 31, 103, 41, 85, 66, 25, 118, 116, 88, 89, 10)),
            reveal(intArrayOf(41, 67, 70, 4, 117, 35, 25, 72, 2, 126)),
            reveal(intArrayOf(42, 71, 93, 67, 96, 46)),
            reveal(intArrayOf(61, 88, 74, 1, 105, 63, 89, 5, 30, 122, 46, 82)),
            reveal(intArrayOf(60, 94, 77, 30, 103, 40, 82, 74, 0, 34, 116, 80, 95, 67, 103, 57)),
            reveal(intArrayOf(60, 69, 78, 8, 103, 44, 80, 74, 31, 119, 63, 89, 5, 14, 124, 55)),
            reveal(intArrayOf(46, 86, 89, 12, 125, 61, 71, 71, 24, 96, 116, 94, 69)),
        )
    }

    fun liveTvSources(): List<String> = liveTvSourceTable
}
