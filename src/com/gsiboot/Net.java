package com.gsiboot;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Small HTTP helper with manual redirects (GitHub, SourceForge and pixeldrain all redirect). */
final class Net {
    private static final int CONNECT_TIMEOUT_MS = 30000;
    private static final int READ_TIMEOUT_MS = 60000;
    static final String USER_AGENT = "GsiBoot/0.6 (Android)";

    private Net() {}

    static HttpURLConnection open(String address) throws IOException {
        return open(address, 0, null, null, false);
    }

    /** Opens a request that resumes at {@code rangeStart} bytes when possible. */
    static HttpURLConnection open(String address, long rangeStart) throws IOException {
        return open(address, rangeStart, null, null, false);
    }

    /** Full variant used for resumable downloads and conditional catalog refreshes. */
    static HttpURLConnection open(String address, long rangeStart, String etag, String lastModified,
                                  boolean allowNotModified) throws IOException {
        String current = address;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setRequestProperty("User-Agent", USER_AGENT);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (rangeStart > 0) c.setRequestProperty("Range", "bytes=" + rangeStart + "-");
            if (etag != null && !etag.isEmpty()) c.setRequestProperty("If-None-Match", etag);
            if (lastModified != null && !lastModified.isEmpty()) c.setRequestProperty("If-Modified-Since", lastModified);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String location = c.getHeaderField("Location");
                c.disconnect();
                if (location == null) throw new IOException("HTTP " + code + " without Location");
                current = new URL(new URL(current), location).toString();
                continue;
            }
            if (allowNotModified && code == HttpURLConnection.HTTP_NOT_MODIFIED) return c;
            if (code < 200 || code >= 300) {
                c.disconnect();
                throw new IOException("HTTP " + code + " for " + current);
            }
            return c;
        }
        throw new IOException("too many redirects");
    }

    static String readText(String address) throws IOException {
        HttpURLConnection c = open(address);
        try (InputStream in = c.getInputStream()) {
            return read(in);
        } finally {
            c.disconnect();
        }
    }

    static final class Text {
        final String body;          // null for 304
        final boolean notModified;
        final String etag;
        final String lastModified;

        Text(String body, boolean notModified, String etag, String lastModified) {
            this.body = body;
            this.notModified = notModified;
            this.etag = etag;
            this.lastModified = lastModified;
        }
    }

    static Text readTextConditional(String address, String etag, String lastModified) throws IOException {
        HttpURLConnection c = open(address, 0, etag, lastModified, true);
        try {
            if (c.getResponseCode() == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return new Text(null, true, etag, lastModified);
            }
            try (InputStream in = c.getInputStream()) {
                return new Text(read(in), false,
                        c.getHeaderField("ETag") != null ? c.getHeaderField("ETag") : etag,
                        c.getHeaderField("Last-Modified") != null ? c.getHeaderField("Last-Modified") : lastModified);
            }
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 16];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        return out.toString(StandardCharsets.UTF_8.name());
    }
}
