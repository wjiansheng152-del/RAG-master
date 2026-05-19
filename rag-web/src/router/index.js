/**
 * 前端路由：登录页公开，业务页需 JWT。
 */
import { createRouter, createWebHistory } from 'vue-router'
import { isLoggedIn } from '@/stores/auth'

const router = createRouter({
    history: createWebHistory(),
    routes: [
        {
            path: '/login',
            name: 'login',
            component: () => import('@/views/LoginView.vue'),
            meta: { public: true },
        },
        {
            path: '/',
            component: () => import('@/layouts/MainLayout.vue'),
            redirect: '/chat',
            children: [
                {
                    path: 'documents',
                    name: 'documents',
                    component: () => import('@/views/DocumentsView.vue'),
                    meta: { title: '文档' },
                },
                {
                    path: 'chat',
                    name: 'chat',
                    component: () => import('@/views/ChatView.vue'),
                    meta: { title: '对话' },
                },
            ],
        },
    ],
})

router.beforeEach((to) => {
    if (to.meta.public) {
        if (to.name === 'login' && isLoggedIn()) {
            return { path: '/chat' }
        }
        return true
    }
    if (!isLoggedIn()) {
        return { path: '/login', query: { redirect: to.fullPath } }
    }
    return true
})

export default router
