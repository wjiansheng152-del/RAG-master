# API 文档索引

**rag-knowledge-base**（通用 RAG 知识库问答系统）

本目录按**服务/模块**维护 HTTP 接口说明，与 `rag-server` 中 `*Controller.java` 保持同步。

## 服务列表

| 文档 | 服务 | 说明 |
|------|------|------|
| [rag-server.md](./rag-server.md) | Spring Boot `rag-server` | 认证、文档、问答等业务 API |

## Base URL

| 场景 | 地址 |
|------|------|
| 本地 IDEA / `mvn spring-boot:run` | `http://localhost:8080` |
| Docker Compose（`rag-app`，映射端口） | `http://localhost:18080` |
| 前端开发（Vite 代理） | 浏览器访问 `http://localhost:5173`，请求 `/api/...` 由 Vite 转发至 `18080` |

业务接口统一前缀：**`/api/v1/`**。

## 快速开始

1. 调用 [登录](./rag-server.md#post-登录) 获取 `accessToken`。
2. 后续请求在 Header 中携带：`Authorization: Bearer <accessToken>`。
3. 可选：请求/响应会透传 **`X-Trace-Id`**，便于与日志、错误体中的 `traceId` 对齐。

演示账号（空库首次启动由 `DemoDataInitializer` 创建）：

| 字段 | 值 |
|------|-----|
| 租户 `tenantCode` | `default`（可省略） |
| 用户名 | `demo` |
| 密码 | `demo123` |
| 用户部门（JWT 内 `dept`） | `HR` |

## 本地清空演示数据

在项目根目录执行（会删除所有文档、对话、MinIO 对象与向量 chunk）：

```powershell
.\scripts\reset-rag-data.ps1
```

## 修订

接口变更时，请在同一任务内更新对应 `docs/api/*.md`（见 `.cursor/rules/api-documentation.mdc`）。
