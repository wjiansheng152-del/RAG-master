# rag-knowledge-base

**通用 RAG 知识库问答系统**

企业内文档上传、异步索引、混合检索（向量 + 全文）与多轮对话问答。Docker Compose 项目名仍为 `rag-assistant`（容器与卷命名），与产品名 `rag-knowledge-base` 并存。

## 模块

| 目录 | 说明 |
|------|------|
| `rag-server` | Spring Boot 3.3 · Java 21 · REST API |
| `rag-web` | Vue 3 · Vite · Element Plus 管理端 |
| `docs/` | 架构冻结、API 文档 |
| `scripts/` | 数据重置等运维脚本 |

## 快速开始

1. 配置 `.env`（参考仓库内示例），启动：`docker compose up -d`
2. 后端 API：`http://localhost:18080`
3. 前端开发：见 [rag-web/README.md](rag-web/README.md)

演示账号：租户 `default`，用户 `demo` / `demo123`。

## 文档

- [架构冻结 v0](docs/架构冻结-v0.md)
- [系统架构 v0](docs/系统架构-v0.md)
- [API 索引](docs/api/README.md)
