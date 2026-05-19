<template>
  <div class="documents-view">
    <el-card shadow="never" class="toolbar-card">
      <el-upload
        :show-file-list="false"
        :http-request="handleUpload"
        accept=".pdf,.docx,.txt,.md"
      >
        <el-button type="primary" :loading="uploading">选择并上传</el-button>
      </el-upload>
      <el-input
        v-model="uploadDept"
        class="dept-input"
        placeholder="部门标签（可选，如 HR，用于权限过滤）"
        clearable
      />
      <el-button :loading="loading" @click="fetchList">刷新列表</el-button>
      <el-button
        type="danger"
        plain
        :disabled="!selectedRows.length"
        :loading="deleting"
        @click="onBatchDelete"
      >
        批量删除
      </el-button>
      <span class="hint">支持 pdf / docx / txt / md；上传后异步索引，状态会自动刷新</span>
    </el-card>

    <el-table
      v-loading="loading"
      :data="documents"
      stripe
      class="doc-table"
      @selection-change="onSelectionChange"
    >
      <el-table-column type="selection" width="48" />
      <el-table-column prop="filename" label="文件名" min-width="200" />
      <el-table-column prop="status" label="状态" width="130">
        <template #default="{ row }">
          <el-tag :type="statusTagType(row.status)">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="dept" label="部门" width="100" />
      <el-table-column prop="docVersion" label="版本" width="80" />
      <el-table-column prop="id" label="文档 ID" min-width="280" show-overflow-tooltip />
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="onReplaceOne(row)">更新</el-button>
          <el-button type="danger" link @click="onDeleteOne(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <input
      ref="replaceInputRef"
      type="file"
      accept=".pdf,.docx,.txt,.md"
      class="hidden-file-input"
      @change="onReplaceFileChosen"
    />
  </div>
</template>

<script setup>
/**
 * 文档管理：上传、列表展示；对 PENDING/INDEXING 状态轮询刷新。
 */
import { onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
    batchDeleteDocuments,
    deleteDocument,
    listDocuments,
    previewDeleteDocuments,
    replaceDocument,
    uploadDocument,
} from '@/api/documents'

const documents = ref([])
const loading = ref(false)
const uploading = ref(false)
const deleting = ref(false)
const replacing = ref(false)
const uploadDept = ref('')
const selectedRows = ref([])
const replaceInputRef = ref(null)
const replaceTargetId = ref(null)
let pollTimer = null

function onSelectionChange(rows) {
    selectedRows.value = rows
}

/** 组装删除确认文案（含会话引用提示）。 */
function buildDeleteConfirmMessage(impacts) {
    const lines = ['确定永久删除所选文档？将从对象存储与向量库清除，且无法恢复。', '']
    for (const imp of impacts) {
        lines.push(`「${imp.filename}」`)
        const refs = imp.referencedBySessions || []
        if (refs.length) {
            const titles = refs.map((r) => r.sessionTitle).join('、')
            lines.push(`  被 ${refs.length} 个对话引用：${titles}`)
        } else {
            lines.push('  暂无对话引用')
        }
        lines.push('')
    }
    return lines.join('\n')
}

async function confirmAndDelete(docIds) {
    const impacts = await previewDeleteDocuments(docIds)
    if (!impacts.length) {
        ElMessage.warning('未找到可删除的文档')
        return
    }
    await ElMessageBox.confirm(buildDeleteConfirmMessage(impacts), '删除文档', {
        type: 'warning',
        confirmButtonText: '永久删除',
        cancelButtonText: '取消',
    })
    deleting.value = true
    try {
        const result =
            docIds.length === 1
                ? await deleteDocument(docIds[0])
                : await batchDeleteDocuments(docIds)
        const n = result.deletedIds?.length || 0
        ElMessage.success(n ? `已删除 ${n} 个文档` : '没有文档被删除')
        selectedRows.value = []
        await fetchList()
    } finally {
        deleting.value = false
    }
}

async function onDeleteOne(row) {
    await confirmAndDelete([row.id])
}

async function onBatchDelete() {
    const ids = selectedRows.value.map((r) => r.id)
    if (!ids.length) return
    await confirmAndDelete(ids)
}

function onReplaceOne(row) {
    replaceTargetId.value = row.id
    const input = replaceInputRef.value
    if (input) {
        input.value = ''
        input.click()
    }
}

async function onReplaceFileChosen(event) {
    const file = event.target?.files?.[0]
    const docId = replaceTargetId.value
    if (!file || !docId) return
    if (file.size === 0) {
        ElMessage.warning('请选择非空文件')
        return
    }
    const row = documents.value.find((d) => d.id === docId)
    const name = row?.filename || docId
    try {
        await ElMessageBox.confirm(
            `将用新文件覆盖「${name}」并重新索引（版本号 +1）。引用该文档的对话在索引完成后将自动使用新内容。`,
            '更新文档',
            { type: 'warning', confirmButtonText: '覆盖并索引' },
        )
    } catch {
        return
    }
    replacing.value = true
    try {
        const result = await replaceDocument(docId, file)
        ElMessage.success(`已提交更新：${name}（v${result.docVersion}，${result.status}）`)
        await fetchList()
    } finally {
        replacing.value = false
        replaceTargetId.value = null
    }
}

/** 状态中文展示 */
function statusLabel(status) {
    const map = {
        PENDING: '待处理',
        INDEXING: '索引中',
        INDEXED: '已索引',
        FAILED: '失败',
    }
    return map[status] || status
}

/** Element Plus 标签颜色 */
function statusTagType(status) {
    if (status === 'INDEXED') return 'success'
    if (status === 'FAILED') return 'danger'
    if (status === 'INDEXING') return 'warning'
    return 'info'
}

async function fetchList() {
    loading.value = true
    try {
        documents.value = await listDocuments()
        schedulePoll()
    } finally {
        loading.value = false
    }
}

/** 存在未完结文档时每 3 秒刷新一次 */
function schedulePoll() {
    if (pollTimer) {
        clearInterval(pollTimer)
        pollTimer = null
    }
    const needPoll = documents.value.some((d) => d.status === 'PENDING' || d.status === 'INDEXING')
    if (needPoll) {
        pollTimer = setInterval(() => {
            listDocuments().then((list) => {
                documents.value = list
                if (!list.some((d) => d.status === 'PENDING' || d.status === 'INDEXING')) {
                    clearInterval(pollTimer)
                    pollTimer = null
                }
            })
        }, 3000)
    }
}

/**
 * Element Plus 自定义上传：options.file 为原生 File，避免 on-change 时 raw 未就绪导致 0 字节。
 */
async function handleUpload(options) {
    const file = options.file
    if (!file || file.size === 0) {
        ElMessage.warning('请选择非空文件（大小须大于 0）')
        options.onError(new Error('empty file'))
        return
    }
    uploading.value = true
    try {
        const result = await uploadDocument(file, uploadDept.value || undefined)
        options.onSuccess(result)
        ElMessage.success(`已上传：${result.documentId}（${result.status}）`)
        await fetchList()
    } catch (err) {
        options.onError(err)
        throw err
    } finally {
        uploading.value = false
    }
}

onMounted(() => {
    fetchList()
})

onUnmounted(() => {
    if (pollTimer) clearInterval(pollTimer)
})
</script>

<style scoped>
.toolbar-card :deep(.el-card__body) {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}
.dept-input {
  width: 260px;
}
.hint {
  color: #909399;
  font-size: 13px;
}
.doc-table {
  margin-top: 16px;
}
.hidden-file-input {
  display: none;
}
</style>
