# rag-server API

> 产品：**rag-knowledge-base**（通用 RAG 知识库问答系统）  
> 版本前缀：`/api/v1/`  
> 实现类：`com.wjs.rag.api.*Controller`  
> 最后与代码对齐：2026-05-19

---

## 1. 通用约定

### 1.1 Base URL

| 环境 | Base URL |
|------|----------|
| 本地运行 | `http://localhost:8080` |
| Docker Compose | `http://localhost:18080` |

下文示例以 **Docker `18080`** 为主；本地运行时请将主机端口改为 **8080**。

### 1.2 鉴权

- 除 **登录**、**Actuator 健康/信息** 外，所有 `/api/v1/**` 接口均需 JWT。
- Header：`Authorization: Bearer <accessToken>`
- Token 由 `POST /api/v1/auth/login` 返回；默认有效期 **60 分钟**（`app.jwt.access-minutes`）。
- JWT 载荷含 `tid`（租户）、`uid`（用户）、`dept`（部门），检索时用于 `tenant_id` 与 ABAC 过滤。

### 1.3 链路追踪

- 请求可携带：`X-Trace-Id: <自定义或留空由服务端生成>`
- 响应头回写同名 `X-Trace-Id`；错误 JSON 中的 `traceId` 与之对应。

### 1.4 成功响应包装

HTTP **200** 时，业务接口统一为：

```json
{
  "success": true,
  "data": { }
}
```

`data` 结构因接口而异（见各端点说明）。

### 1.5 错误响应

HTTP 状态码按语义返回（401 / 403 / 400 / 500 等），Body 为：

```json
{
  "success": false,
  "code": "AUTH_BAD_CREDENTIALS",
  "message": "用户或密码错误",
  "traceId": "a1b2c3d4e5f6",
  "details": null
}
```

| `code` | 典型 HTTP | 说明 |
|--------|-----------|------|
| `AUTH_BAD_CREDENTIALS` | 401 | 租户不存在或用户名/密码错误 |
| `UNAUTHORIZED` | 401 | 未登录、Token 无效或过期 |
| `FORBIDDEN` | 403 | 无权限 |
| `VALIDATION_ERROR` | 400 | 参数校验失败（如 `@NotBlank`） |
| `BAD_REQUEST` | 400 | 业务参数非法（如不支持的文件类型） |
| `INTERNAL_ERROR` | 500 | 未捕获异常 |

### 1.6 CORS

开发环境允许任意 Origin（`allowedOriginPattern: *`），便于 `rag-web`（`localhost:5173`）调用。

### 1.7 上传限制

`spring.servlet.multipart`：

| 项 | 值 |
|----|-----|
| 单文件最大 | 20MB |
| 单次请求最大 | 25MB |

当前解析支持：**pdf**、**docx**、**txt**、**md**（见 `DefaultTextExtractor`）。

---

## 2. 认证

### POST 登录

- **说明**：校验租户与用户密码，签发 JWT；前端与其它接口取 token 的入口。
- **URL**：`http://localhost:18080/api/v1/auth/login`
- **鉴权**：不需要
- **请求体**（`application/json`）：

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `tenantCode` | string | 否 | 租户编码，空则视为 `default` |
| `username` | string | 是 | 用户名 |
| `password` | string | 是 | 密码 |

```json
{
  "tenantCode": "default",
  "username": "demo",
  "password": "demo123"
}
```

- **成功响应**（200）：

```json
{
  "success": true,
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9..."
  }
}
```

- **失败示例**（401）：`code` 为 `AUTH_BAD_CREDENTIALS`。

- **测试（curl）**：

```bash
curl -s -X POST "http://localhost:18080/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d "{\"tenantCode\":\"default\",\"username\":\"demo\",\"password\":\"demo123\"}"
```

- **测试（PowerShell）**：

```powershell
$body = @{ tenantCode = "default"; username = "demo"; password = "demo123" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "http://localhost:18080/api/v1/auth/login" `
  -ContentType "application/json" -Body $body
