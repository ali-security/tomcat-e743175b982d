/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.apache.coyote.http2;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

import org.junit.Assert;
import org.junit.Test;

/*
 * Frames with multiple errors must report the more serious ConnectionException rather than a StreamException for an
 * unexpected frame type. Otherwise, during the initial connection handling (where a SETTINGS frame is expected), an
 * oversized or invalid frame is not treated as a connection error and the connection is not released.
 */
public class TestHttp2ParserValidateFrame {

    private static final int MAX_FRAME_SIZE = 16 * 1024;


    @Test
    public void testUnexpectedTypeOversizedFrame() throws Exception {
        Http2Parser parser = createParser();
        try {
            parser.validateFrame(FrameType.SETTINGS, FrameType.HEADERS, 1, 0, MAX_FRAME_SIZE + 1);
            Assert.fail("Expected an exception");
        } catch (ConnectionException expected) {
            Assert.assertEquals(Http2Error.FRAME_SIZE_ERROR, expected.getError());
        }
    }


    @Test
    public void testUnexpectedTypeInvalidStream() throws Exception {
        Http2Parser parser = createParser();
        try {
            // PING is only valid on stream zero
            parser.validateFrame(FrameType.SETTINGS, FrameType.PING, 1, 0, 8);
            Assert.fail("Expected an exception");
        } catch (ConnectionException expected) {
            Assert.assertEquals(Http2Error.PROTOCOL_ERROR, expected.getError());
        }
    }


    @Test
    public void testUnexpectedTypeInvalidPayloadSize() throws Exception {
        Http2Parser parser = createParser();
        try {
            // PING payload must be 8 bytes
            parser.validateFrame(FrameType.SETTINGS, FrameType.PING, 0, 0, 9);
            Assert.fail("Expected an exception");
        } catch (ConnectionException expected) {
            Assert.assertEquals(Http2Error.FRAME_SIZE_ERROR, expected.getError());
        }
    }


    @Test
    public void testUnexpectedTypeOtherwiseValid() throws Exception {
        Http2Parser parser = createParser();
        try {
            parser.validateFrame(FrameType.SETTINGS, FrameType.PING, 0, 0, 8);
            Assert.fail("Expected an exception");
        } catch (StreamException expected) {
            Assert.assertEquals(Http2Error.PROTOCOL_ERROR, expected.getError());
        }
    }


    @Test
    public void testExpectedTypeValid() throws Exception {
        Http2Parser parser = createParser();
        parser.validateFrame(FrameType.SETTINGS, FrameType.SETTINGS, 0, 0, 6);
    }


    private static Http2Parser createParser() {
        InvocationHandler handler = (proxy, method, args) -> {
            String name = method.getName();
            if ("getMaxFrameSize".equals(name)) {
                return Integer.valueOf(MAX_FRAME_SIZE);
            }
            Class<?> returnType = method.getReturnType();
            if (returnType == boolean.class) {
                return Boolean.FALSE;
            } else if (returnType == int.class) {
                return Integer.valueOf(0);
            } else if (returnType == long.class) {
                return Long.valueOf(0);
            } else if ("toString".equals(name)) {
                return "TestHttp2ParserValidateFrameProxy";
            }
            return null;
        };
        Http2Parser.Input input = (Http2Parser.Input) Proxy.newProxyInstance(
                TestHttp2ParserValidateFrame.class.getClassLoader(), new Class<?>[] { Http2Parser.Input.class },
                handler);
        Http2Parser.Output output = (Http2Parser.Output) Proxy.newProxyInstance(
                TestHttp2ParserValidateFrame.class.getClassLoader(), new Class<?>[] { Http2Parser.Output.class },
                handler);
        return new Http2Parser("test", input, output);
    }
}
