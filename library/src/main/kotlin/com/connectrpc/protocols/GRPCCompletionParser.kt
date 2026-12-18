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

import com.connectrpc.Code
import com.connectrpc.ConnectErrorDetail
import com.connectrpc.ErrorDetailParser
import com.connectrpc.Headers
import com.connectrpc.Trailers
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.encodeUtf8

internal class GRPCCompletionParser(
    private val errorDetailParser: ErrorDetailParser,
) {
    /**
     * Parses the completion of a GRPC response from the headers
     * (for trailers-only responses) or trailers.
     *
     * Returns an "absent" completion if unable to be parsed.
     */
    internal fun parse(headers: Headers, hasBody: Boolean, trailers: Trailers): GRPCCompletion {
        val statusCode: Int
        val statusMetadata: Map<String, List<String>>
        val trailersOnly: Boolean
        if (!hasBody && trailers.isEmpty()) {
            statusMetadata = headers
            trailersOnly = true
        } else {
            statusMetadata = trailers
            trailersOnly = false
        }
        statusCode = parseStatus(statusMetadata)
            ?: return GRPCCompletion(
                present = false,
                code = Code.UNKNOWN,
                message = "protocol error: status is missing from trailers",
                metadata = statusMetadata,
            )
        // Note: we report combined headers and trailers as exception meta, so
        // caller doesn't have to check both, which is particularly important
        // since server could actually serialize them together in a single bucket
        // for a gRPC "trailers only" response.
        val exceptionMeta = headers.plus(trailers)
        return GRPCCompletion(
            code = Code.fromValue(statusCode),
            message = parseMessage(statusMetadata).utf8(),
            errorDetails = connectErrorDetails(statusMetadata),
            metadata = exceptionMeta,
            trailersOnly = trailersOnly,
        )
    }

    private fun connectErrorDetails(trailers: Trailers): List<ConnectErrorDetail> {
        val rawError = trailers[GRPC_STATUS_DETAILS_TRAILERS]?.first()?.decodeBase64()?.toByteArray()
        if (rawError != null) {
            try {
                return errorDetailParser.parseDetails(rawError)
            } catch (_: Throwable) {
                // no-op
            }
        }
        return emptyList()
    }

    private fun parseStatus(trailers: Trailers): Int? {
        return trailers[GRPC_STATUS_TRAILER]?.first()?.toIntOrNull()
    }

    private fun parseMessage(trailers: Trailers): ByteString {
        val message = trailers[GRPC_MESSAGE_TRAILER]?.first()
            ?: return ByteString.EMPTY
        return grpcPercentDecode(message).encodeUtf8()
    }

    // grpcPercentEncode/grpcPercentDecode follows RFC 3986 Section 2.1 and the gRPC HTTP/2 spec.
    // It's a variant of URL-encoding with fewer reserved characters. It's intended
    // to take UTF-8 encoded text and escape non-ASCII bytes so that they're valid
    // HTTP/1 headers, while still maximizing readability of the data on the wire.
    //
    // The grpc-message trailer (used for human-readable error messages) should be
    // percent-encoded.
    //
    // References:
    //
    // 	https://github.com/grpc/grpc/blob/master/doc/PROTOCOL-HTTP2.md#responses
    // 	https://datatracker.ietf.org/doc/html/rfc3986#section-2.1
    //
    // A "%" that doesn't start a valid escape is left as-is, matching connect-go.
    private fun grpcPercentDecode(encoded: String): String {
        if (encoded.indexOf('%') < 0) {
            return encoded
        }
        val buffer = Buffer()
        var literalStart = 0
        var index = 0
        while (index < encoded.length) {
            if (encoded[index] == '%' && index + 2 < encoded.length) {
                val high = hexValue(encoded[index + 1])
                val low = hexValue(encoded[index + 2])
                if (high >= 0 && low >= 0) {
                    buffer.writeUtf8(encoded, literalStart, index)
                    buffer.writeByte(high shl 4 or low)
                    index += 3
                    literalStart = index
                    continue
                }
            }
            index++
        }
        buffer.writeUtf8(encoded, literalStart, encoded.length)
        return buffer.readUtf8()
    }

    private fun hexValue(character: Char): Int = when (character) {
        in '0'..'9' -> character - '0'
        in 'a'..'f' -> character - 'a' + 10
        in 'A'..'F' -> character - 'A' + 10
        else -> -1
    }
}
