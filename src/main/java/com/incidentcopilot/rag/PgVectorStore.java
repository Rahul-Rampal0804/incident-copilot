package com.incidentcopilot.rag;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * PostgreSQL + pgvector implementation with an HNSW index on cosine distance.
 * Enabled by {@code copilot.vector-store=pgvector} (the "infra" profile).
 */
@Component
@ConditionalOnProperty(name = "copilot.vector-store", havingValue = "pgvector")
public class PgVectorStore implements VectorStore {

    private final JdbcTemplate jdbc;

    public PgVectorStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS vector");
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS kb_chunks (
                    id         TEXT PRIMARY KEY,
                    doc_id     TEXT NOT NULL,
                    doc_title  TEXT NOT NULL,
                    section    TEXT NOT NULL,
                    ordinal    INT  NOT NULL,
                    content    TEXT NOT NULL,
                    embedding  vector(%d) NOT NULL
                )""".formatted(EmbeddingService.DIMENSIONS));
        jdbc.execute("CREATE INDEX IF NOT EXISTS kb_chunks_hnsw ON kb_chunks USING hnsw (embedding vector_cosine_ops)");
    }

    @Override
    public void add(Chunk c, float[] embedding) {
        jdbc.update("""
                INSERT INTO kb_chunks (id, doc_id, doc_title, section, ordinal, content, embedding)
                VALUES (?, ?, ?, ?, ?, ?, ?::vector)
                ON CONFLICT (id) DO UPDATE SET content = EXCLUDED.content, embedding = EXCLUDED.embedding""",
                c.id(), c.docId(), c.docTitle(), c.section(), c.ordinal(), c.text(), toLiteral(embedding));
    }

    @Override
    public List<Hit> search(float[] query, int k) {
        // <=> is cosine distance in pgvector; similarity = 1 - distance.
        return jdbc.query("""
                SELECT id, doc_id, doc_title, section, ordinal, content, 1 - (embedding <=> ?::vector) AS similarity
                FROM kb_chunks ORDER BY embedding <=> ?::vector LIMIT ?""",
                (rs, i) -> new Hit(new Chunk(rs.getString("id"), rs.getString("doc_id"), rs.getString("doc_title"),
                        rs.getString("section"), rs.getInt("ordinal"), rs.getString("content")),
                        rs.getDouble("similarity")),
                toLiteral(query), toLiteral(query), k);
    }

    @Override
    public void clear() {
        jdbc.update("TRUNCATE kb_chunks");
    }

    static String toLiteral(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
