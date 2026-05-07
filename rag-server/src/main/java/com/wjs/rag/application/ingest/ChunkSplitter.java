package com.wjs.rag.application.ingest;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 结构优先的简化分块：按最大字符数切分并带 overlap（与冻结 v0 思路一致的可调实现）。
 */
@Component
public class ChunkSplitter {

    private static final int MAX_CHARS = 900;
    private static final int OVERLAP = 120;

    public List<String> split(String text) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }
        String t = text.replace("\r\n", "\n").trim();
        int start = 0;
        while (start < t.length()) {
            int end = Math.min(t.length(), start + MAX_CHARS);
            // 尽量在换行处截断
            if (end < t.length()) {
                int nl = t.lastIndexOf('\n', end);
                if (nl > start + MAX_CHARS / 2) {
                    end = nl;
                }
            }
            String piece = t.substring(start, end).strip();
            if (!piece.isBlank()) {
                chunks.add(piece);
            }
            if (end >= t.length()) {
                break;
            }
            start = Math.max(end - OVERLAP, start + 1);
        }
        return chunks;
    }
}
