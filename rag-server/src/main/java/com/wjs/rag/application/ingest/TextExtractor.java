package com.wjs.rag.application.ingest;

/**
 * 从二进制流提取纯文本（PDF / Office / 纯文本）。
 */
public interface TextExtractor {

    /**
     * @param contentType MIME，如 application/pdf
     * @param filename    原始文件名，用于推断类型
     */
    String extract(String contentType, String filename, byte[] bytes) throws Exception;
}
