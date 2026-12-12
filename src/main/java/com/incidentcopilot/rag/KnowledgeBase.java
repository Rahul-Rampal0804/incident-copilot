package com.incidentcopilot.rag;

import com.incidentcopilot.config.CopilotProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ingestion pipeline: load markdown from {@code classpath:knowledge/**}, chunk, embed, index in BM25 and the
 * vector store. Runs once at startup (about 1-2 seconds for this corpus).
 */
@Component
public class KnowledgeBase {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBase.class);

    private final Bm25Index bm25;
    private final VectorStore vectors;
    private final EmbeddingService embeddings;
    private final MarkdownChunker chunker;
    private final Map<String, KnowledgeDocument> documents = new LinkedHashMap<>();
    private int chunkCount;

    public KnowledgeBase(Bm25Index bm25, VectorStore vectors, EmbeddingService embeddings, CopilotProperties props) {
        this.bm25 = bm25;
        this.vectors = vectors;
        this.embeddings = embeddings;
        this.chunker = new MarkdownChunker(props.retrieval().chunkMaxChars(), props.retrieval().chunkOverlapChars());
        ingest(loadFromClasspath());
    }

    public synchronized void ingest(List<KnowledgeDocument> docs) {
        long start = System.currentTimeMillis();
        vectors.clear();
        for (KnowledgeDocument doc : docs) {
            documents.put(doc.id(), doc);
            for (Chunk chunk : chunker.chunk(doc)) {
                bm25.add(chunk);
                vectors.add(chunk, embeddings.embed(chunk.indexText()));
                chunkCount++;
            }
        }
        log.info("Knowledge base: {} documents, {} chunks indexed in {} ms",
                documents.size(), chunkCount, System.currentTimeMillis() - start);
    }

    public Map<String, KnowledgeDocument> documents() {
        return Collections.unmodifiableMap(documents);
    }

    public int chunkCount() {
        return chunkCount;
    }

    static List<KnowledgeDocument> loadFromClasspath() {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath*:knowledge/**/*.md");
            List<KnowledgeDocument> docs = new ArrayList<>();
            for (Resource r : resources) {
                String text = new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                String filename = r.getFilename();
                String id = filename.substring(0, filename.length() - 3);
                String title = text.lines().filter(l -> l.startsWith("# ")).findFirst()
                        .map(l -> l.substring(2).trim()).orElse(id);
                String type = r.getURL().getPath().contains("/postmortems/") ? "postmortem" : "runbook";
                docs.add(new KnowledgeDocument(id, title, type, text));
            }
            docs.sort((a, b) -> a.id().compareTo(b.id()));
            return docs;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