```

将返回对象中的 `data.accessToken` 保存为后续 `$token` 使用。

---

## 3. 文档

数据范围：**当前 JWT 所属租户**；列表按创建时间倒序。

### 文档状态 `status`

| 值 | 含义 |
|----|------|
| `PENDING` | 已上传，等待消费 MQ |
| `INDEXING` | 正在解析、分块、向量化 |
| `INDEXED` | 已写入 PostgreSQL，可参与检索 |
| `FAILED` | 入库失败 |

### POST 上传文档

- **说明**：文件写入 MinIO，元数据写入 MySQL，并投递 RabbitMQ 异步索引；返回时通常为 `PENDING`。
- **URL**：`http://localhost:18080/api/v1/documents`
- **鉴权**：需要 Bearer JWT
- **请求**（`multipart/form-data`）：

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `file` | file | 是 | 文档文件 |
| `dept` | string | 否 | 文档部门标签，写入 metadata；默认 `ALL` |

- **成功响应**（200）：

```json
{
  "success": true,
  "data": {
    "documentId": "550e8400-e29b-41d4-a716-446655440000",
    "status": "PENDING"
  }
}
```

- **测试（curl）**：

```bash
TOKEN="<accessToken>"
curl -s -X POST "http://localhost:18080/api/v1/documents" \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@./sample.pdf" \
  -F "dept=HR"
```

- **测试（PowerShell）**：

```powershell
$token = "<accessToken>"
$headers = @{ Authorization = "Bearer $token" }
$form = @{
  file = Get-Item -Path ".\sample.pdf"
  dept = "HR"
}
Invoke-RestMethod -Method Post -Uri "http://localhost:18080/api/v1/documents" `
  -Headers $headers -Form $form
```

### GET 文档列表

- **说明**：查询本租户全部文档及索引状态（供前端列表与轮询）。
- **URL**：`http://localhost:18080/api/v1/documents`
- **鉴权**：需要 Bearer JWT
- **请求**：无 Query / Body

- **成功响应**（200）：

```json
{
  "success": true,
  "data": [
    {
      "id": "550e8400-e29b-41d4-a716-446655440000",
      "filename": "员工手册.pdf",
      "status": "INDEXED",
      "dept": "HR",
      "docVersion": 1
    }
  ]
}
```

- **测试（curl）**：

```bash
curl -s "http://localhost:18080/api/v1/documents" \
  -H "Authorization: Bearer $TOKEN"
```

- **说明**：已删除（`status=DELETED`）的文档不会出现在列表中；元数据仍保留供历史会话提示。

### POST 删除前预览

- **URL**：`http://localhost:18080/api/v1/documents/delete-preview`
- **请求体**：`{ "docIds": ["uuid-1", "uuid-2"] }`
- **响应**：各文档的 `referencedBySessions`（`sessionId`、`sessionTitle`），供前端确认弹窗展示。

### DELETE 删除单个文档

- **URL**：`http://localhost:18080/api/v1/documents/{documentId}`
- **说明**：永久删除 MinIO 对象与 PostgreSQL `rag_chunk`；MySQL 文档行标记为 `DELETED`；**不**删除 `chat_session_document` 绑定，以便对话页提示「文件已删除」。

### POST 批量删除文档

- **URL**：`http://localhost:18080/api/v1/documents/batch-delete`
- **请求体**：`{ "docIds": ["uuid-1"] }`
- **响应**：`deletedIds`、`skippedIds`

### PUT 覆盖更新文档（重新索引）

- **URL**：`http://localhost:18080/api/v1/documents/{documentId}/content`
- **Content-Type**：`multipart/form-data`，字段 `file`
- **说明**：
  - 上传新文件覆盖原文档，`doc_version` 自增，清除 PostgreSQL 中该文档全部向量块并重新投递 MQ
  - 所有引用该文档的 `chat_session_document` 绑定版本自动同步
  - 引用会话在索引完成（`INDEXED`）后，下次问答将检索新版本内容

```bash
curl -s -X PUT "http://localhost:18080/api/v1/documents/$DOC_ID/content" \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@/path/to/new.pdf"
```

---

## 4. 对话会话（第一期，推荐使用）

多轮对话：会话绑定若干 **已索引** 文档，问答仅在这些文档的 chunk 中检索，并携带最近 20 条历史消息作为模型记忆。

### POST 创建会话

- **URL**：`http://localhost:18080/api/v1/sessions`
- **鉴权**：需要 Bearer JWT
- **请求体**：

```json
{
  "title": "可选标题",
  "docIds": ["550e8400-e29b-41d4-a716-446655440000"]
}
```

- **说明**：`docIds` 中文档须为当前租户下且 `status=INDEXED`。

### GET 会话列表

- **URL**：`http://localhost:18080/api/v1/sessions`
- **鉴权**：需要 Bearer JWT

