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
package org.apache.catalina.servlets;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletResponse;

import org.junit.Assert;
import org.junit.Test;

import static org.apache.catalina.startup.SimpleHttpClient.CRLF;

import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.SimpleHttpClient;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.startup.TomcatBaseTest;
import org.apache.tomcat.util.buf.ByteChunk;
import org.apache.tomcat.websocket.server.WsContextListener;

public class TestWebdavServlet extends TomcatBaseTest {

    // @formatter:off
    private static final String LOCK_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\" ?>\n" +
            "<D:lockinfo xmlns:D='DAV:'>\n" +
            "  <D:lockscope><D:exclusive/></D:lockscope>\n" +
            "  <D:locktype><D:write/></D:locktype>\n" +
            "  <D:owner>someone</D:owner>\n" +
            "</D:lockinfo>";

    private static final String PROPFIND_PROP =
            "<?xml version=\"1.0\" encoding=\"utf-8\" ?> \n" +
            "<D:propfind xmlns:D=\"DAV:\">\n" +
            "  <D:prop>\n" +
            "    <D:getcontenttype/>\n" +
            "    <T:customprop xmlns:T=\"http://tomcat.apache.org/testsuite\"/>\n" +
            "    <T:othercustomprop xmlns:T=\"http://tomcat.apache.org/testsuite\"/>\n" +
            "    <D:getcontentlength/>\n" +
            "  </D:prop>\n" +
            "</D:propfind>";
    // @formatter:on

    /*
     * Test attempting to access special paths (WEB-INF/META-INF) using WebdavServlet
     */
    @Test
    public void testGetSpecials() throws Exception {
        Tomcat tomcat = getTomcatInstance();

        String contextPath = "/examples";

        File appDir = new File(getBuildDirectory(), "webapps" + contextPath);
        // app dir is relative to server home
        org.apache.catalina.Context ctx =
            tomcat.addWebapp(null, "/examples", appDir.getAbsolutePath());

        Tomcat.addServlet(ctx, "webdav", new WebdavServlet());
        ctx.addServletMappingDecoded("/*", "webdav");

        tomcat.start();

        final ByteChunk res = new ByteChunk();

        int rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/WEB-INF/web.xml", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/WEB-INF/doesntexistanywhere", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/WEB-INF/", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/META-INF/MANIFEST.MF", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/META-INF/doesntexistanywhere", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

    }

    /*
     * Test https://bz.apache.org/bugzilla/show_bug.cgi?id=50026
     * Verify protection of special paths with re-mount of web app resource root.
     */
    @Test
    public void testGetWithSubpathmount() throws Exception {
        Tomcat tomcat = getTomcatInstance();

        String contextPath = "/examples";

        File appDir = new File(getBuildDirectory(), "webapps" + contextPath);
        // app dir is relative to server home
        org.apache.catalina.Context ctx =
            tomcat.addWebapp(null, "/examples", appDir.getAbsolutePath());

        Tomcat.addServlet(ctx, "webdav", new WebdavServlet());
        ctx.addServletMappingDecoded("/webdav/*", "webdav");
        ctx.addApplicationListener(WsContextListener.class.getName());

        tomcat.start();

        final ByteChunk res = new ByteChunk();

        // Make sure WebdavServlet isn't exposing special directories
        // by remounting the webapp under a sub-path

        int rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/webdav/WEB-INF/web.xml", res, null);

        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);
        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/webdav/WEB-INF/doesntexistanywhere", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);
        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/webdav/WEB-INF/", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/webdav/META-INF/MANIFEST.MF", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/webdav/META-INF/doesntexistanywhere", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

        // Make sure WebdavServlet is serving resources
        // relative to the map/mount point
        final ByteChunk rootResource = new ByteChunk();
        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/index.html", rootResource, null);
        Assert.assertEquals(HttpServletResponse.SC_OK, rc);

        final ByteChunk subpathResource = new ByteChunk();
        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/webdav/index.html", subpathResource, null);
        Assert.assertEquals(HttpServletResponse.SC_OK, rc);

        Assert.assertEquals(rootResource.toString(), subpathResource.toString());

