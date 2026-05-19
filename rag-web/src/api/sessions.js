/**
 * 多轮对话会话 API。
 */
import http, { unwrap } from './http'
import { getToken } from '@/stores/auth'

/** @returns {Promise<Array<{ id: string, title: string, updatedAt: string }>>} */
export async function listSessions() {
    const res = await http.get('/api/v1/sessions')
    return unwrap(res)
}

/**
 * @param {{ title?: string, docIds: string[] }} payload
 */
export async function createSession(payload) {
    const res = await http.post('/api/v1/sessions', payload)
    return unwrap(res)
}

/** @param {string} sessionId */
export async function getSession(sessionId) {
    const res = await http.get(`/api/v1/sessions/${sessionId}`)
    return unwrap(res)
}

/**
 * @param {string} sessionId
 * @param {string} content
 */
export async function sendSessionMessage(sessionId, content) {
    const res = await http.post(`/api/v1/sessions/${sessionId}/messages`, { content })
    return unwrap(res)
}

/**
 * 流式发送消息（SSE）。
 *
 * @param {string} sessionId
 * @param {string} content
 * @param {{ onDelta?: (text: string) => void, onDone?: (result: object) => void }} handlers
 */
export async function sendSessionMessageStream(sessionId, content, handlers = {}) {
    const baseURL = import.meta.env.VITE_API_BASE_URL || ''
    const token = getToken()
    const headers = { 'Content-Type': 'application/json' }
    if (token) {
        headers.Authorization = `Bearer ${token}`
    }
    const res = await fetch(`${baseURL}/api/v1/sessions/${sessionId}/messages/stream`, {
        method: 'POST',
        headers,
        body: JSON.stringify({ content }),
    })
    if (!res.ok) {
        let message = `流式请求失败 (${res.status})`
        try {
            const err = await res.json()
            message = err.message || message
        } catch {
            /* 非 JSON 响应 */
        }
        throw new Error(message)
    }
    const reader = res.body?.getReader()
    if (!reader) {
        throw new Error('浏览器不支持流式读取')
    }
    const decoder = new TextDecoder()
    let buffer = ''
    let eventName = 'message'

    const dispatchEvent = (name, data) => {
        if (name === 'delta' && handlers.onDelta) {
            handlers.onDelta(data)
        }
        if (name === 'done' && handlers.onDone) {
            try {
                handlers.onDone(typeof data === 'string' ? JSON.parse(data) : data)
            } catch {
                handlers.onDone(data)
            }
        }
    }

    const flushBlock = (block) => {
        const lines = block.split('\n')
        let dataLines = []
        for (const line of lines) {
            if (line.startsWith('event:')) {
                eventName = line.slice(6).trim()
            } else if (line.startsWith('data:')) {
                dataLines.push(line.slice(5).trimStart())
            }
        }
        if (!dataLines.length) return
        const payload = dataLines.join('\n')
        dispatchEvent(eventName, payload)
        eventName = 'message'
    }

    while (true) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        const parts = buffer.split('\n\n')
        buffer = parts.pop() || ''
        for (const part of parts) {
            if (part.trim()) flushBlock(part)
        }
    }
    if (buffer.trim()) flushBlock(buffer)
}

/** 重命名会话。 */
export async function renameSession(sessionId, title) {
    const res = await http.patch(`/api/v1/sessions/${sessionId}`, { title })
    return unwrap(res)
}

/** 删除会话（含消息与文档绑定）。 */
export async function deleteSession(sessionId) {
    await http.delete(`/api/v1/sessions/${sessionId}`)
}

/**
 * 更新会话绑定的知识库文档（全量替换）。
 * @param {string} sessionId
 * @param {string[]} docIds
 */
export async function updateSessionDocuments(sessionId, docIds) {
    const res = await http.patch(`/api/v1/sessions/${sessionId}/documents`, { docIds })
    return unwrap(res)
}
