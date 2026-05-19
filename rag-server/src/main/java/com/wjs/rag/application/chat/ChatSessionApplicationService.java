package com.wjs.rag.application.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wjs.rag.application.document.DocumentApplicationService;
import com.wjs.rag.application.llm.ChatTurn;
import com.wjs.rag.application.rag.RagQueryService;
import com.wjs.rag.application.rag.RagQueryService.ChatResult;
import com.wjs.rag.application.rag.RagQueryService.CitationDto;
import com.wjs.rag.application.rag.RagQueryService.RetrievalResult;
import com.wjs.rag.domain.model.AppUserEntity;
import com.wjs.rag.domain.model.ChatMessageEntity;
import com.wjs.rag.domain.model.ChatMessageRole;
import com.wjs.rag.domain.model.ChatSessionDocumentEntity;
import com.wjs.rag.domain.model.ChatSessionEntity;
import com.wjs.rag.domain.model.DocumentEntity;
import com.wjs.rag.domain.model.DocumentStatus;
import com.wjs.rag.domain.model.TenantEntity;
import com.wjs.rag.domain.security.AppPrincipal;
import com.wjs.rag.infrastructure.persistence.AppUserRepository;
import com.wjs.rag.infrastructure.persistence.ChatMessageRepository;
import com.wjs.rag.infrastructure.persistence.ChatSessionDocumentRepository;
import com.wjs.rag.infrastructure.persistence.ChatSessionRepository;
import com.wjs.rag.infrastructure.persistence.DocumentRepository;
import com.wjs.rag.infrastructure.persistence.TenantRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 对话会话：创建、绑定文档、多轮消息与 RAG 问答。
 */
@Slf4j
@Service
public class ChatSessionApplicationService {

    private static final int MAX_HISTORY_TURNS = 20;

    private final ChatSessionRepository chatSessionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatSessionDocumentRepository chatSessionDocumentRepository;
    private final DocumentRepository documentRepository;
    private final TenantRepository tenantRepository;
    private final AppUserRepository appUserRepository;
    private final RagQueryService ragQueryService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public ChatSessionApplicationService(
            ChatSessionRepository chatSessionRepository,
            ChatMessageRepository chatMessageRepository,
            ChatSessionDocumentRepository chatSessionDocumentRepository,
            DocumentRepository documentRepository,
            TenantRepository tenantRepository,
            AppUserRepository appUserRepository,
            RagQueryService ragQueryService,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager) {
        this.chatSessionRepository = chatSessionRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.chatSessionDocumentRepository = chatSessionDocumentRepository;
        this.documentRepository = documentRepository;
        this.tenantRepository = tenantRepository;
        this.appUserRepository = appUserRepository;
        this.ragQueryService = ragQueryService;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Transactional
    public SessionDetail createSession(String title, List<String> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一篇已索引的文档");
        }
        AppPrincipal p = principal();
        TenantEntity tenant = tenantRepository.findById(p.getTenantId()).orElseThrow();
        AppUserEntity user = appUserRepository.getReferenceById(p.getUserId());

        ChatSessionEntity session = new ChatSessionEntity();
        session.setId(ChatSessionEntity.newId());
        session.setTenant(tenant);
        session.setUser(user);
        session.setTitle(title != null && !title.isBlank() ? title.trim() : "新对话");
        chatSessionRepository.save(session);

        List<BoundDocDto> bound = new ArrayList<>();
        for (String docId : docIds) {
            DocumentEntity doc = documentRepository
                    .findById(docId)
                    .orElseThrow(() -> new IllegalArgumentException("文档不存在: " + docId));
            if (!doc.getTenant().getId().equals(p.getTenantId())) {
                throw new IllegalArgumentException("无权使用该文档: " + docId);
            }
            if (!DocumentApplicationService.isAvailableForRag(doc)) {
                if (doc.getStatus() == DocumentStatus.DELETED) {
                    throw new IllegalArgumentException("文档已删除，无法绑定: " + doc.getFilename());
                }
                throw new IllegalArgumentException("文档尚未索引完成: " + doc.getFilename());
            }
            ChatSessionDocumentEntity link = new ChatSessionDocumentEntity();
            link.setSessionId(session.getId());
            link.setDocId(doc.getId());
            link.setDocVersion(doc.getDocVersion());
            chatSessionDocumentRepository.save(link);
            bound.add(new BoundDocDto(doc.getId(), doc.getFilename(), doc.getDocVersion(), true));
        }
        return toDetail(session, bound, List.of());
    }

    @Transactional
    public void deleteSession(String sessionId) {
        ChatSessionEntity session = loadOwnedSession(sessionId);
        chatSessionRepository.delete(session);
    }

