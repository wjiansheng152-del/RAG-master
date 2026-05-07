package com.wjs.rag.api;

import com.wjs.rag.api.dto.ApiResponse;
import com.wjs.rag.application.document.DocumentApplicationService;
import com.wjs.rag.application.document.DocumentUploadResult;
import com.wjs.rag.domain.model.DocumentEntity;
import java.util.List;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文档上传与列表（本租户）。
 */
@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentApplicationService documentApplicationService;

    @PostMapping(consumes = "multipart/form-data")
    public ApiResponse<DocumentUploadResult> upload(
            @RequestParam("file") MultipartFile file, @RequestParam(value = "dept", required = false) String dept)
            throws Exception {
        return ApiResponse.ok(documentApplicationService.upload(file, dept));
    }

    @GetMapping
    public ApiResponse<List<DocumentSummary>> list() {
        List<DocumentEntity> docs = documentApplicationService.listMine();
        return ApiResponse.ok(docs.stream().map(DocumentSummary::from).toList());
    }

    @Data
    public static class DocumentSummary {
        private String id;
        private String filename;
        private String status;
        private String dept;
        private int docVersion;

        static DocumentSummary from(DocumentEntity d) {
            DocumentSummary s = new DocumentSummary();
            s.setId(d.getId());
            s.setFilename(d.getFilename());
            s.setStatus(d.getStatus().name());
            s.setDept(d.getDept());
            s.setDocVersion(d.getDocVersion());
            return s;
        }
    }
}
