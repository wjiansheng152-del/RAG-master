<template>
  <div class="chat-layout">
    <aside class="session-aside">
      <el-button type="primary" class="new-btn" @click="openNewDialog">新建对话</el-button>
      <el-scrollbar class="session-scroll">
        <div
          v-for="s in sessions"
          :key="s.id"
          class="session-item"
          :class="{ active: s.id === currentSessionId }"
          @click="selectSession(s.id)"
        >
          <div class="session-item-body">
            <div class="session-title">{{ s.title }}</div>
            <div class="session-time">{{ formatTime(s.updatedAt) }}</div>
          </div>
          <el-dropdown trigger="click" @click.stop @command="(cmd) => onSessionCommand(cmd, s)">
            <el-button link class="session-more" :icon="MoreFilled" @click.stop />
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="rename">重命名</el-dropdown-item>
                <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
        <el-empty v-if="!sessions.length" description="暂无对话" :image-size="64" />
      </el-scrollbar>
    </aside>

    <section class="chat-main">
      <template v-if="currentSessionId">
        <div v-if="currentSessionId" class="bound-docs-bar">
          <div class="bound-docs">
            <el-tag
              v-for="d in boundDocs"
              :key="d.docId"
              size="small"
              :type="d.available === false ? 'danger' : 'info'"
            >
              {{ d.filename }}{{ d.available === false ? '（已删除）' : '' }} (v{{ d.docVersion }})
            </el-tag>
            <span v-if="!boundDocs.length" class="bound-docs-empty">请至少选择一篇已索引的文档</span>
          </div>
          <el-button size="small" @click="openBindDocsDialog">管理文档</el-button>
        </div>
        <el-scrollbar ref="msgScrollRef" class="message-scroll">
          <div v-for="msg in messages" :key="msg.id" class="message-row" :class="msg.role">
            <div class="bubble">
              <div class="role-label">{{ msg.role === 'USER' ? '我' : '助手' }}</div>
              <div class="content">{{ msg.content }}</div>
              <el-collapse v-if="msg.citations?.length" class="citations">
                <el-collapse-item title="引用依据" :name="msg.id">
                  <div v-for="(c, i) in msg.citations" :key="c.chunkId || i" class="cite-item">
                    [{{ i + 1 }}] {{ c.title || c.docId }} — {{ c.excerpt }}
                  </div>
                </el-collapse-item>
              </el-collapse>
            </div>
          </div>
        </el-scrollbar>
        <div class="composer">
          <el-input
            v-model="draft"
            type="textarea"
            :rows="3"
            placeholder="输入问题，将从本对话绑定的文档中检索…"
            :disabled="sending"
            @keydown.enter.exact.prevent="onSend"
          />
          <el-button type="primary" :loading="sending" @click="onSend">发送</el-button>
        </div>
      </template>
      <el-empty v-else description="请选择左侧对话，或新建对话" />
    </section>

    <el-dialog
      v-model="newDialogVisible"
      title="新建对话"
      width="560px"
      @open="onDialogOpen"
      @closed="onDialogClosed"
    >
      <p class="dialog-hint">勾选<strong>已索引</strong>文档，或在本窗口<strong>上传新文档</strong>（将自动等待索引完成后再创建对话）。</p>
      <el-input v-model="newTitle" placeholder="对话标题（可选）" clearable class="title-input" />

      <el-tabs v-model="dialogTab">
        <el-tab-pane label="已有文档" name="existing">
          <el-checkbox-group v-model="selectedDocIds" class="doc-check-group">
            <el-checkbox v-for="doc in indexedDocs" :key="doc.id" :label="doc.id">
              {{ doc.filename }}
            </el-checkbox>
          </el-checkbox-group>
          <el-empty v-if="!indexedDocs.length" description="暂无已索引文档" :image-size="48" />
        </el-tab-pane>
        <el-tab-pane label="上传新文档" name="upload">
          <el-upload
            :show-file-list="false"
            :http-request="handleDialogUpload"
            accept=".pdf,.docx,.txt,.md"
            multiple
          >
            <el-button type="primary" plain>选择文件上传</el-button>
          </el-upload>
          <ul v-if="pendingUploads.length" class="pending-list">
            <li v-for="p in pendingUploads" :key="p.docId">
              <span>{{ p.filename }}</span>
              <el-tag size="small" :type="statusTagType(p.status)">{{ statusLabel(p.status) }}</el-tag>
            </li>
          </ul>
        </el-tab-pane>
      </el-tabs>

      <template #footer>
        <el-button @click="newDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" :disabled="!canCreate" @click="onCreateSession">
          创建并开始
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="bindDocsDialogVisible" title="管理对话文档" width="520px" @open="onBindDialogOpen">
      <p class="dialog-hint">勾选本会话检索时使用的已索引文档，保存后立即生效。</p>
      <el-checkbox-group v-model="bindSelectedDocIds" class="doc-check-group">
        <el-checkbox v-for="doc in indexedDocs" :key="doc.id" :label="doc.id">
          {{ doc.filename }} (v{{ doc.docVersion }})
        </el-checkbox>
      </el-checkbox-group>
      <el-empty v-if="!indexedDocs.length" description="暂无已索引文档" :image-size="48" />
      <template #footer>
        <el-button @click="bindDocsDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingBindDocs" @click="onSaveBindDocs">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * 多轮对话：会话列表、历史消息、绑定文档 RAG；支持侧栏重命名/删除与流式回复。
 */
