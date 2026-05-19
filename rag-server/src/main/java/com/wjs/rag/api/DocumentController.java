package com.wjs.rag.api;

import com.wjs.rag.api.dto.ApiResponse;
import com.wjs.rag.application.document.DocumentApplicationService;
import com.wjs.rag.application.document.DocumentDeleteImpact;
import com.wjs.rag.application.document.DocumentDeleteResult;
import com.wjs.rag.application.document.DocumentUploadResult;
import com.wjs.rag.domain.model.DocumentEntity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文档上传、列表与删除（本租户）。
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

    /**
     * 覆盖更新文档内容：版本 +1 并重新索引；引用该文档的会话将自动使用新版本。
     */
    @PutMapping(value = "/{documentId}/content", consumes = "multipart/form-data")
    public ApiResponse<DocumentUploadResult> replaceContent(
            @PathVariable String documentId, @RequestParam("file") MultipartFile file) throws Exception {
        return ApiResponse.ok(documentApplicationService.replaceContent(documentId, file));
    }

    @GetMapping
    public ApiResponse<List<DocumentSummary>> list() {
        List<DocumentEntity> docs = documentApplicationService.listMine();
        return ApiResponse.ok(docs.stream().map(DocumentSummary::from).toList());
    }

    /** 删除前预览：返回各文档被哪些会话引用。 */
    @PostMapping("/delete-preview")
    public ApiResponse<List<DocumentDeleteImpact>> deletePreview(@Valid @RequestBody DeleteDocumentsRequest req) {
        return ApiResponse.ok(documentApplicationService.previewDelete(req.getDocIds()));
    }

    /** 删除单个文档（永久清除对象存储与向量块）。 */
    @DeleteMapping("/{documentId}")
    public ApiResponse<DocumentDeleteResult> deleteOne(@PathVariable String documentId) {
        return ApiResponse.ok(documentApplicationService.deleteDocuments(List.of(documentId)));
    }

    /** 批量删除文档。 */
    @PostMapping("/batch-delete")
    public ApiResponse<DocumentDeleteResult> batchDelete(@Valid @RequestBody DeleteDocumentsRequest req) {
        return ApiResponse.ok(documentApplicationService.deleteDocuments(req.getDocIds()));
    }

    @Data
    public static class DeleteDocumentsRequest {
        @NotEmpty(message = "docIds 不能为空")
        private List<String> docIds;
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