    /**
     * 更新会话绑定的知识库文档（全量替换）；下次问答将仅在新选文档范围内检索。
     */
    @Transactional
    public SessionDetail updateSessionDocuments(String sessionId, List<String> docIds) {
        if (docIds == null || docIds.isEmpty()) {
            throw new IllegalArgumentException("请至少选择一篇已索引的文档");
        }
        ChatSessionEntity session = loadOwnedSession(sessionId);
        AppPrincipal p = principal();

        chatSessionDocumentRepository.deleteBySessionId(sessionId);

        List<BoundDocDto> bound = new ArrayList<>();
        for (String docId : docIds.stream().distinct().toList()) {
            DocumentEntity doc = documentRepository
                    .findById(docId)
                    .orElseThrow(() -> new IllegalArgumentException("文档不存在: " + docId));
            if (!doc.getTenant().getId().equals(p.getTenantId())) {
                throw new IllegalArgumentException("无权使用该文档: " + docId);
            }
            if (!DocumentApplicationService.isAvailableForRag(doc)) {
                if (doc.getStatus() == DocumentStatus.DELETED) {
                    throw new IllegalArgumentException("文档已删除，无法绑定: " + doc.getFilename());
                }
                throw new IllegalArgumentException("文档尚未索引完成: " + doc.getFilename());
            }
            ChatSessionDocumentEntity link = new ChatSessionDocumentEntity();
            link.setSessionId(session.getId());
            link.setDocId(doc.getId());
            link.setDocVersion(doc.getDocVersion());
            chatSessionDocumentRepository.save(link);
            bound.add(new BoundDocDto(doc.getId(), doc.getFilename(), doc.getDocVersion(), true));
        }

        session.setUpdatedAt(Instant.now());
        chatSessionRepository.save(session);

        List<MessageDto> messages = loadMessages(sessionId);
        return toDetail(session, bound, messages);
    }

