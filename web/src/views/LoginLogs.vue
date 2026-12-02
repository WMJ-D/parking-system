<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.username" placeholder="账号" clearable style="width: 160px" @keyup.enter="search" />
      <el-select v-model="query.status" placeholder="结果" clearable style="width: 120px">
        <el-option label="成功" value="success" />
        <el-option label="失败" value="fail" />
      </el-select>
      <el-select v-model="query.action" placeholder="类型" clearable style="width: 120px">
        <el-option label="登录" value="login" />
        <el-option label="退出" value="logout" />
        <el-option label="失败" value="fail" />
      </el-select>
      <el-date-picker
        v-model="dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        style="width: 260px"
      />
      <el-button type="primary" @click="search">查询</el-button>
      <div class="grow" />
      <el-button type="primary" :loading="exporting" @click="exportLogs">
        <el-icon><Download /></el-icon>&nbsp;导出 Excel
      </el-button>
    </div>
    <el-table :data="list" stripe>
      <el-table-column prop="created_at" label="时间" width="170" />
      <el-table-column prop="username" label="账号" width="120" />
      <el-table-column label="类型" width="80">
        <template #default="{ row }">{{ actionText(row.action) }}</template>
      </el-table-column>
      <el-table-column label="结果" width="80">
        <template #default="{ row }">
          <el-tag :type="row.status === 'success' ? 'success' : 'danger'" size="small" effect="light">
            {{ row.status === 'success' ? '成功' : '失败' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="接口" min-width="180">
        <template #default="{ row }">
          <span v-if="row.method" class="method">{{ row.method }}</span>
          <span class="path">{{ row.path || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="ip" label="IP" width="140" />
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

    <el-drawer v-model="visible" title="登录日志详情" size="520px" append-to-body>
      <div v-if="detail" class="detail">
        <div class="kv"><span>时间</span><b>{{ detail.created_at }}</b></div>
        <div class="kv"><span>账号</span><b>{{ detail.username }}</b></div>
        <div class="kv"><span>用户ID</span><b>{{ detail.user_id ?? '—' }}</b></div>
        <div class="kv"><span>类型</span><b>{{ actionText(detail.action) }}</b></div>
        <div class="kv"><span>结果</span><b>{{ detail.status === 'success' ? '成功' : '失败' }}</b></div>
        <div class="kv"><span>说明</span><b>{{ detail.detail || '—' }}</b></div>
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
const dateRange = ref([])
const query = reactive({ page: 1, size: 10, username: '', status: '', action: '' })
const exporting = ref(false)
const visible = ref(false)
const detail = ref(null)

function actionText(action) {
  return { login: '登录', logout: '退出', fail: '失败' }[action] || action || ''
}

function onSizeChange() { query.page = 1; load() }
function search() { query.page = 1; load() }

function params() {
  const p = { ...query }
  if (dateRange.value && dateRange.value.length === 2) {
    p.start = dateRange.value[0]
    p.end = dateRange.value[1]
  }
  return p
}

async function load() {
  const res = await api.get('/login-logs', { params: params() })
  list.value = res.data.list
  total.value = res.data.total
}

async function openDetail(row) {
  const res = await api.get(`/login-logs/${row.id}`)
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
    const p = params()
    const qs = new URLSearchParams()
    Object.entries(p).forEach(([k, v]) => {
      if (v !== '' && v != null && k !== 'page' && k !== 'size') qs.append(k, v)
    })
    const suffix = qs.toString() ? `?${qs.toString()}` : ''
    await downloadFile(`/api/export/login-logs${suffix}`)
  } finally {
    setTimeout(() => { exporting.value = false }, 800)
  }
}

onMounted(load)
</script>

<style scoped>
.toolbar { display: flex; gap: 10px; align-items: center; margin-bottom: 14px; flex-wrap: wrap; }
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
