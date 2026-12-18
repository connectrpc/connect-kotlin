// Copyright 2022-2026 The Connect Authors
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.connectrpc.protocols

/**
 * Returns the media type of [contentType] with its parameters removed, so it
 * can be compared to an expected content-type.
 *
 * The exception is a JSON charset other than utf-8, which is kept so that the
 * result matches no expected content-type. A content-type that can't be parsed
 * is returned unchanged for the same reason.
 */
internal fun canonicalizeContentType(contentType: String): String {
    if (contentType.isCanonicalMediaType()) {
        return contentType
    }
    val mediaType = parseMediaType(contentType) ?: return contentType
    val charset = mediaType.parameters["charset"]?.lowercase()
    if (charset == null || charset == "utf-8" || !isJSONMediaType(mediaType.base)) {
        return mediaType.base
    }
    return "${mediaType.base}; charset=$charset"
}

private fun isJSONMediaType(base: String): Boolean {
    return base == "application/json" || base.endsWith("+json")
}

private fun String.isCanonicalMediaType(): Boolean {
    var slashes = 0
    for (character in this) {
        when (character) {
            in 'a'..'z', '.', '+', '-' -> {}
            '/' -> slashes++
            else -> return false
        }
    }
    return slashes == 1
}

private class MediaType(
    val base: String,
    val parameters: Map<String, String>,
)

// Parses a media type as defined in RFC 9110 Section 8.3.1. The base type and
// parameter names are case-insensitive, so they are lowercased.
private fun parseMediaType(contentType: String): MediaType? {
    val reader = MediaTypeReader(contentType)
    reader.skipWhitespace()
    val type = reader.readToken() ?: return null
    if (!reader.consume('/')) {
        return null
    }
    val subtype = reader.readToken() ?: return null
    val parameters = mutableMapOf<String, String>()
    while (true) {
        reader.skipWhitespace()
        if (reader.atEnd()) {
            break
        }
        if (!reader.consume(';')) {
            return null
        }
        reader.skipWhitespace()
        if (reader.atEnd()) {
            break
        }
        val name = reader.readToken()?.lowercase() ?: return null
        if (!reader.consume('=')) {
            return null
        }
        val value = reader.readQuotedString() ?: reader.readToken() ?: return null
        if (parameters.put(name, value) != null) {
            return null
        }
    }
    return MediaType("${type.lowercase()}/${subtype.lowercase()}", parameters)
}

private class MediaTypeReader(private val input: String) {
    private var index = 0

    fun atEnd(): Boolean = index >= input.length

    fun skipWhitespace() {
        while (index < input.length && (input[index] == ' ' || input[index] == '\t')) {
            index++
        }
    }

    fun consume(character: Char): Boolean {
        if (index < input.length && input[index] == character) {
            index++
            return true
        }
        return false
    }

    fun readToken(): String? {
        val start = index
        while (index < input.length && isTokenChar(input[index])) {
            index++
        }
        return if (index > start) input.substring(start, index) else null
    }

    fun readQuotedString(): String? {
        if (!consume('"')) {
            return null
        }
        val value = StringBuilder()
        while (index < input.length) {
            val character = input[index++]
            when (character) {
                '"' -> return value.toString()

                '\\' -> {
                    if (index >= input.length) {
                        return null
                    }
                    value.append(input[index++])
                }

                else -> value.append(character)
            }
        }
        return null
    }

    private fun isTokenChar(character: Char): Boolean {
        return character in 'a'..'z' ||
            character in 'A'..'Z' ||
            character in '0'..'9' ||
            character in "!#$%&'*+-.^_`|~"
    }
}
