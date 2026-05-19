package com.wjs.rag.application.document;

import java.util.List;

/** 批量/单个文档删除结果。 */
public record DocumentDeleteResult(List<String> deletedIds, List<String> skippedIds) {}
