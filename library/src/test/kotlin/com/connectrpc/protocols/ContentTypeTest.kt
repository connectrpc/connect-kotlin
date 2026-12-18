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

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class ContentTypeTest {
    @Test
    fun canonicalizeContentType() {
        val cases = mapOf(
            "" to "",
            "application/proto" to "application/proto",
            "application/connect+proto" to "application/connect+proto",
            "Application/Proto" to "application/proto",
            "application/proto; foo=bar" to "application/proto",
            "application/proto;foo=bar" to "application/proto",
            "application/proto; charset=iso-8859-1" to "application/proto",
            "application/json; charset=utf-8" to "application/json",
            "application/json; charset=UTF-8" to "application/json",
            "application/json; charset=\"utf-8\"" to "application/json",
            "application/json; charset=utf-8; foo=bar" to "application/json",
            "application/json; foo=bar; charset=utf-8" to "application/json",
            "application/json; foo=\"a; b\"" to "application/json",
            "application/json;" to "application/json",
            "application/connect+json; CHARSET=utf-8" to "application/connect+json",
            "application/json; charset=iso-8859-1" to "application/json; charset=iso-8859-1",
            "application/json; foo=bar; charset=ISO-8859-1" to "application/json; charset=iso-8859-1",
            "application/connect+json; charset=iso-8859-1" to "application/connect+json; charset=iso-8859-1",
            "application/json; charset=utf-8; charset=utf-8" to "application/json; charset=utf-8; charset=utf-8",
            "application/json; foo" to "application/json; foo",
            "application/json; foo=\"bar" to "application/json; foo=\"bar",
            "application" to "application",
            "text/plain" to "text/plain",
        )
        for ((contentType, expected) in cases) {
            assertThat(canonicalizeContentType(contentType)).describedAs(contentType).isEqualTo(expected)
        }
    }
}