import { computed, nextTick, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MoreFilled } from '@element-plus/icons-vue'
import { listDocuments, uploadDocument } from '@/api/documents'
import {
    createSession,
    deleteSession,
    getSession,
    listSessions,
    renameSession,
    sendSessionMessage,
    sendSessionMessageStream,
    updateSessionDocuments,
} from '@/api/sessions'

const sessions = ref([])
const currentSessionId = ref(null)
const messages = ref([])
const boundDocs = ref([])
const draft = ref('')
const sending = ref(false)
const msgScrollRef = ref(null)

const newDialogVisible = ref(false)
const dialogTab = ref('existing')
const newTitle = ref('')
const selectedDocIds = ref([])
const indexedDocs = ref([])
const pendingUploads = ref([])
const creating = ref(false)

const bindDocsDialogVisible = ref(false)
const bindSelectedDocIds = ref([])
const savingBindDocs = ref(false)

let pollTimers = []

const canCreate = computed(() => {
    const fromUpload = pendingUploads.value.some((p) => p.status === 'INDEXED')
    return selectedDocIds.value.length > 0 || fromUpload
})

function formatTime(iso) {
    if (!iso) return ''
    const d = new Date(iso)
    return d.toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
}

function statusLabel(status) {
    const map = {
        PENDING: '待处理',
        INDEXING: '索引中',
        INDEXED: '已索引',
        FAILED: '失败',
    }
    return map[status] || status
}

function statusTagType(status) {
    if (status === 'INDEXED') return 'success'
    if (status === 'FAILED') return 'danger'
    if (status === 'INDEXING') return 'warning'
    return 'info'
}

function clearPollTimers() {
    pollTimers.forEach((timer) => clearInterval(timer))
    pollTimers = []
}

async function loadSessions() {
    sessions.value = await listSessions()
}

async function selectSession(id) {
    currentSessionId.value = id
    const detail = await getSession(id)
    messages.value = detail.messages || []
    boundDocs.value = detail.documents || []
    await scrollToBottom()
}

async function scrollToBottom() {
    await nextTick()
    const wrap = msgScrollRef.value?.wrapRef
    if (wrap) wrap.scrollTop = wrap.scrollHeight
}

function openNewDialog() {
    newDialogVisible.value = true
}

async function onDialogOpen() {
    newTitle.value = ''
    selectedDocIds.value = []
    pendingUploads.value = []
    dialogTab.value = 'existing'
    await refreshIndexedDocs()
}

function onDialogClosed() {
    clearPollTimers()
    pendingUploads.value = []
}

async function refreshIndexedDocs() {
    const all = await listDocuments()
    indexedDocs.value = all.filter((d) => d.status === 'INDEXED')
}

async function handleDialogUpload({ file }) {
    if (!file || file.size === 0) {
        ElMessage.warning('请选择非空文件')
        return
    }
    try {
        const result = await uploadDocument(file)
        const row = {
            docId: result.documentId,
            filename: file.name,
            status: result.status,
        }
        pendingUploads.value.push(row)
        startPollDoc(row)
        ElMessage.success(`已上传：${file.name}`)
    } catch {
        /* http 拦截器已提示 */
    }
}

