package com.wjs.rag.api;

import com.wjs.rag.api.dto.ApiResponse;
import com.wjs.rag.application.llm.LlmClient;
import com.wjs.rag.application.rag.RagQueryService;
import com.wjs.rag.application.rag.RagQueryService.ChatResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 问答：RAG 检索链路 {@code /query}；直连大模型网关（如 DeepSeek）联调 {@code /direct}。
 */
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {

    private final RagQueryService ragQueryService;
    private final LlmClient llmClient;

    @PostMapping("/query")
    public ApiResponse<ChatResult> query(@Valid @RequestBody ChatQueryRequest req) {
        return ApiResponse.ok(ragQueryService.query(req.getQuestion()));
    }

    /**
     * 不经向量/全文检索，直接调用已配置的 Chat Completions 网关（需 {@code app.rag.llm.provider=openai-compatible}
     * 且密钥有效，例如 DeepSeek）。仍须携带 JWT。
     */
    @PostMapping("/direct")
    public ApiResponse<DirectChatResponse> direct(@Valid @RequestBody DirectChatRequest req) {
        String reply = llmClient.completeDirect(req.getMessage());
        return ApiResponse.ok(new DirectChatResponse(reply));
    }

    @Data
    public static class ChatQueryRequest {
        @NotBlank
        private String question;
    }

    /** 直连对话请求体 */
    @Data
    public static class DirectChatRequest {
        /** 发给大模型的用户原文 */
        @NotBlank
        private String message;
    }

    /** 直连对话响应体 */
    public record DirectChatResponse(String reply) {}
}

