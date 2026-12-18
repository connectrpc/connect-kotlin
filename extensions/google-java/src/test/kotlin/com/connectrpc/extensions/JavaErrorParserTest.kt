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

package com.connectrpc.extensions

import com.connectrpc.AnyError
import com.connectrpc.ConnectErrorDetail
import com.connectrpc.google.rpc.Status
import com.google.protobuf.ByteString
import com.google.protobuf.Duration
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.Test

class JavaErrorParserTest {
    private val parser = JavaErrorParser

    @Test
    fun unpackingProto() {
        val proto = Status.newBuilder()
            .setCode(123)
            .setMessage("hello")
            .build()
        val serializedError = AnyError(
            "type.googleapis.com/google.rpc.Status",
            proto.toByteArray().toByteString(),
        )
        val unpacked = parser.unpack(serializedError, Status::class)
        assertThat(unpacked!!.code).isEqualTo(123)
        assertThat(unpacked.message).isEqualTo("hello")
    }

    @Test
    fun detailParsingEmptyDetails() {
        val proto = Status.newBuilder()
            .setCode(123)
            .setMessage("hello")
            .build()
        val details = parser.parseDetails(proto.toByteArray())
        assertThat(details).isEmpty()
    }

    @Test
    fun detailsParsingManyDetails() {
        val proto = Status.newBuilder()
            .setCode(123)
            .setMessage("hello")
            .addDetails(
                com.google.protobuf.Any.newBuilder()
                    .setTypeUrl("any_message_1")
                    .setValue(ByteString.copyFrom("value_1".encodeToByteArray()))
                    .build(),
            )
            .addDetails(
                com.google.protobuf.Any.newBuilder()
                    .setTypeUrl("any_message_2")
                    .setValue(ByteString.copyFrom("value_2".encodeToByteArray()))
                    .build(),
            )
            .build()
        val details = parser.parseDetails(proto.toByteArray())
        assertThat(details).containsExactly(ConnectErrorDetail("any_message_1", "value_1".encodeUtf8()), ConnectErrorDetail("any_message_2", "value_2".encodeUtf8()))
    }

    @Test
    fun unpackingWrongTypeReturnsNull() {
        val duration = Duration.newBuilder().setSeconds(5).build()
        val serializedError = AnyError(
            "type.googleapis.com/google.protobuf.Duration",
            duration.toByteArray().toByteString(),
        )
        assertThat(parser.unpack(serializedError, Status::class)).isNull()
    }

    @Test
    fun unpackingNonMessageThrows() {
        val serializedError = AnyError("type.googleapis.com/google.protobuf.Duration", "".encodeUtf8())
        assertThatThrownBy { parser.unpack(serializedError, String::class) }
            .isExactlyInstanceOf(RuntimeException::class.java)
            .hasMessage("class kotlin.String does not extend Message")
    }

    @Test
    fun unpackingDetailFromStatus() {
        val duration = Duration.newBuilder().setSeconds(5).setNanos(250).build()
        val status = Status.newBuilder()
            .setCode(123)
            .addDetails(
                com.google.protobuf.Any.newBuilder()
                    .setTypeUrl("type.googleapis.com/google.protobuf.Duration")
                    .setValue(duration.toByteString())
                    .build(),
            )
            .build()
        val details = parser.parseDetails(status.toByteArray())
        assertThat(details).hasSize(1)
        assertThat(details[0].type).isEqualTo("type.googleapis.com/google.protobuf.Duration")
        val unpacked = parser.unpack(AnyError(details[0].type, details[0].payload), Duration::class)
        assertThat(unpacked).isEqualTo(duration)
    }
}