        rc =getUrl("http://localhost:" + getPort() + contextPath +
                "/webdav/static/index.html", res, null);
        Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);

    }

    public static int getUrl(String path, ByteChunk out,
            Map<String, List<String>> resHead) throws IOException {
        out.recycle();
        return TomcatBaseTest.getUrl(path, out, resHead);
    }


    /*
     * Only tests LOCK bodies exceeding limit. Other tests cover valid LOCK bodies.
     */
    @Test
    public void testLockBodyLimit() throws Exception {
        doTestLimit("LOCK", LOCK_BODY);
    }


    /*
     * Only tests PROPFIND bodies exceeding limit. Other tests cover valid PROPFIND bodies.
     */
    @Test
    public void testPropFindBodyLimit() throws Exception {
        doTestLimit("PROPFIND", PROPFIND_PROP);
    }


    private void doTestLimit(String method, String requestBody) throws Exception {

        Tomcat tomcat = getTomcatInstance();

        File appDir = new File("test/webapp");
        Context ctxt = tomcat.addContext("", appDir.getAbsolutePath());

        Wrapper webdavServlet = Tomcat.addServlet(ctxt, "webdav", new WebdavServlet());
        webdavServlet.addInitParameter("listings", "true");
        webdavServlet.addInitParameter("secret", "foo");
        webdavServlet.addInitParameter("readonly", "false");
        webdavServlet.addInitParameter("maxRequestBodySize", "10");

        ctxt.addServletMappingDecoded("/*", "webdav");
        tomcat.start();

        // With content length
        Client client = new Client();
        client.setPort(getPort());

        // @formatter:off
        client.setRequest(new String[] {
                method + " / HTTP/1.1" + CRLF +
                    "Host: localhost:" + getPort() + CRLF +
                    "Content-Length: " + requestBody.length() + CRLF +
                    "Connection: Close" + CRLF +
                    CRLF +
                    requestBody
                });
        // @formatter:on
        client.connect();
        client.processRequest(true);
        Assert.assertTrue(client.getResponseLine(), client.isResponse413());

        // Without content length
        client.reset();

        // @formatter:off
        client.setRequest(new String[] {
                method + " / HTTP/1.1" + CRLF +
                    "Host: localhost:" + getPort() + CRLF +
                    "Transfer-Encoding: chunked" + CRLF +
                    "Connection: Close" + CRLF +
                    CRLF +
                    Integer.toHexString(requestBody.length()) + CRLF +
                    requestBody + CRLF +
                    "0" + CRLF +
                    CRLF
                });
        // @formatter:on
        client.connect();
        client.processRequest(true);
        Assert.assertTrue(client.getResponseLine(), client.isResponse413());
    }


    /*
     * COPY and MOVE both use the recursive copyResource(Map, String, String)
     * method. When a collection containing WEB-INF or META-INF (e.g. the web
     * application root) is copied, the special directories must not be copied
     * to a location from where their content would be externally accessible.
     */
    @Test
    public void testCopySkipsSpecialPaths() throws Exception {
        doTestCopySpecialPaths(false);
    }


    @Test
    public void testCopySpecialPathsAllowed() throws Exception {
        doTestCopySpecialPaths(true);
    }


    private void doTestCopySpecialPaths(boolean allowSpecialPaths) throws Exception {

        Tomcat tomcat = getTomcatInstance();

        File docBase = new File(getTemporaryDirectory(), "webdav-copy-special-" + allowSpecialPaths);
        addDeleteOnTearDown(docBase);
        File webInf = new File(docBase, "WEB-INF");
        File metaInf = new File(docBase, "META-INF");
        Assert.assertTrue(webInf.mkdirs());
        Assert.assertTrue(metaInf.mkdirs());
        Files.write(new File(webInf, "secret.txt").toPath(), "web-inf-secret".getBytes(StandardCharsets.US_ASCII));
        Files.write(new File(metaInf, "secret.txt").toPath(), "meta-inf-secret".getBytes(StandardCharsets.US_ASCII));

        Context ctxt = tomcat.addContext("", docBase.getAbsolutePath());

        WebdavServlet servlet = new WebdavServlet();
        Wrapper webdavServlet = Tomcat.addServlet(ctxt, "webdav", servlet);
        webdavServlet.addInitParameter("readonly", "false");
        if (allowSpecialPaths) {
            webdavServlet.addInitParameter("allowSpecialPaths", "true");
        }
        webdavServlet.setLoadOnStartup(1);

        ctxt.addServletMappingDecoded("/*", "webdav");
        tomcat.start();

        Method copyResource = WebdavServlet.class.getDeclaredMethod("copyResource", Map.class, String.class,
                String.class);
        copyResource.setAccessible(true);

        doTestCopySpecialPath(servlet, copyResource, docBase, allowSpecialPaths, "/WEB-INF", "/leaked-web-inf",
                "web-inf-secret");
        doTestCopySpecialPath(servlet, copyResource, docBase, allowSpecialPaths, "/META-INF", "/leaked-meta-inf",
                "meta-inf-secret");
    }


    private void doTestCopySpecialPath(WebdavServlet servlet, Method copyResource, File docBase,
            boolean allowSpecialPaths, String source, String dest, String expectedContent) throws Exception {

        Map<String,Integer> errorList = new HashMap<>();
        Boolean result = (Boolean) copyResource.invoke(servlet, errorList, source, dest);

        Assert.assertTrue(result.booleanValue());
        Assert.assertTrue(errorList.toString(), errorList.isEmpty());

        File copied = new File(docBase, dest.substring(1) + File.separator + "secret.txt");
        Assert.assertEquals(Boolean.valueOf(allowSpecialPaths), Boolean.valueOf(copied.exists()));

        ByteChunk res = new ByteChunk();
        int rc = getUrl("http://localhost:" + getPort() + dest + "/secret.txt", res, null);
        if (allowSpecialPaths) {
            Assert.assertEquals(HttpServletResponse.SC_OK, rc);
            Assert.assertEquals(expectedContent, res.toString());
        } else {
            Assert.assertEquals(HttpServletResponse.SC_NOT_FOUND, rc);
            Assert.assertFalse(new File(docBase, dest.substring(1)).exists());
        }
    }


    private static final class Client extends SimpleHttpClient {

        @Override
        public boolean isResponseBodyOK() {
            return true;
        }
    }

}
