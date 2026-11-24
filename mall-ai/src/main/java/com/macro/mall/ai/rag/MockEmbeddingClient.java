package com.macro.mall.ai.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 无 Key 时使用的确定性 mock embedding。
 *
 * <p>它不是语义模型，只是把中文单字/二元组和英文单词哈希进固定维度，
 * 用来验证“切块 -> 向量 -> 检索 -> 拼上下文”的链路。
 * 真实 RAG 必须换成 BGE-M3 等 embedding 模型。
 */
public class MockEmbeddingClient implements EmbeddingClient {

    private static final Pattern LATIN_WORD = Pattern.compile("[a-z0-9]+");

    private final int dimensions;

    public MockEmbeddingClient(int dimensions) {
        this.dimensions = Math.max(64, dimensions);
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        List<float[]> result = new ArrayList<>(texts.size());
        for (String text : texts) {
            result.add(embedOne(text));
        }
        return result;
    }

    private float[] embedOne(String text) {
        float[] vector = new float[dimensions];
        if (text == null || text.isBlank()) {
            vector[0] = 1f;
            return vector;
        }

        String normalized = text.toLowerCase(Locale.ROOT);
        List<String> tokens = new ArrayList<>();

        Matcher matcher = LATIN_WORD.matcher(normalized);
        while (matcher.find()) {
            tokens.add(matcher.group());
        }

        for (int i = 0; i < normalized.length(); i++) {
            char current = normalized.charAt(i);
            if (!isCjk(current)) {
                continue;
            }
            tokens.add(String.valueOf(current));
            if (i + 1 < normalized.length() && isCjk(normalized.charAt(i + 1))) {
                tokens.add(normalized.substring(i, i + 2));
            }
        }

        if (tokens.isEmpty()) {
            tokens.add(normalized);
        }

        for (String token : tokens) {
            int hash = token.hashCode();
            int index = Math.floorMod(hash, dimensions);
            float sign = ((hash >>> 1) & 1) == 0 ? 1f : -1f;
            vector[index] += sign;
        }
        normalize(vector);
        return vector;
    }

    private boolean isCjk(char c) {
        return c >= 0x4E00 && c <= 0x9FFF;
    }

    private void normalize(float[] vector) {
        double sum = 0;
        for (float value : vector) {
            sum += value * value;
        }
        if (sum == 0) {
            vector[0] = 1f;
            return;
        }
        float norm = (float) Math.sqrt(sum);
        for (int i = 0; i < vector.length; i++) {
            vector[i] /= norm;
        }
    }
}
