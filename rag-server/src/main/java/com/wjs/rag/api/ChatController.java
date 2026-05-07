package com.wjs.rag.api;

import com.wjs.rag.api.dto.ApiResponse;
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
 * 问答：混合检索 + Mock LLM + citations。
 */
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {

    private final RagQueryService ragQueryService;

    @PostMapping("/query")
    public ApiResponse<ChatResult> query(@Valid @RequestBody ChatQueryRequest req) {
        return ApiResponse.ok(ragQueryService.query(req.getQuestion()));
    }

    @Data
    public static class ChatQueryRequest {
        @NotBlank
        private String question;
    }
}