function startPollDoc(row) {
    const timer = setInterval(async () => {
        const all = await listDocuments()
        const doc = all.find((d) => d.id === row.docId)
        if (!doc) return
        row.status = doc.status
        if (doc.status === 'INDEXED') {
            if (!selectedDocIds.value.includes(row.docId)) {
                selectedDocIds.value.push(row.docId)
            }
            clearInterval(timer)
            await refreshIndexedDocs()
        }
        if (doc.status === 'FAILED') {
            clearInterval(timer)
            ElMessage.error(`文档索引失败：${row.filename}`)
        }
    }, 3000)
    pollTimers.push(timer)
}

async function waitPendingIndexed() {
    const pending = pendingUploads.value.filter(
        (p) => p.status === 'PENDING' || p.status === 'INDEXING',
    )
    if (!pending.length) return true

    ElMessage.info('正在等待新文档索引完成…')
    for (let i = 0; i < 120; i++) {
        const all = await listDocuments()
        let allDone = true
        for (const row of pending) {
            const doc = all.find((d) => d.id === row.docId)
            if (!doc) continue
            row.status = doc.status
            if (doc.status === 'PENDING' || doc.status === 'INDEXING') {
                allDone = false
            }
            if (doc.status === 'FAILED') {
                ElMessage.error(`「${row.filename}」索引失败，请重试或换文件`)
                return false
            }
        }
        if (allDone) {
            await refreshIndexedDocs()
            return true
        }
        await new Promise((r) => setTimeout(r, 2000))
    }
    ElMessage.warning('等待索引超时，请稍后在已有文档中勾选再创建')
    return false
}

function collectDocIds() {
    const fromPending = pendingUploads.value
        .filter((p) => p.status === 'INDEXED')
        .map((p) => p.docId)
    return [...new Set([...selectedDocIds.value, ...fromPending])]
}

async function onCreateSession() {
    if (pendingUploads.value.some((p) => p.status === 'PENDING' || p.status === 'INDEXING')) {
        const ok = await waitPendingIndexed()
        if (!ok) return
    }
    const docIds = collectDocIds()
    if (!docIds.length) {
        ElMessage.warning('请至少选择或上传一篇已索引的文档')
        return
    }
    creating.value = true
    try {
        const detail = await createSession({
            title: newTitle.value || undefined,
            docIds,
        })
        newDialogVisible.value = false
        await loadSessions()
        currentSessionId.value = detail.id
        messages.value = detail.messages || []
        boundDocs.value = detail.documents || []
        ElMessage.success('对话已创建')
    } finally {
        creating.value = false
    }
}

/** 解析 SSE delta 数据（可能是纯文本或 JSON 字符串）。 */
function parseDeltaPayload(data) {
    if (data == null) return ''
    const text = String(data)
    if (text.startsWith('"') && text.endsWith('"')) {
        try {
            return JSON.parse(text)
        } catch {
            return text
        }
    }
    return text
}

async function onSend() {
    const text = draft.value?.trim()
    if (!text || !currentSessionId.value) return
    sending.value = true
    draft.value = ''

    const tempUserId = `temp-u-${Date.now()}`
    const tempAssistantId = `temp-a-${Date.now()}`
    const userPlaceholder = { id: tempUserId, role: 'USER', content: text, citations: [] }
    const assistantPlaceholder = { id: tempAssistantId, role: 'ASSISTANT', content: '', citations: [] }
    messages.value.push(userPlaceholder, assistantPlaceholder)
    await scrollToBottom()

    const sessionId = currentSessionId.value
    try {
        await sendSessionMessageStream(sessionId, text, {
            onDelta: (data) => {
                assistantPlaceholder.content += parseDeltaPayload(data)
                scrollToBottom()
            },
            onDone: (result) => {
                const idx = messages.value.findIndex((m) => m.id === tempAssistantId)
                if (idx >= 0) {
                    messages.value.splice(idx - 1, 2, result.userMessage, result.assistantMessage)
                } else {
                    messages.value.push(result.userMessage, result.assistantMessage)
                }
            },
        })
        await loadSessions()
        await scrollToBottom()
    } catch {
        try {
            const result = await sendSessionMessage(sessionId, text)
            const idx = messages.value.findIndex((m) => m.id === tempAssistantId)
            if (idx >= 0) {
                messages.value.splice(idx - 1, 2, result.userMessage, result.assistantMessage)
            }
            await loadSessions()
            await scrollToBottom()
        } catch {
            messages.value = messages.value.filter(
                (m) => m.id !== tempUserId && m.id !== tempAssistantId,
            )
        }
    } finally {
        sending.value = false
    }
}

function openBindDocsDialog() {
    bindDocsDialogVisible.value = true
}

