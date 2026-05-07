package com.wjs.rag.infrastructure.embedding;

import com.wjs.rag.application.embedding.EmbeddingService;
import com.wjs.rag.config.RagProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * 确定性 Mock：由文本哈希展开为固定维度向量并做 L2 归一化（与「先不出网」策略兼容）。
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.rag.embedding", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockEmbeddingService implements EmbeddingService {

    private final RagProperties ragProperties;

    @Override
    public float[] embed(String text) {
        int dim = ragProperties.getEmbeddingDimension();
        byte[] seed = sha256(text == null ? "" : text);
        float[] v = new float[dim];
        for (int i = 0; i < dim; i++) {
            int b = seed[i % seed.length] & 0xFF;
            v[i] = (b / 127.5f) - 1f;
        }
        normalizeL2(v);
        return v;
    }

    private static byte[] sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void normalizeL2(float[] v) {
        double sum = 0;
        for (float f : v) {
            sum += (double) f * f;
        }
        double norm = Math.sqrt(sum);
        if (norm < 1e-9) {
            Arrays.fill(v, 0f);
            if (v.length > 0) {
                v[0] = 1f;
            }
            return;
        }
        for (int i = 0; i < v.length; i++) {
            v[i] = (float) (v[i] / norm);
        }
    }
}