    /**
     * 重命名会话标题。
     */
    @Transactional
    public SessionSummary renameSession(String sessionId, String title) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("标题不能为空");
        }
        ChatSessionEntity session = loadOwnedSession(sessionId);
        session.setTitle(title.trim());
        session.setUpdatedAt(Instant.now());
        chatSessionRepository.save(session);
        return new SessionSummary(session.getId(), session.getTitle(), session.getUpdatedAt());
    }

    @Transactional(readOnly = true)
    public List<SessionSummary> listSessions() {
        AppPrincipal p = principal();
        return chatSessionRepository.findByTenant_IdAndUser_IdOrderByUpdatedAtDesc(p.getTenantId(), p.getUserId()).stream()
                .map(s -> new SessionSummary(s.getId(), s.getTitle(), s.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public SessionDetail getSession(String sessionId) {
        ChatSessionEntity session = loadOwnedSession(sessionId);
        List<BoundDocDto> docs = loadBoundDocs(sessionId);
        List<MessageDto> messages = loadMessages(sessionId);
        return toDetail(session, docs, messages);
    }

    @Transactional
    public SendMessageResult sendMessage(String sessionId, String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("消息不能为空");
        }
        ChatSessionEntity session = loadOwnedSession(sessionId);
        List<ChatTurn> history = loadHistoryTurns(sessionId);

        ChatMessageEntity userMsg = new ChatMessageEntity();
        userMsg.setId(ChatMessageEntity.newId());
        userMsg.setSession(session);
        userMsg.setRole(ChatMessageRole.USER);
        userMsg.setContent(content.trim());
        chatMessageRepository.save(userMsg);

        String unavailableAnswer = buildUnavailableDocsAnswer(sessionId);
        ChatResult rag;
        if (unavailableAnswer != null) {
            rag = new ChatResult(unavailableAnswer, List.of());
        } else {
            List<UUID> docUuids = loadAvailableDocUuids(sessionId);
            rag = ragQueryService.query(content.trim(), docUuids, history);
        }

        ChatMessageEntity assistantMsg = new ChatMessageEntity();
        assistantMsg.setId(ChatMessageEntity.newId());
        assistantMsg.setSession(session);
        assistantMsg.setRole(ChatMessageRole.ASSISTANT);
        assistantMsg.setContent(rag.answer());
        assistantMsg.setCitationsJson(writeCitations(rag.citations()));
        chatMessageRepository.save(assistantMsg);

        session.setUpdatedAt(Instant.now());
        if ("新对话".equals(session.getTitle())) {
            session.setTitle(truncateTitle(content));
        }
        chatSessionRepository.save(session);

        return new SendMessageResult(
                toMessageDto(userMsg, null),
                toMessageDto(assistantMsg, rag.citations()));
    }

    /**
     * 流式发送消息：先持久化用户消息并完成检索，再 SSE 推送增量，最后保存助手消息。
     */
    public void sendMessageStream(String sessionId, String content, SseEmitter emitter) {
        SecurityContext securityContext = SecurityContextHolder.getContext();
        Thread worker =
                new Thread(
                        () -> {
                            SecurityContextHolder.setContext(securityContext);
                            try {
                                doSendMessageStream(sessionId, content, emitter);
                            } catch (Exception ex) {
                                log.warn("流式会话消息失败 sessionId={}", sessionId, ex);
                                emitter.completeWithError(ex);
                            }
                        },
                        "chat-stream-" + sessionId);
        worker.setDaemon(true);
        worker.start();
    }

    private void doSendMessageStream(String sessionId, String content, SseEmitter emitter) throws IOException {
        StreamPrepare prep =
                transactionTemplate.execute(status -> prepareStreamMessage(sessionId, content));
        StringBuilder fullAnswer = new StringBuilder();
        if (prep.unavailableAnswer() != null) {
            fullAnswer.append(prep.unavailableAnswer());
            emitter.send(SseEmitter.event().name("delta").data(prep.unavailableAnswer()));
        } else {
            Consumer<String> onDelta =
                    piece -> {
                        fullAnswer.append(piece);
                        try {
                            emitter.send(SseEmitter.event().name("delta").data(piece));
                        } catch (IOException e) {
                            throw new IllegalStateException("推送 SSE 增量失败", e);
                        }
                    };
            ragQueryService.streamGenerate(content.trim(), prep.retrieval(), prep.history(), onDelta);
        }
        SendMessageResult done =
                transactionTemplate.execute(
                        status -> finalizeStreamMessage(prep, fullAnswer.toString()));
        emitter.send(SseEmitter.event().name("done").data(done));
        emitter.complete();
    }

    /** 保存用户消息并执行检索。 */
    public StreamPrepare prepareStreamMessage(String sessionId, String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("消息不能为空");
        }
        ChatSessionEntity session = loadOwnedSession(sessionId);
        List<ChatTurn> history = loadHistoryTurns(sessionId);

        ChatMessageEntity userMsg = new ChatMessageEntity();
        userMsg.setId(ChatMessageEntity.newId());
        userMsg.setSession(session);
        userMsg.setRole(ChatMessageRole.USER);
        userMsg.setContent(content.trim());
        chatMessageRepository.save(userMsg);

        String unavailableAnswer = buildUnavailableDocsAnswer(sessionId);
        if (unavailableAnswer != null) {
            return new StreamPrepare(session, userMsg, history, null, unavailableAnswer);
        }
        List<UUID> docUuids = loadAvailableDocUuids(sessionId);
        RetrievalResult retrieval = ragQueryService.retrieve(content.trim(), docUuids);
        return new StreamPrepare(session, userMsg, history, retrieval, null);
    }

    /** 保存助手消息并更新会话。 */
    public SendMessageResult finalizeStreamMessage(StreamPrepare prep, String answer) {
        ChatSessionEntity session = prep.session();
        ChatMessageEntity assistantMsg = new ChatMessageEntity();
        assistantMsg.setId(ChatMessageEntity.newId());
        assistantMsg.setSession(session);
        assistantMsg.setRole(ChatMessageRole.ASSISTANT);
        assistantMsg.setContent(answer);
        List<CitationDto> citations =
                prep.retrieval() != null ? prep.retrieval().citations() : List.of();
        assistantMsg.setCitationsJson(writeCitations(citations));
        chatMessageRepository.save(assistantMsg);

        session.setUpdatedAt(Instant.now());
        if ("新对话".equals(session.getTitle())) {
            session.setTitle(truncateTitle(prep.userMessage().getContent()));
        }
        chatSessionRepository.save(session);

        return new SendMessageResult(
                toMessageDto(prep.userMessage(), null),
                toMessageDto(assistantMsg, citations));
    }

    /**
     * 若会话绑定的文档存在已删除或不可用项，返回给用户的提示文案；否则返回 null。
     */
    private String buildUnavailableDocsAnswer(String sessionId) {
        List<String> names = listUnavailableBoundFilenames(sessionId);
        if (names.isEmpty()) {
            return null;
        }
        return "以下知识库文件已不存在或已删除，无法基于其检索回答：" + String.join("、", names);
    }

    private List<String> listUnavailableBoundFilenames(String sessionId) {
        List<String> names = new ArrayList<>();
        for (ChatSessionDocumentEntity link : chatSessionDocumentRepository.findBySessionId(sessionId)) {
            DocumentEntity doc = documentRepository.findById(link.getDocId()).orElse(null);
            if (!DocumentApplicationService.isAvailableForRag(doc)) {
                String name = doc != null ? doc.getFilename() : link.getDocId();
                names.add(name);
            }
        }
        return names;
    }

    /** 仅返回仍可用于检索的文档 UUID。 */
    private List<UUID> loadAvailableDocUuids(String sessionId) {
        List<UUID> ids = new ArrayList<>();
        for (ChatSessionDocumentEntity link : chatSessionDocumentRepository.findBySessionId(sessionId)) {
            DocumentEntity doc = documentRepository.findById(link.getDocId()).orElse(null);
            if (DocumentApplicationService.isAvailableForRag(doc)) {
                ids.add(UUID.fromString(link.getDocId()));
            }
        }
        return ids;
    }

    private ChatSessionEntity loadOwnedSession(String sessionId) {
        AppPrincipal p = principal();
        ChatSessionEntity session = chatSessionRepository
                .findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在"));
        if (!session.getTenant().getId().equals(p.getTenantId())
                || !session.getUser().getId().equals(p.getUserId())) {
            throw new IllegalArgumentException("无权访问该会话");
        }
        return session;
    }

    private List<BoundDocDto> loadBoundDocs(String sessionId) {
        return chatSessionDocumentRepository.findBySessionId(sessionId).stream()
                .map(link -> {
                    DocumentEntity doc = documentRepository
                            .findById(link.getDocId())
                            .orElse(null);
                    String name = doc != null ? doc.getFilename() : link.getDocId();
                    boolean available = DocumentApplicationService.isAvailableForRag(doc);
                    return new BoundDocDto(link.getDocId(), name, link.getDocVersion(), available);
                })
                .toList();
    }

    private List<MessageDto> loadMessages(String sessionId) {
        return chatMessageRepository.findBySession_IdOrderByCreatedAtAsc(sessionId).stream()
                .map(m -> {
                    List<CitationDto> citations = readCitations(m.getCitationsJson());
                    return toMessageDto(m, citations);
                })
                .toList();
    }

    /** 取最近若干条消息转为 LLM 历史（不含本轮尚未保存的 user 消息）。 */
    private List<ChatTurn> loadHistoryTurns(String sessionId) {
        List<ChatMessageEntity> recent =
                new ArrayList<>(chatMessageRepository.findTop20BySession_IdOrderByCreatedAtDesc(sessionId));
        if (recent.isEmpty()) {
            return List.of();
        }
        recent.sort(Comparator.comparing(ChatMessageEntity::getCreatedAt));
        int from = Math.max(0, recent.size() - MAX_HISTORY_TURNS);
        List<ChatMessageEntity> slice = recent.subList(from, recent.size());
        List<ChatTurn> turns = new ArrayList<>();
        for (ChatMessageEntity m : slice) {
            String role = m.getRole() == ChatMessageRole.ASSISTANT ? "assistant" : "user";
            turns.add(new ChatTurn(role, m.getContent()));
        }
        return turns;
    }

    private String writeCitations(List<CitationDto> citations) {
        if (citations == null || citations.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(citations);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化 citations 失败", e);
        }
    }

    private List<CitationDto> readCitations(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            return Collections.emptyList();
        }
    }

    private static String truncateTitle(String content) {
        String t = content.replace("\n", " ").trim();
        return t.length() <= 30 ? t : t.substring(0, 30) + "…";
    }

    private static SessionDetail toDetail(
            ChatSessionEntity session, List<BoundDocDto> docs, List<MessageDto> messages) {
        return new SessionDetail(
                session.getId(),
                session.getTitle(),
                session.getCreatedAt(),
                session.getUpdatedAt(),
                docs,
                messages);
    }

    private static MessageDto toMessageDto(ChatMessageEntity m, List<CitationDto> citations) {
        return new MessageDto(
                m.getId(),
                m.getRole().name(),
                m.getContent(),
                citations != null ? citations : List.of(),
                m.getCreatedAt());
    }

    private AppPrincipal principal() {
        Object auth = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (auth instanceof AppPrincipal ap) {
            return ap;
        }
        throw new IllegalStateException("未登录");
    }

    public record SessionSummary(String id, String title, Instant updatedAt) {}

    public record BoundDocDto(String docId, String filename, int docVersion, boolean available) {}

    public record MessageDto(
            String id, String role, String content, List<CitationDto> citations, Instant createdAt) {}

    public record SessionDetail(
            String id,
            String title,
            Instant createdAt,
            Instant updatedAt,
            List<BoundDocDto> documents,
            List<MessageDto> messages) {}

    public record SendMessageResult(MessageDto userMessage, MessageDto assistantMessage) {}

    /** 流式问答准备阶段：已落库的用户消息与检索结果。 */
    public record StreamPrepare(
            ChatSessionEntity session,
            ChatMessageEntity userMessage,
            List<ChatTurn> history,
            RetrievalResult retrieval,
            String unavailableAnswer) {}
}
