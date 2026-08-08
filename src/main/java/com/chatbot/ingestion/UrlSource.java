package com.chatbot.ingestion;

import org.springframework.web.client.RestClient;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.util.Optional;

/**
 * {@link IngestionSource} backed by a URL. Fetches the content once at construction time
 * and serves it from an in-memory byte array. Suitable for web pages and raw GitHub URLs.
 */
public class UrlSource implements IngestionSource {

    private final URI uri;
    private final String fileName;
    private final String contentType;
    private final byte[] bytes;

    public UrlSource(URI uri, RestClient restClient) throws Exception {
        this.uri = uri;

        byte[] fetched = restClient.get()
                .uri(uri)
                .retrieve()
                .body(byte[].class);

        if (fetched == null) {
            throw new IllegalArgumentException("Empty response from URL: " + uri);
        }
        this.bytes = fetched;

        this.fileName = deriveFileName(uri);
        this.contentType = restClient.get()
                .uri(uri)
                .exchange((request, response) -> {
                    var headers = response.getHeaders();
                    return headers.getContentType() != null
                            ? headers.getContentType().toString()
                            : "";
                });
    }

    @Override
    public String getContentType() {
        return contentType;
    }

    @Override
    public String getFileName() {
        return fileName;
    }

    @Override
    public InputStream openStream() {
        return new ByteArrayInputStream(bytes);
    }

    @Override
    public Optional<URI> getSourceUri() {
        return Optional.of(uri);
    }

    @Override
    public long getSizeBytes() {
        return bytes.length;
    }

    private static String deriveFileName(URI uri) {
        String path = uri.getPath();
        if (path == null || path.isEmpty() || path.equals("/")) {
            return uri.getHost() != null ? uri.getHost() : "web-content";
        }
        int lastSlash = path.lastIndexOf('/');
        String name = path.substring(lastSlash + 1);
        // Strip query/hash fragments
        int q = name.indexOf('?');
        if (q != -1) name = name.substring(0, q);
        int h = name.indexOf('#');
        if (h != -1) name = name.substring(0, h);
        return name.isEmpty() ? "web-content" : name;
    }
}
