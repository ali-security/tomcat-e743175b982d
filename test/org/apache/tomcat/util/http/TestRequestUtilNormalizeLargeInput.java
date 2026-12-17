/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.tomcat.util.http;

import org.junit.Assert;
import org.junit.Test;

/*
 * The time taken to normalize a path must be proportional to the length of the path. Long runs of '/' and many "/./"
 * or "/../" segments must not trigger O(n^2) processing.
 */
public class TestRequestUtilNormalizeLargeInput {

    private static final int COUNT = 500000;

    private static final char[] ALPHABET = new char[] { '/', '.', 'a', '\\' };

    private static final int MAX_EXHAUSTIVE_LENGTH = 8;


    @Test(timeout = 10000)
    public void testManyAdjacentSlashes() {
        String input = "/a" + repeat("/", COUNT) + "b";
        Assert.assertEquals("/a/b", RequestUtil.normalize(input));
    }


    @Test(timeout = 10000)
    public void testManyTrailingSlashes() {
        String input = "/a" + repeat("/", COUNT);
        Assert.assertEquals("/a/", RequestUtil.normalize(input));
    }


    @Test(timeout = 10000)
    public void testManyDotSegments() {
        String input = "/a" + repeat("/.", COUNT) + "/b";
        Assert.assertEquals("/a/b", RequestUtil.normalize(input));
    }


    @Test(timeout = 10000)
    public void testManyDotDotSegments() {
        String input = repeat("/a", COUNT) + repeat("/..", COUNT) + "/b";
        Assert.assertEquals("/b", RequestUtil.normalize(input));
    }


    @Test(timeout = 10000)
    public void testManyDotDotSegmentsOutsideContext() {
        String input = repeat("/a", COUNT) + repeat("/..", COUNT + 1) + "/b";
        Assert.assertNull(RequestUtil.normalize(input));
    }


    @Test(timeout = 10000)
    public void testManyMixedSegments() {
        int count = COUNT / 10;
        String input = repeat("/a//./b/../", count);
        Assert.assertEquals(repeat("/a", count) + "/", RequestUtil.normalize(input));
    }


    /*
     * The single pass implementation must return exactly the same result as the previous (simple but O(n^2))
     * implementation. Compare them for every path of up to MAX_EXHAUSTIVE_LENGTH characters built from the characters
     * that are significant to normalization.
     */
    @Test
    public void testSameResultAsIterativeImplementation() {
        int radix = ALPHABET.length;
        for (int length = 0; length <= MAX_EXHAUSTIVE_LENGTH; length++) {
            char[] chars = new char[length];
            int total = 1;
            for (int i = 0; i < length; i++) {
                total *= radix;
            }
            for (int n = 0; n < total; n++) {
                int v = n;
                for (int i = 0; i < length; i++) {
                    chars[i] = ALPHABET[v % radix];
                    v /= radix;
                }
                String path = new String(chars);
                Assert.assertEquals(path, iterativeNormalize(path, true), RequestUtil.normalize(path, true));
                Assert.assertEquals(path, iterativeNormalize(path, false), RequestUtil.normalize(path, false));
            }
        }
    }


    private static String repeat(String s, int count) {
        StringBuilder sb = new StringBuilder(s.length() * count);
        for (int i = 0; i < count; i++) {
            sb.append(s);
        }
        return sb.toString();
    }


    /*
     * The implementation of RequestUtil.normalize(String, boolean) before the single pass processing was introduced.
     */
    private static String iterativeNormalize(String path, boolean replaceBackSlash) {
        if (path == null) {
            return null;
        }

        String normalized = path;

        if (replaceBackSlash && normalized.indexOf('\\') >= 0) {
            normalized = normalized.replace('\\', '/');
        }

        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }

        boolean addedTrailingSlash = false;
        if (normalized.endsWith("/.") || normalized.endsWith("/..")) {
            normalized = normalized + "/";
            addedTrailingSlash = true;
        }

        while (true) {
            int index = normalized.indexOf("//");
            if (index < 0) {
                break;
            }
            normalized = normalized.substring(0, index) + normalized.substring(index + 1);
        }

        while (true) {
            int index = normalized.indexOf("/./");
            if (index < 0) {
                break;
            }
            normalized = normalized.substring(0, index) + normalized.substring(index + 2);
        }

        while (true) {
            int index = normalized.indexOf("/../");
            if (index < 0) {
                break;
            }
            if (index == 0) {
                return null;
            }
            int index2 = normalized.lastIndexOf('/', index - 1);
            normalized = normalized.substring(0, index2) + normalized.substring(index + 3);
        }

        if (normalized.length() > 1 && addedTrailingSlash) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }

        return normalized;
    }
}
