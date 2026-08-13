package com.chatbot.extraction.web;

import com.chatbot.extraction.ContentExtractor;
import com.chatbot.extraction.exception.DocumentExtractionException;
import com.chatbot.ingestion.detection.ContentDescriptor;
import com.chatbot.ingestion.source.IngestionSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Extracts content from a GitHub wiki page.
 * <p>
 * GitHub wikis are markdown files. The raw content URL is
 * {@code https://raw.githubusercontent.com/wiki/{owner}/{repo}/{page}.md}.
 * This extractor fetches the raw markdown and produces a single document.
 */
@Component
public class GitHubWikiExtractor implements ContentExtractor {

    private static final Logger log = LoggerFactory.getLogger(GitHubWikiExtractor.class);

    @Override
    public boolean supports(ContentDescriptor descriptor) {
        return descriptor.getCategory() == ContentDescriptor.Category.GITHUB_WIKI;
    }

    @Override
    public List<Document> extract(IngestionSource source) throws DocumentExtractionException {
        URI uri = source.getSourceUri()
                .orElseThrow(() -> new DocumentExtractionException("GitHubWikiExtractor requires a URL source"));

        String rawMarkdown;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(source.openStream(), StandardCharsets.UTF_8))) {

            StringBuilder content = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }
            rawMarkdown = content.toString().trim();

        } catch (DocumentExtractionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to read GitHub wiki content from '{}': {}", uri, e.getMessage(), e);
            throw new DocumentExtractionException("Failed to read GitHub wiki: " + uri, e);
        }

        if (rawMarkdown.isEmpty()) {
            throw new DocumentExtractionException("GitHub wiki page is empty: " + uri);
        }

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("source", uri.toString());
        metadata.put("content_type", "github_wiki");
        metadata.put("wiki_page", derivePageName(uri));

        log.info("Extracted GitHub wiki page '{}' ({} chars)", uri, rawMarkdown.length());
        return List.of(new Document(rawMarkdown, metadata));
    }

    private static String derivePageName(URI uri) {
        String path = uri.getPath();
        if (path == null || path.isEmpty()) {
            return "wiki";
        }
        int wikiIdx = path.indexOf("/wiki/");
        if (wikiIdx != -1) {
            String page = path.substring(wikiIdx + 6);
            int q = page.indexOf('?');
            if (q != -1) page = page.substring(0, q);
            return page.isEmpty() ? "wiki" : page;
        }
        return "wiki";
    }
}
