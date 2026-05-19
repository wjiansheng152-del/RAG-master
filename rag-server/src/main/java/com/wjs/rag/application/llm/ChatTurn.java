package com.wjs.rag.application.llm;

/**
 * 多轮对话中的一轮（用于组装 Chat Completions 的 messages）。
 *
 * @param role 小写：{@code user} 或 {@code assistant}
 * @param content 文本内容
 */
public record ChatTurn(String role, String content) {}
