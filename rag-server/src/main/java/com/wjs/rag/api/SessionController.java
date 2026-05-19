package com.wjs.rag.api;

import com.wjs.rag.api.dto.ApiResponse;
import com.wjs.rag.application.chat.ChatSessionApplicationService;
import com.wjs.rag.application.chat.ChatSessionApplicationService.SendMessageResult;
import com.wjs.rag.application.chat.ChatSessionApplicationService.SessionDetail;
import com.wjs.rag.application.chat.ChatSessionApplicationService.SessionSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 多轮对话会话：创建、列表、历史消息、在绑定文档范围内 RAG 问答。
 */
@RestController
@RequestMapping("/api/v1/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final ChatSessionApplicationService chatSessionApplicationService;

    @PostMapping
    public ApiResponse<SessionDetail> create(@Valid @RequestBody CreateSessionRequest req) {
        return ApiResponse.ok(chatSessionApplicationService.createSession(req.getTitle(), req.getDocIds()));
    }

    @GetMapping
    public ApiResponse<List<SessionSummary>> list() {
        return ApiResponse.ok(chatSessionApplicationService.listSessions());
    }

    @GetMapping("/{sessionId}")
    public ApiResponse<SessionDetail> get(@PathVariable String sessionId) {
        return ApiResponse.ok(chatSessionApplicationService.getSession(sessionId));
    }

    @PostMapping("/{sessionId}/messages")
    public ApiResponse<SendMessageResult> sendMessage(
            @PathVariable String sessionId, @Valid @RequestBody SendMessageRequest req) {
        return ApiResponse.ok(chatSessionApplicationService.sendMessage(sessionId, req.getContent()));
    }

    /**
     * 流式发送消息：SSE 事件 {@code delta}（增量文本）与 {@code done}（完整 user/assistant 消息）。
     */
    @PostMapping(value = "/{sessionId}/messages/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sendMessageStream(
            @PathVariable String sessionId, @Valid @RequestBody SendMessageRequest req) {
        SseEmitter emitter = new SseEmitter(300_000L);
        chatSessionApplicationService.sendMessageStream(sessionId, req.getContent(), emitter);
        return emitter;
    }

    /** 删除会话及其消息、文档绑定（级联）。 */
    @DeleteMapping("/{sessionId}")
    public ApiResponse<Void> delete(@PathVariable String sessionId) {
        chatSessionApplicationService.deleteSession(sessionId);
        return ApiResponse.ok(null);
    }

    /** 重命名会话标题。 */
    @PatchMapping("/{sessionId}")
    public ApiResponse<SessionSummary> rename(
            @PathVariable String sessionId, @Valid @RequestBody RenameSessionRequest req) {
        return ApiResponse.ok(chatSessionApplicationService.renameSession(sessionId, req.getTitle()));
    }

    /** 更新会话绑定的知识库文档（全量替换）。 */
    @PatchMapping("/{sessionId}/documents")
    public ApiResponse<SessionDetail> updateDocuments(
            @PathVariable String sessionId, @Valid @RequestBody UpdateSessionDocumentsRequest req) {
        return ApiResponse.ok(chatSessionApplicationService.updateSessionDocuments(sessionId, req.getDocIds()));
    }

    @Data
    public static class CreateSessionRequest {
        /** 可选标题 */
        private String title;

        @NotEmpty(message = "docIds 不能为空")
        private List<String> docIds;
    }

    @Data
    public static class SendMessageRequest {
        @NotBlank
        private String content;
    }

    @Data
    public static class RenameSessionRequest {
        @NotBlank
        private String title;
    }

    @Data
    public static class UpdateSessionDocumentsRequest {
        @NotEmpty(message = "docIds 不能为空")
        private List<String> docIds;
    }
}
