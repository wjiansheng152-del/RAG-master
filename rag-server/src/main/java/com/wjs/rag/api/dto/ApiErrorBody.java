package com.wjs.rag.api.dto;

/**
 * 统一错误体：code + message + traceId（与架构冻结一致）；使用 record 避免依赖 Lombok 生成器。
 */
public record ApiErrorBody(boolean success, String code, String message, String traceId, Object details) {

    public static ApiErrorBody fail(String code, String message, String traceId) {
        return new ApiErrorBody(false, code, message, traceId, null);
    }
}
