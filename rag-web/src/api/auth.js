/**
 * 认证相关 API。
 */
import http, { unwrap } from './http'

/**
 * 登录并返回 accessToken。
 * @param {{ tenantCode?: string, username: string, password: string }} payload
 */
export async function login(payload) {
    const res = await http.post('/api/v1/auth/login', payload)
    return unwrap(res)
}
