package com.wjs.rag.infrastructure.ingest;

import com.wjs.rag.application.ingest.TextExtractor;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Component;

/**
 * PDF（PDFBox）、Word docx（POI）、纯文本的简单提取；其他类型抛出说明。
 */
@Component
public class DefaultTextExtractor implements TextExtractor {

    @Override
    public String extract(String contentType, String filename, byte[] bytes) throws Exception {
        String ct = contentType != null ? contentType.toLowerCase() : "";
        String fn = filename != null ? filename.toLowerCase() : "";
        if (ct.contains("pdf") || fn.endsWith(".pdf")) {
            return extractPdf(bytes);
        }
        if (ct.contains("wordprocessingml") || fn.endsWith(".docx")) {
            return extractDocx(bytes);
        }
        if (ct.startsWith("text/") || fn.endsWith(".txt") || fn.endsWith(".md")) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        throw new IllegalArgumentException("暂不支持的文件类型: " + contentType + " / " + filename);
    }

    private String extractPdf(byte[] bytes) throws IOException {
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            return stripper.getText(doc);
        }
    }

    private String extractDocx(byte[] bytes) throws IOException {
        try (ByteArrayInputStream in = new ByteArrayInputStream(bytes);
                XWPFDocument doc = new XWPFDocument(in)) {
            StringBuilder sb = new StringBuilder();
            for (XWPFParagraph p : doc.getParagraphs()) {
                sb.append(p.getText()).append('\n');
            }
            return sb.toString();
        }
    }
}