async function onBindDialogOpen() {
    await refreshIndexedDocs()
    bindSelectedDocIds.value = boundDocs.value.filter((d) => d.available !== false).map((d) => d.docId)
}

async function onSaveBindDocs() {
    if (!bindSelectedDocIds.value.length) {
        ElMessage.warning('请至少选择一篇已索引的文档')
        return
    }
    if (!currentSessionId.value) return
    savingBindDocs.value = true
    try {
        const detail = await updateSessionDocuments(currentSessionId.value, bindSelectedDocIds.value)
        boundDocs.value = detail.documents || []
        bindDocsDialogVisible.value = false
        ElMessage.success('已更新绑定文档')
    } finally {
        savingBindDocs.value = false
    }
}

async function onSessionCommand(command, session) {
    if (command === 'rename') {
        const { value } = await ElMessageBox.prompt('请输入新的对话标题', '重命名', {
            inputValue: session.title,
            inputPattern: /\S+/,
            inputErrorMessage: '标题不能为空',
        })
        const updated = await renameSession(session.id, value.trim())
        session.title = updated.title
        session.updatedAt = updated.updatedAt
        await loadSessions()
        ElMessage.success('已重命名')
        return
    }
    if (command === 'delete') {
        await ElMessageBox.confirm('确定删除该对话及全部消息？', '删除对话', { type: 'warning' })
        await deleteSession(session.id)
        if (currentSessionId.value === session.id) {
            currentSessionId.value = null
            messages.value = []
            boundDocs.value = []
        }
        await loadSessions()
        ElMessage.success('已删除')
    }
}

onMounted(async () => {
    await loadSessions()
})
</script>

<style scoped>
.chat-layout {
  display: flex;
  height: calc(100vh - 120px);
  min-height: 480px;
  background: #fff;
  border-radius: 8px;
  border: 1px solid #ebeef5;
  overflow: hidden;
}
.session-aside {
  width: 260px;
  border-right: 1px solid #ebeef5;
  display: flex;
  flex-direction: column;
  padding: 12px;
}
.new-btn {
  width: 100%;
  margin-bottom: 8px;
}
.session-scroll {
  flex: 1;
}
.session-item {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 8px 8px 8px 12px;
  border-radius: 8px;
  cursor: pointer;
  margin-bottom: 4px;
}
.session-item:hover {
  background: #f5f7fa;
}
.session-item.active {
  background: #ecf5ff;
}
.session-item-body {
  flex: 1;
  min-width: 0;
}
.session-more {
  flex-shrink: 0;
  padding: 4px;
  color: #909399;
}
.session-title {
  font-size: 14px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.session-time {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}
.chat-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.bound-docs-bar {
  padding: 8px 16px;
  border-bottom: 1px solid #ebeef5;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}
.bound-docs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  flex: 1;
  min-width: 0;
}
.bound-docs-empty {
  font-size: 13px;
  color: #909399;
}
.message-scroll {
  flex: 1;
  padding: 16px;
}
.message-row {
  display: flex;
  margin-bottom: 16px;
}
.message-row.USER {
  justify-content: flex-end;
}
.message-row.ASSISTANT {
  justify-content: flex-start;
}
.bubble {
  max-width: 85%;
  padding: 12px 14px;
  border-radius: 12px;
  background: #f4f4f5;
}
.message-row.USER .bubble {
  background: #409eff;
  color: #fff;
}
.message-row.USER .role-label {
  color: rgba(255, 255, 255, 0.85);
}
.role-label {
  font-size: 12px;
  color: #909399;
  margin-bottom: 6px;
}
.content {
  white-space: pre-wrap;
  line-height: 1.6;
  font-size: 14px;
}
.citations {
  margin-top: 8px;
}
.cite-item {
  font-size: 12px;
  color: #606266;
  margin-bottom: 6px;
}
.composer {
  padding: 12px 16px;
  border-top: 1px solid #ebeef5;
  display: flex;
  gap: 8px;
  align-items: flex-end;
}
.composer .el-input {
  flex: 1;
}
.dialog-hint {
  font-size: 13px;
  color: #606266;
  margin: 0 0 12px;
}
.title-input {
  margin-bottom: 12px;
}
.doc-check-group {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  max-height: 200px;
  overflow-y: auto;
}
.pending-list {
  margin: 12px 0 0;
  padding: 0;
  list-style: none;
}
.pending-list li {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 0;
  font-size: 13px;
}
</style>
