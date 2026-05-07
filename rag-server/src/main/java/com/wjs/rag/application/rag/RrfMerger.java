package com.wjs.rag.application.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * RRF（倒数排名融合），k 默认 60（与架构冻结推荐一致）。
 */
public final class RrfMerger {

    private static final int K = 60;

    private RrfMerger() {}

    /**
     * 将两路有序结果融合为按 RRF 分数降序的列表，取 topN。
     */
    public static List<SearchHitRow> merge(List<SearchHitRow> vectorLeg, List<SearchHitRow> ftsLeg, int topN) {
        Map<UUID, Double> score = new HashMap<>();
        Map<UUID, SearchHitRow> ref = new HashMap<>();

        for (SearchHitRow row : vectorLeg) {
            double s = 1.0 / (K + row.rank());
            score.merge(row.id(), s, Double::sum);
            ref.putIfAbsent(row.id(), row);
        }
        for (SearchHitRow row : ftsLeg) {
            double s = 1.0 / (K + row.rank());
            score.merge(row.id(), s, Double::sum);
            ref.putIfAbsent(row.id(), row);
        }

        List<UUID> ids = new ArrayList<>(score.keySet());
        ids.sort(Comparator.comparingDouble((UUID id) -> score.get(id)).reversed());

        List<SearchHitRow> out = new ArrayList<>();
        for (int i = 0; i < Math.min(topN, ids.size()); i++) {
            UUID id = ids.get(i);
            SearchHitRow base = ref.get(id);
            out.add(new SearchHitRow(base.id(), base.content(), base.metadata(), i + 1));
        }
        return out;
    }
}