### GET 会话详情（含历史消息）

- **URL**：`http://localhost:18080/api/v1/sessions/{sessionId}`
- **鉴权**：需要 Bearer JWT

### DELETE 删除会话

- **URL**：`http://localhost:18080/api/v1/sessions/{sessionId}`
- **说明**：级联删除消息与文档绑定。

### PATCH 重命名会话

- **URL**：`http://localhost:18080/api/v1/sessions/{sessionId}`
- **请求体**：`{ "title": "新标题" }`
- **响应**：`data` 为更新后的会话摘要（`id`、`title`、`updatedAt`）。

### PATCH 更新会话绑定文档

- **URL**：`http://localhost:18080/api/v1/sessions/{sessionId}/documents`
- **请求体**：`{ "docIds": ["uuid-1", "uuid-2"] }`（全量替换，须为当前租户下 `INDEXED` 文档）
- **响应**：`SessionDetail`（含更新后的 `documents` 列表，每项含 `available`、`docVersion`）
- **说明**：保存后立即生效；下次问答仅在新选文档范围内检索。

### POST 发送消息（RAG + 多轮记忆）

- **URL**：`http://localhost:18080/api/v1/sessions/{sessionId}/messages`
- **请求体**：`{ "content": "你的问题" }`
- **响应**：`data.userMessage` 与 `data.assistantMessage`；助手消息含 `citations`。

```bash
curl -s -X POST "http://localhost:18080/api/v1/sessions/$SESSION_ID/messages" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"content":"文档里主要讲了什么？"}'
```

### POST 流式发送消息（SSE，第三期）

- **URL**：`http://localhost:18080/api/v1/sessions/{sessionId}/messages/stream`
- **Content-Type**：`application/json`
- **Accept**：`text/event-stream`
- **请求体**：`{ "content": "你的问题" }`
- **SSE 事件**：
  - `event: delta` — `data` 为增量文本片段（可能为 JSON 字符串）
  - `event: done` — `data` 为与同步接口相同的 `SendMessageResult`（含 `userMessage`、`assistantMessage`）

```bash
curl -N -X POST "http://localhost:18080/api/v1/sessions/$SESSION_ID/messages/stream" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -H "Accept: text/event-stream" \
  -d '{"content":"文档里主要讲了什么？"}'
```

---

## 5. 问答（单轮兼容）

大模型行为取决于 Spring Profile 与 `app.rag.llm.provider`：

| 配置 | 行为 |
|------|------|
| `provider=mock`（默认） | 返回带 `【Mock】` 前缀的占位文本 |
| `provider=openai-compatible` + `deepseek` profile | 调用 DeepSeek 等 OpenAI 兼容 Chat Completions |

启用 DeepSeek 示例：根目录 `.env` 设置 `SPRING_PROFILES_ACTIVE=docker,deepseek` 与 `DEEPSEEK_API_KEY`。

### POST 知识库问答（RAG）

- **说明**：问题向量化 + 向量/全文混合检索（RRF，Top 10）→ 大模型生成回答，并返回引用列表。
- **URL**：`http://localhost:18080/api/v1/chat/query`
- **鉴权**：需要 Bearer JWT
- **请求体**（`application/json`）：

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `question` | string | 是 | 用户问题 |

```json
{
  "question": "请假需要提前几天申请？"
}
```

- **成功响应**（200）：

```json
{
  "success": true,
  "data": {
    "answer": "根据检索片段，……",
    "citations": [
      {
        "chunkId": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        "docId": "550e8400-e29b-41d4-a716-446655440000",
        "docVersion": 1,
        "title": "员工手册.pdf",
        "pageFrom": null,
        "pageTo": null,
        "sectionPath": "",
        "sourceUri": "员工手册.pdf",
        "excerpt": "请假须提前 3 个工作日……"
      }
    ]
  }
}
```

| `citations[]` 字段 | 说明 |
|--------------------|------|
| `chunkId` | 片段 UUID |
| `docId` | 文档 ID |
| `docVersion` | 文档版本 |
| `title` | 展示标题（v0 多为文件名） |
| `pageFrom` / `pageTo` | PDF 页码（v0 常为 null） |
| `sectionPath` | 章节路径（v0 常为空） |
| `sourceUri` | 来源占位（v0 多为文件名） |
| `excerpt` | 摘录，最长约 200 字 |

