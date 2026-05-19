/**
 * Axios 实例：统一基址、JWT、错误解析（对齐后端 ApiResponse / ApiErrorBody）。
 */
import axios from 'axios'
import { ElMessage } from 'element-plus'
import { clearToken, getToken } from '@/stores/auth'

/** 环境变量为空时使用相对路径，走 Vite 开发代理 */
const baseURL = import.meta.env.VITE_API_BASE_URL || ''

const http = axios.create({
    baseURL,
    timeout: 120000,
})

http.interceptors.request.use((config) => {
    const token = getToken()
    if (token) {
        config.headers.Authorization = `Bearer ${token}`
    }
    // FormData 上传：删除默认/手写的 Content-Type，让运行时自动带 boundary
    if (config.data instanceof FormData) {
        if (config.headers) {
            delete config.headers['Content-Type']
            delete config.headers['content-type']
        }
    }
    return config
})

http.interceptors.response.use(
    (response) => {
        const body = response.data
        if (body && body.success === false) {
            return Promise.reject(new Error(body.message || '请求失败'))
        }
        return response
    },
    (error) => {
        const status = error.response?.status
        const data = error.response?.data
        const message = data?.message || error.message || '网络错误'
        const traceId = data?.traceId

        // JWT 无效/过期：401，或 Spring Security 空 body 的 403（无 code 字段）
        const authExpired =
            status === 401 || (status === 403 && (!data || typeof data.code !== 'string'))
        if (authExpired) {
            clearToken()
            if (!window.location.pathname.startsWith('/login')) {
                const authHint =
                    status === 403 ? '登录已过期或无效，请重新登录' : message
                ElMessage.warning(authHint)
                window.location.href = '/login'
                return Promise.reject(error)
            }
        }

        const hint = traceId ? `${message}（traceId: ${traceId}）` : message
        ElMessage.error(hint)
        return Promise.reject(error)
    },
)

/**
 * 解包成功响应中的 data 字段。
 * @template T
 * @param {import('axios').AxiosResponse} response
 * @returns {T}
 */
export function unwrap(response) {
    return response.data.data
}

export default http
