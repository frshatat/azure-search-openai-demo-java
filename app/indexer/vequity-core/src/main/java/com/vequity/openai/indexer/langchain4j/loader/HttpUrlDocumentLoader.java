package com.vequity.openai.indexer.langchain4j.loader;

import dev.langchain4j.data.document.DocumentSource;
import dev.langchain4j.data.document.Metadata;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Simple HTTP/HTTPS URL-backed DocumentSource.
 * Intended for pre-authenticated URLs such as Microsoft Graph @microsoft.graph.downloadUrl.
 */
public class HttpUrlDocumentLoader implements DocumentSource {

    private final String url;
    private final Metadata metadata;

    public HttpUrlDocumentLoader(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("url must not be null or blank");
        }
        this.url = url;
        this.metadata = buildMetadata(url);
    }

    private Metadata buildMetadata(String url) {
        Metadata m = new Metadata();
        m.put("source", url);
        m.put("file_path", url);
        String fileName = extractFileNameFromUrl(url);
        m.put("file_name", fileName);
        m.put("filename", fileName);
        // Probe headers via HEAD
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("HEAD");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            int len = conn.getContentLength();
            if (len >= 0) m.put("file_content_length", String.valueOf(len));
            String contentType = conn.getContentType();
            if (contentType != null && !contentType.isBlank()) {
                m.put("content_type", contentType);
            }
            String contentDisp = conn.getHeaderField("Content-Disposition");
            if (contentDisp != null) {
                String cdName = parseFilenameFromContentDisposition(contentDisp);
                if (cdName != null && !cdName.isBlank()) {
                    m.put("file_name", cdName);
                    m.put("filename", cdName);
                }
            }
        } catch (Exception ignored) {
            // optional
        }
        return m;
    }

    private String parseFilenameFromContentDisposition(String contentDisp) {
        // formats like: attachment; filename="foo.pdf"; filename*=UTF-8''foo.pdf
        try {
            String lower = contentDisp.toLowerCase();
            int idx = lower.indexOf("filename=");
            if (idx >= 0) {
                String part = contentDisp.substring(idx + 9).trim();
                if (part.startsWith("\"")) {
                    int end = part.indexOf('"', 1);
                    if (end > 1) return part.substring(1, end);
                }
                int semi = part.indexOf(';');
                if (semi > 0) return part.substring(0, semi).trim();
                return part;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String extractFileNameFromUrl(String url) {
        try {
            URL u = new URL(url);
            String path = u.getPath();
            if (path == null || path.isEmpty()) return "unknown";
            String name = path.substring(path.lastIndexOf('/') + 1);
            return name.isEmpty() ? "unknown" : name;
        } catch (Exception e) {
            return "unknown";
        }
    }

    @Override
    public InputStream inputStream() {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(60_000);
            return conn.getInputStream();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to open HTTP stream for URL: " + url, e);
        }
    }

    @Override
    public Metadata metadata() {
        return metadata;
    }
}