- **说明**：无检索命中时，`answer` 可能为「未在知识库中找到…」类提示，`citations` 为空。

- **测试（curl）**：

```bash
curl -s -X POST "http://localhost:18080/api/v1/chat/query" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d "{\"question\":\"请假需要提前几天？\"}"
```

### POST 直连大模型

- **说明**：不经向量/全文检索，单轮调用 Chat Completions（联调 DeepSeek 或验证密钥）。
- **URL**：`http://localhost:18080/api/v1/chat/direct`
- **鉴权**：需要 Bearer JWT
- **请求体**（`application/json`）：

| 字段 | 类型 | 必填 | 说明 |
|------|------|------|------|
| `message` | string | 是 | 发给模型的用户原文 |

```json
{
  "message": "用一句话介绍 Spring Boot"
}
```

- **成功响应**（200）：

```json
{
  "success": true,
  "data": {
    "reply": "Spring Boot 是……"
  }
}
```

- **测试（curl）**：

```bash
curl -s -X POST "http://localhost:18080/api/v1/chat/direct" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d "{\"message\":\"你好，请用中文简短自我介绍\"}"
```

---

## 5. 运维（Actuator）

无需 JWT（见 `SecurityConfig`）。

### GET 健康检查

- **说明**：存活探针；可用于 Docker / 负载均衡。
- **URL**：`http://localhost:18080/actuator/health`
- **鉴权**：不需要

```bash
curl -s "http://localhost:18080/actuator/health"
```

### GET 应用信息

- **说明**：应用元信息（依赖 Spring Boot 配置）。
- **URL**：`http://localhost:18080/actuator/info`
- **鉴权**：不需要

---

## 6. 端到端调用顺序（推荐）

```text
1. POST /api/v1/auth/login          → 取得 accessToken
2. POST /api/v1/documents           → 上传文档（multipart）
3. GET  /api/v1/documents           → 轮询直至 status = INDEXED
4. POST /api/v1/chat/query          → 知识库问答
   或 POST /api/v1/chat/direct       → 仅测大模型网关
```

**一键示例脚本（bash，需 `jq`）**：

```bash
BASE=http://localhost:18080
TOKEN=$(curl -s -X POST "$BASE/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"username":"demo","password":"demo123"}' | jq -r '.data.accessToken')

curl -s -X POST "$BASE/api/v1/chat/direct" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"message":"你好"}' | jq .
```

---

## 7. 接口一览

| 方法 | 路径 | 鉴权 | 说明 |
|------|------|------|------|
| POST | `/api/v1/auth/login` | 否 | 登录 |
| POST | `/api/v1/documents` | 是 | 上传文档 |
| GET | `/api/v1/documents` | 是 | 文档列表 |
| POST | `/api/v1/documents/delete-preview` | 是 | 删除前预览（会话引用） |
| DELETE | `/api/v1/documents/{id}` | 是 | 删除单个文档 |
| POST | `/api/v1/documents/batch-delete` | 是 | 批量删除文档 |
| PUT | `/api/v1/documents/{id}/content` | 是 | 覆盖更新并重新索引 |
| POST | `/api/v1/sessions` | 是 | 创建会话（绑定文档） |
| GET | `/api/v1/sessions` | 是 | 会话列表 |
| GET | `/api/v1/sessions/{id}` | 是 | 会话详情与历史 |
| POST | `/api/v1/sessions/{id}/messages` | 是 | 发送消息（RAG+记忆） |
| POST | `/api/v1/sessions/{id}/messages/stream` | 是 | 流式发送消息（SSE） |
| PATCH | `/api/v1/sessions/{id}` | 是 | 重命名会话 |
| PATCH | `/api/v1/sessions/{id}/documents` | 是 | 更新绑定文档 |
| DELETE | `/api/v1/sessions/{id}` | 是 | 删除会话 |
| POST | `/api/v1/chat/query` | 是 | 单轮 RAG（兼容） |
| POST | `/api/v1/chat/direct` | 是 | 直连大模型 |
| GET | `/actuator/health` | 否 | 健康检查 |
| GET | `/actuator/info` | 否 | 应用信息 |

---

## 8. 相关文档

- [API 索引](./README.md)
- [架构冻结 v0](../架构冻结-v0.md) — 错误体、`/api/v1`、引用字段约定
- [系统架构 v0](../系统架构-v0.md) — 组件与数据流
- [rag-web README](../../rag-web/README.md) — 前端联调端口
