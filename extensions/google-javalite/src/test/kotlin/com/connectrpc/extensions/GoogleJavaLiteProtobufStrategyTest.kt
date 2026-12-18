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

import com.connectrpc.CODEC_NAME_PROTO
import com.connectrpc.google.rpc.Status
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.Test

class GoogleJavaLiteProtobufStrategyTest {
    private val strategy = GoogleJavaLiteProtobufStrategy()

    @Test
    fun codecForMessage() {
        val codec = strategy.codec(Status::class)
        assertThat(codec.encodingName()).isEqualTo(CODEC_NAME_PROTO)
        val status = Status.newBuilder().setCode(123).setMessage("hello").build()
        val roundTripped = codec.deserialize(codec.serialize(status))
        assertThat(roundTripped).isEqualTo(status)
    }

    @Test
    fun codecForNonMessage() {
        assertThatThrownBy { strategy.codec(String::class) }
            .isExactlyInstanceOf(RuntimeException::class.java)
            .hasMessage("class kotlin.String does not extend MessageLite")
    }
}
