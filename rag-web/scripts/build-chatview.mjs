import { readFileSync, writeFileSync } from 'fs'
import { fileURLToPath } from 'url'
import { dirname, join } from 'path'

const dir = dirname(fileURLToPath(import.meta.url))
const t = JSON.parse(readFileSync(join(dir, 'chatview-i18n.json'), 'utf8'))

const vue = `<template>
  <div class="chat-layout">
    <aside class="session-aside">
      <el-button type="primary" class="new-btn" @click="openNewDialog">${t.btnNew}</el-button>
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
                <el-dropdown-item command="rename">${t.rename}</el-dropdown-item>
                <el-dropdown-item command="delete" divided>${t.delete}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
        <el-empty v-if="!sessions.length" description="${t.emptySessions}" :image-size="64" />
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
              {{ d.filename }}{{ d.available === false ? '${t.tagDeleted}' : '' }} (v{{ d.docVersion }})
            </el-tag>
            <span v-if="!boundDocs.length" class="bound-docs-empty">${t.warnBindDoc}</span>
          </div>
          <el-button size="small" @click="openBindDocsDialog">${t.btnManageDocs}</el-button>
        </div>
        <el-scrollbar ref="msgScrollRef" class="message-scroll">
          <div v-for="msg in messages" :key="msg.id" class="message-row" :class="msg.role">
            <div class="bubble">
              <div class="role-label">{{ msg.role === 'USER' ? '${t.me}' : '${t.assistant}' }}</div>
              <div class="content">{{ msg.content }}</div>
              <el-collapse v-if="msg.citations?.length" class="citations">
                <el-collapse-item title="${t.citations}" :name="msg.id">
                  <div v-for="(c, i) in msg.citations" :key="c.chunkId || i" class="cite-item">
                    [{{ i + 1 }}] {{ c.title || c.docId }} \u2014 {{ c.excerpt }}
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
            placeholder="${t.placeholder}"
            :disabled="sending"
            @keydown.enter.exact.prevent="onSend"
          />
          <el-button type="primary" :loading="sending" @click="onSend">${t.send}</el-button>
        </div>
      </template>
      <el-empty v-else description="${t.emptyMain}" />
    </section>

    <el-dialog
      v-model="newDialogVisible"
      title="${t.dialogTitle}"
      width="560px"
      @open="onDialogOpen"
      @closed="onDialogClosed"
    >
      <p class="dialog-hint">${t.dialogHint}</p>
      <el-input v-model="newTitle" placeholder="${t.titlePlaceholder}" clearable class="title-input" />

      <el-tabs v-model="dialogTab">
        <el-tab-pane label="${t.tabExisting}" name="existing">
          <el-checkbox-group v-model="selectedDocIds" class="doc-check-group">
            <el-checkbox v-for="doc in indexedDocs" :key="doc.id" :label="doc.id">
              {{ doc.filename }}
            </el-checkbox>
          </el-checkbox-group>
          <el-empty v-if="!indexedDocs.length" description="${t.emptyIndexed}" :image-size="48" />
        </el-tab-pane>
        <el-tab-pane label="${t.tabUpload}" name="upload">
          <el-upload
            :show-file-list="false"
            :http-request="handleDialogUpload"
            accept=".pdf,.docx,.txt,.md"
            multiple
          >
            <el-button type="primary" plain>${t.btnUpload}</el-button>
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
        <el-button @click="newDialogVisible = false">${t.cancel}</el-button>
        <el-button type="primary" :loading="creating" :disabled="!canCreate" @click="onCreateSession">
          ${t.createStart}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="bindDocsDialogVisible" title="${t.bindDocsDialogTitle}" width="520px" @open="onBindDialogOpen">
      <p class="dialog-hint">${t.bindDocsHint}</p>
      <el-checkbox-group v-model="bindSelectedDocIds" class="doc-check-group">
        <el-checkbox v-for="doc in indexedDocs" :key="doc.id" :label="doc.id">
          {{ doc.filename }} (v{{ doc.docVersion }})
        </el-checkbox>
      </el-checkbox-group>
      <el-empty v-if="!indexedDocs.length" description="${t.emptyIndexed}" :image-size="48" />
      <template #footer>
        <el-button @click="bindDocsDialogVisible = false">${t.cancel}</el-button>
        <el-button type="primary" :loading="savingBindDocs" @click="onSaveBindDocs">${t.bindDocsSave}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * ${t.comment}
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
        PENDING: '${t.statusPending}',
        INDEXING: '${t.statusIndexing}',
        INDEXED: '${t.statusIndexed}',
        FAILED: '${t.statusFailed}',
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
        ElMessage.warning('${t.warnEmptyFile}')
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
        ElMessage.success(\`${t.uploadOk}\${file.name}\`)
    } catch {
        /* http \u62e6\u622a\u5668\u5df2\u63d0\u793a */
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
            ElMessage.error(\`${t.indexFail}\${row.filename}\`)
        }
    }, 3000)
    pollTimers.push(timer)
}

async function waitPendingIndexed() {
    const pending = pendingUploads.value.filter(
        (p) => p.status === 'PENDING' || p.status === 'INDEXING',
    )
    if (!pending.length) return true

    ElMessage.info('${t.waitIndex}')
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
                ElMessage.error(\`${t.indexFailNamed}\${row.filename}${t.indexFailSuffix}\`)
                return false
            }
        }
        if (allDone) {
            await refreshIndexedDocs()
            return true
        }
        await new Promise((r) => setTimeout(r, 2000))
    }
    ElMessage.warning('${t.waitTimeout}')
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
        ElMessage.warning('${t.warnSelectDoc}')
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
        ElMessage.success('${t.created}')
    } finally {
        creating.value = false
    }
}

/** ${t.parseDeltaComment} */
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

    const tempUserId = \`temp-u-\${Date.now()}\`
    const tempAssistantId = \`temp-a-\${Date.now()}\`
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
        ElMessage.warning('${t.warnBindDoc}')
        return
    }
    if (!currentSessionId.value) return
    savingBindDocs.value = true
    try {
        const detail = await updateSessionDocuments(currentSessionId.value, bindSelectedDocIds.value)
        boundDocs.value = detail.documents || []
        bindDocsDialogVisible.value = false
        ElMessage.success('${t.docsUpdated}')
    } finally {
        savingBindDocs.value = false
    }
}

async function onSessionCommand(command, session) {
    if (command === 'rename') {
        const { value } = await ElMessageBox.prompt('${t.renamePrompt}', '${t.renameTitle}', {
            inputValue: session.title,
            inputPattern: /\\S+/,
            inputErrorMessage: '${t.titleRequired}',
        })
        const updated = await renameSession(session.id, value.trim())
        session.title = updated.title
        session.updatedAt = updated.updatedAt
        await loadSessions()
        ElMessage.success('${t.renamed}')
        return
    }
    if (command === 'delete') {
        await ElMessageBox.confirm('${t.deleteConfirm}', '${t.deleteTitle}', { type: 'warning' })
        await deleteSession(session.id)
        if (currentSessionId.value === session.id) {
            currentSessionId.value = null
            messages.value = []
            boundDocs.value = []
        }
        await loadSessions()
        ElMessage.success('${t.deleted}')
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
`

writeFileSync(join(dir, '..', 'src', 'views', 'ChatView.vue'), vue, 'utf8')
console.log('ChatView.vue generated')
