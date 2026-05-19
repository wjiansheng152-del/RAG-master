/**
 * 问答 API：RAG 检索问答与直连大模型。
 */
import http, { unwrap } from './http'

/**
 * 知识库问答（混合检索 + 生成）。
 * @param {string} question
 */
export async function queryRag(question) {
    const res = await http.post('/api/v1/chat/query', { question })
    return unwrap(res)
}

/**
 * 直连大模型（不经检索），用于联调 DeepSeek 等网关。
 * @param {string} message
 */
export async function directChat(message) {
    const res = await http.post('/api/v1/chat/direct', { message })
    return unwrap(res)
}
