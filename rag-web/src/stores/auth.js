/**
 * 登录态：JWT 存 localStorage，供路由守卫与 HTTP 拦截器读取。
 */
const TOKEN_KEY = 'rag_access_token'

/** @returns {string|null} */
export function getToken() {
    return localStorage.getItem(TOKEN_KEY)
}

/** @param {string} token */
export function setToken(token) {
    localStorage.setItem(TOKEN_KEY, token)
}

export function clearToken() {
    localStorage.removeItem(TOKEN_KEY)
}

export function isLoggedIn() {
    return !!getToken()
}
