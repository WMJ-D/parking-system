<template>
  <div class="page-card">
    <div class="toolbar">
      <div class="grow" />
      <el-button type="primary" :loading="exporting" @click="exportLogs">
        <el-icon><Download /></el-icon>&nbsp;导出 Excel
      </el-button>
    </div>
    <el-table :data="list" stripe>
      <el-table-column prop="created_at" label="时间" width="170" />
      <el-table-column prop="username" label="操作人" width="110" />
      <el-table-column prop="action" label="操作" width="140" />
      <el-table-column label="接口" min-width="240">
        <template #default="{ row }">
          <span v-if="row.method" class="method">{{ row.method }}</span>
          <span class="path">{{ row.path || row.detail || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="结果" width="90">
        <template #default="{ row }">
          <el-tag v-if="row.status || row.response_code" size="small" effect="light"
            :type="isOk(row) ? 'success' : 'danger'">
            {{ row.response_code || (isOk(row) ? '成功' : '失败') }}
          </el-tag>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column label="耗时" width="80">
        <template #default="{ row }">{{ row.duration_ms != null ? row.duration_ms + 'ms' : '—' }}</template>
      </el-table-column>
      <el-table-column label="" width="80" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination class="pager" layout="total, sizes, prev, pager, next" :total="total"
      :page-sizes="[10, 20, 50, 100]"
      v-model:page-size="query.size" v-model:current-page="query.page"
      @size-change="onSizeChange" @current-change="load" />

    <el-drawer v-model="visible" title="操作日志详情" size="520px" append-to-body>
      <div v-if="detail" class="detail">
        <div class="kv"><span>时间</span><b>{{ detail.created_at }}</b></div>
        <div class="kv"><span>操作人</span><b>{{ detail.username }}</b></div>
        <div class="kv"><span>操作</span><b>{{ detail.action }}</b></div>
        <div class="kv"><span>摘要</span><b>{{ detail.detail || '—' }}</b></div>
        <div class="kv"><span>方法 / 路径</span><b>{{ detail.method || '—' }} {{ detail.path || '' }}</b></div>
        <div class="kv"><span>查询参数</span><b>{{ detail.query_string || '—' }}</b></div>
        <div class="kv"><span>HTTP 状态</span><b>{{ detail.response_code ?? '—' }}</b></div>
        <div class="kv"><span>耗时</span><b>{{ detail.duration_ms != null ? detail.duration_ms + ' ms' : '—' }}</b></div>
        <div class="kv"><span>IP</span><b>{{ detail.ip || '—' }}</b></div>
        <div class="kv"><span>浏览器</span><b class="ua">{{ detail.user_agent || '—' }}</b></div>
        <div class="block">
          <div class="block-title">请求参数</div>
          <pre>{{ pretty(detail.request_body) }}</pre>
        </div>
        <div class="block">
          <div class="block-title">响应内容</div>
          <pre>{{ pretty(detail.response_body) }}</pre>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import api, { downloadFile } from '../api'

const list = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 10 })
const exporting = ref(false)
const visible = ref(false)
const detail = ref(null)

function isOk(row) {
  if (row.status === 'fail') return false
  if (row.status === 'success') return true
  return !(row.response_code >= 400)
}

function onSizeChange() { query.page = 1; load() }

async function load() {
  const res = await api.get('/logs', { params: query })
  list.value = res.data.list
  total.value = res.data.total
}

async function openDetail(row) {
  const res = await api.get(`/logs/${row.id}`)
  if (res.code !== 0) return ElMessage.error(res.msg || '加载失败')
  detail.value = res.data
  visible.value = true
}

function pretty(raw) {
  if (!raw) return '（无）'
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch (e) {
    return String(raw)
  }
}

async function exportLogs() {
  exporting.value = true
  try {
    await downloadFile('/api/export/logs')
  } finally {
    setTimeout(() => { exporting.value = false }, 800)
  }
}

onMounted(load)
</script>

<style scoped>
.toolbar { display: flex; margin-bottom: 12px; }
.grow { flex: 1; }
.pager { margin-top: 14px; justify-content: flex-end; }
.method {
  display: inline-block; min-width: 42px; margin-right: 6px;
  font-size: 11px; font-weight: 700; color: var(--primary);
}
.path { font-family: ui-monospace, Consolas, monospace; font-size: 12px; color: var(--text-2); }
.detail .kv { display: flex; gap: 12px; padding: 8px 0; border-bottom: 1px solid var(--border-soft); font-size: 13px; }
.detail .kv span { width: 88px; color: var(--text-3); flex: none; }
.detail .kv b { color: var(--text); font-weight: 600; word-break: break-all; }
.ua { font-weight: 400 !important; color: var(--text-2) !important; }
.block { margin-top: 16px; }
.block-title { font-size: 13px; font-weight: 700; margin-bottom: 8px; }
pre {
  margin: 0; padding: 12px; border-radius: 10px; background: var(--input-bg);
  font-size: 12px; line-height: 1.55; white-space: pre-wrap; word-break: break-all;
  max-height: 280px; overflow: auto;
}
</style>
