/**
 * 文档上传与列表 API。
 */
import http, { unwrap } from './http'

/**
 * 上传文件；dept 可选，用于 ABAC metadata。
 * @param {File} file
 * @param {string} [dept]
 */
export async function uploadDocument(file, dept) {
    const form = new FormData()
    form.append('file', file)
    if (dept) {
        form.append('dept', dept)
    }
    // 勿手动设置 Content-Type：须由浏览器附带 boundary，否则后端无法解析 multipart
    const res = await http.post('/api/v1/documents', form)
    return unwrap(res)
}

/** @returns {Promise<Array<{ id: string, filename: string, status: string, dept: string, docVersion: number }>>} */
export async function listDocuments() {
    const res = await http.get('/api/v1/documents')
    return unwrap(res)
}

/**
 * 删除前预览：返回各文档被哪些会话引用。
 * @param {string[]} docIds
 */
export async function previewDeleteDocuments(docIds) {
    const res = await http.post('/api/v1/documents/delete-preview', { docIds })
    return unwrap(res)
}

/** @param {string} documentId */
export async function deleteDocument(documentId) {
    const res = await http.delete(`/api/v1/documents/${documentId}`)
    return unwrap(res)
}

/**
 * 批量永久删除文档。
 * @param {string[]} docIds
 */
export async function batchDeleteDocuments(docIds) {
    const res = await http.post('/api/v1/documents/batch-delete', { docIds })
    return unwrap(res)
}

/**
 * 覆盖更新文档并触发重新索引（版本 +1）。
 * @param {string} documentId
 * @param {File} file
 */
export async function replaceDocument(documentId, file) {
    const form = new FormData()
    form.append('file', file)
    const res = await http.put(`/api/v1/documents/${documentId}/content`, form)
    return unwrap(res)
}
