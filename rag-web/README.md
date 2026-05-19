# rag-knowledge-base · 前端（rag-web）

**通用 RAG 知识库问答系统** 的 Vue 3 管理端，与 `rag-server` 配套：登录、文档上传与状态、**多轮对话**（会话列表、绑定文档、历史记录、RAG 引用）。

## 环境要求

- Node.js 18+
- 后端已启动（Docker 映射 **http://localhost:18080**）

## 开发

```bash
cd rag-web
npm install
npm run dev
```

浏览器打开 **http://localhost:5173**。

默认演示账号（由后端 `DemoDataInitializer` 创建）：

| 字段 | 值 |
|------|-----|
| 租户 | `default`（可留空） |
| 用户名 | `demo` |
| 密码 | `demo123` |

## 配置

| 变量 | 说明 |
|------|------|
| `VITE_API_BASE_URL` | 后端根地址；开发留空则用 Vite 代理 `/api` → `18080` |

## 构建

```bash
npm run build
```

产物在 `dist/`，可由 Nginx 托管并与 `/api` 反代到 Spring Boot。
