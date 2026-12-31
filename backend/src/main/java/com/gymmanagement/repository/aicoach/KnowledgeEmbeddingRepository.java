package com.gymmanagement.repository.aicoach;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.nio.ByteBuffer;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class KnowledgeEmbeddingRepository {

    private final JdbcTemplate jdbc;

    public Optional<float[]> find(String modelAndText) {
        return jdbc.query("""
                SELECT vector_data FROM ai_knowledge_embeddings
                WHERE content_hash = HASHBYTES('SHA2_256', CONVERT(nvarchar(max), ?))
                """, (rs, row) -> {
            var buffer = ByteBuffer.wrap(rs.getBytes(1)).asFloatBuffer();
            float[] vector = new float[buffer.remaining()];
            buffer.get(vector);
            return vector;
        }, modelAndText).stream().findFirst();
    }

    public void save(String modelAndText, float[] vector) {
        ByteBuffer data = ByteBuffer.allocate(vector.length * Float.BYTES);
        data.asFloatBuffer().put(vector);
        jdbc.update("""
                DECLARE @hash binary(32) = HASHBYTES('SHA2_256', CONVERT(nvarchar(max), ?));
                INSERT INTO ai_knowledge_embeddings (content_hash, vector_data)
                SELECT @hash, ? WHERE NOT EXISTS (
                    SELECT 1 FROM ai_knowledge_embeddings WITH (UPDLOCK, HOLDLOCK) WHERE content_hash = @hash
                )
                """, modelAndText, data.array());
    }
}
