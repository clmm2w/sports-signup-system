<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useToast } from '../../../composables/useToast'
import { aiApi } from '../../../utils/api'

const { showToast } = useToast()

const aiLoading = ref(false)
const aiSaving = ref(false)
const aiKnowledge = ref([])
const aiDashboard = ref({
  stats: {},
  topUnresolved: [],
  recent: [],
  providerConfigured: false,
})
const knowledgeForm = reactive({
  id: null,
  category: '通用',
  title: '',
  keywords: '',
  content: '',
  roles: 'all',
  actionLabel: '',
  actionRoute: '',
  actionQueryJson: '',
  enabled: true,
})

const isEditingKnowledge = computed(() => knowledgeForm.id !== null)

async function loadAiAdmin() {
  aiLoading.value = true
  try {
    const [knowledgeResponse, statsResponse] = await Promise.all([
      aiApi.getKnowledge(),
      aiApi.getStats(),
    ])
    aiKnowledge.value = knowledgeResponse.data || []
    aiDashboard.value = {
      stats: {},
      topUnresolved: [],
      recent: [],
      providerConfigured: false,
      ...(statsResponse.data || {}),
    }
  } catch (error) {
    showToast(error.message || '加载AI助手配置失败，请稍后重试', 'error')
  } finally {
    aiLoading.value = false
  }
}

function resetKnowledgeForm() {
  Object.assign(knowledgeForm, {
    id: null,
    category: '通用',
    title: '',
    keywords: '',
    content: '',
    roles: 'all',
    actionLabel: '',
    actionRoute: '',
    actionQueryJson: '',
    enabled: true,
  })
}

function editKnowledge(item) {
  Object.assign(knowledgeForm, {
    id: item.id,
    category: item.category || '通用',
    title: item.title || '',
    keywords: item.keywords || '',
    content: item.content || '',
    roles: item.roles || 'all',
    actionLabel: item.actionLabel || '',
    actionRoute: item.actionRoute || '',
    actionQueryJson: item.actionQueryJson || '',
    enabled: item.enabled !== false,
  })
  document.querySelector('.knowledge-editor')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

async function saveKnowledge() {
  if (!knowledgeForm.title.trim() || !knowledgeForm.keywords.trim() || !knowledgeForm.content.trim()) {
    showToast('请完整填写标题、关键词和回答内容', 'error')
    return
  }
  aiSaving.value = true
  try {
    const payload = {
      category: knowledgeForm.category,
      title: knowledgeForm.title,
      keywords: knowledgeForm.keywords,
      content: knowledgeForm.content,
      roles: knowledgeForm.roles,
      actionLabel: knowledgeForm.actionLabel || null,
      actionRoute: knowledgeForm.actionRoute || null,
      actionQueryJson: knowledgeForm.actionQueryJson || null,
      enabled: knowledgeForm.enabled,
    }
    if (knowledgeForm.id) {
      await aiApi.updateKnowledge(knowledgeForm.id, payload)
      showToast('AI知识条目已更新', 'success')
    } else {
      await aiApi.createKnowledge(payload)
      showToast('AI知识条目已创建', 'success')
    }
    resetKnowledgeForm()
    await loadAiAdmin()
  } catch (error) {
    showToast(error.message || '保存AI知识条目失败', 'error')
  } finally {
    aiSaving.value = false
  }
}

async function removeKnowledge(item) {
  if (!window.confirm(`确定删除知识条目“${item.title}”吗？`)) return
  try {
    await aiApi.deleteKnowledge(item.id)
    showToast('AI知识条目已删除', 'success')
    if (knowledgeForm.id === item.id) resetKnowledgeForm()
    await loadAiAdmin()
  } catch (error) {
    showToast(error.message || '删除AI知识条目失败', 'error')
  }
}

function formatDateTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 16)
}

onMounted(loadAiAdmin)
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">系统管理</p>
    <h1>系统配置</h1>

    <section class="system-config-block ai-config-block">
      <div class="system-config-row">
        <div>
          <p class="section-label">AI 报名助手</p>
          <h3>运行状态与用户问题</h3>
        </div>
        <button class="btn btn-muted" type="button" :disabled="aiLoading" @click="loadAiAdmin">
          {{ aiLoading ? '刷新中…' : '刷新数据' }}
        </button>
      </div>

      <div class="ai-status-line">
        <span :class="['status-dot', { online: aiDashboard.providerConfigured }]" />
        <strong>{{ aiDashboard.providerConfigured ? 'Kimi API 已配置' : 'Kimi API 未配置' }}</strong>
        <span>
          {{ aiDashboard.providerConfigured
            ? '固定知识与复杂问题均可正常回答。'
            : '固定知识仍可回答；复杂问题需要配置后端 KIMI_API_KEY。' }}
        </span>
      </div>

      <div class="stats-grid">
        <article>
          <span>累计提问</span>
          <strong>{{ aiDashboard.stats?.totalQuestions || 0 }}</strong>
        </article>
        <article>
          <span>今日提问</span>
          <strong>{{ aiDashboard.stats?.todayQuestions || 0 }}</strong>
        </article>
        <article>
          <span>模型回答</span>
          <strong>{{ aiDashboard.stats?.aiAnswers || 0 }}</strong>
        </article>
        <article>
          <span>待补充问题</span>
          <strong>{{ aiDashboard.stats?.unresolvedQuestions || 0 }}</strong>
        </article>
        <article>
          <span>累计 Token</span>
          <strong>{{ aiDashboard.stats?.totalTokens || 0 }}</strong>
        </article>
      </div>

      <div class="unresolved-panel">
        <h4>高频未解决问题</h4>
        <div v-if="aiDashboard.topUnresolved?.length" class="unresolved-list">
          <div v-for="item in aiDashboard.topUnresolved" :key="`${item.question}-${item.lastAskedAt}`">
            <span>{{ item.question }}</span>
            <small>{{ item.askCount }} 次 · 最近 {{ formatDateTime(item.lastAskedAt) }}</small>
          </div>
        </div>
        <p v-else class="empty-copy">暂时没有待补充问题。</p>
      </div>
    </section>

    <section class="system-config-block knowledge-editor">
      <div class="system-config-row">
        <div>
          <p class="section-label">知识库维护</p>
          <h3>{{ isEditingKnowledge ? '编辑知识条目' : '新增知识条目' }}</h3>
        </div>
        <button v-if="isEditingKnowledge" class="btn btn-muted" type="button" @click="resetKnowledgeForm">取消编辑</button>
      </div>

      <div class="knowledge-form">
        <label>
          <span>分类</span>
          <input v-model="knowledgeForm.category" maxlength="50" placeholder="例如：报名流程" />
        </label>
        <label>
          <span>适用角色</span>
          <select v-model="knowledgeForm.roles">
            <option value="all">全部账号</option>
            <option value="user">报名单位</option>
            <option value="admin">系统管理员</option>
            <option value="organizer">赛事主办方</option>
            <option value="admin,organizer">管理员和主办方</option>
          </select>
        </label>
        <label class="form-wide">
          <span>问题标题</span>
          <input v-model="knowledgeForm.title" maxlength="200" placeholder="例如：报名后能否修改" />
        </label>
        <label class="form-wide">
          <span>匹配关键词（逗号分隔）</span>
          <input v-model="knowledgeForm.keywords" maxlength="1000" placeholder="修改报名,报名填错,重新提交" />
        </label>
        <label class="form-wide">
          <span>标准回答</span>
          <textarea v-model="knowledgeForm.content" rows="4" maxlength="4000" placeholder="填写准确、简短的系统操作说明" />
        </label>
        <label>
          <span>跳转按钮文字（可选）</span>
          <input v-model="knowledgeForm.actionLabel" maxlength="100" placeholder="前往运动员管理" />
        </label>
        <label>
          <span>跳转路径（可选）</span>
          <input v-model="knowledgeForm.actionRoute" maxlength="300" placeholder="/unit-detail" />
        </label>
        <label class="form-wide">
          <span>跳转参数 JSON（可选）</span>
          <input v-model="knowledgeForm.actionQueryJson" maxlength="1000" placeholder='{"tab":"athlete"}' />
        </label>
        <label class="toggle-field">
          <input v-model="knowledgeForm.enabled" type="checkbox" />
          <span>立即启用</span>
        </label>
      </div>
      <div class="form-actions">
        <button class="btn btn-primary" type="button" :disabled="aiSaving" @click="saveKnowledge">
          {{ aiSaving ? '保存中…' : (isEditingKnowledge ? '保存修改' : '新增知识') }}
        </button>
      </div>
    </section>

    <section class="system-config-block">
      <div class="system-config-row">
        <div>
          <p class="section-label">当前知识库</p>
          <h3>{{ aiKnowledge.length }} 条系统操作说明</h3>
        </div>
      </div>
      <div v-if="aiKnowledge.length" class="knowledge-list">
        <article v-for="item in aiKnowledge" :key="item.id">
          <div class="knowledge-heading">
            <div>
              <span>{{ item.category }}</span>
              <h4>{{ item.title }}</h4>
            </div>
            <em :class="{ disabled: item.enabled === false }">{{ item.enabled === false ? '已停用' : '已启用' }}</em>
          </div>
          <p>{{ item.content }}</p>
          <small>关键词：{{ item.keywords }}</small>
          <div class="knowledge-actions">
            <button type="button" @click="editKnowledge(item)">编辑</button>
            <button type="button" class="danger-link" @click="removeKnowledge(item)">删除</button>
          </div>
        </article>
      </div>
      <p v-else class="empty-copy">数据库中暂无知识条目，请先执行迁移或新增条目。</p>
    </section>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.system-config-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 1rem; }
.system-config-row { display: flex; align-items: center; justify-content: space-between; gap: 0.8rem; }
.system-config-row h3 { margin: 0; color: #0f172a; font-size: 1.02rem; }
.system-config-actions { margin-top: 0.75rem; display: inline-flex; gap: 0.5rem; flex-wrap: wrap; }
.system-config-preview { margin-top: 0.75rem; width: 190px; min-height: 88px; border: 1px solid #e5e7eb; border-radius: 8px; background: #f8fafc; padding: 0.55rem; color: #475569; display: flex; align-items: flex-start; }
.btn { border: none; border-radius: 10px; padding: 0.56rem 0.92rem; color: #fff; cursor: pointer; font-weight: 600; white-space: nowrap; }
.btn-primary { background: #2563eb; }
.btn-muted { background: #64748b; }
.btn:disabled { opacity: .6; cursor: wait; }
.section-label { margin: 0 0 .25rem; color: #64748b; font-size: .76rem; letter-spacing: .08em; text-transform: uppercase; }
.ai-config-block { background: linear-gradient(145deg, #fff, #f7faff); }
.ai-status-line { margin-top: 1rem; display: flex; align-items: center; gap: .55rem; color: #475569; font-size: .9rem; flex-wrap: wrap; }
.ai-status-line > span:last-child { color: #718096; }
.status-dot { width: 9px; height: 9px; border-radius: 50%; background: #ef4444; box-shadow: 0 0 0 4px rgba(239,68,68,.1); }
.status-dot.online { background: #16a34a; box-shadow: 0 0 0 4px rgba(22,163,74,.1); }
.stats-grid { margin-top: 1rem; display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: .65rem; }
.stats-grid article { border: 1px solid #e3e8f2; border-radius: 12px; padding: .8rem; background: rgba(255,255,255,.85); display: grid; gap: .3rem; }
.stats-grid span { color: #64748b; font-size: .78rem; }
.stats-grid strong { color: #172033; font-size: 1.35rem; }
.unresolved-panel { margin-top: 1rem; border-top: 1px solid #e6ebf3; padding-top: .9rem; }
.unresolved-panel h4 { margin: 0 0 .7rem; color: #1e293b; }
.unresolved-list { display: grid; gap: .5rem; }
.unresolved-list > div { display: flex; justify-content: space-between; gap: .8rem; padding: .65rem .75rem; border-radius: 10px; background: #fff; color: #334155; }
.unresolved-list small { color: #8490a4; white-space: nowrap; }
.empty-copy { margin: .8rem 0 0; color: #8290a5; }
.knowledge-form { margin-top: 1rem; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .8rem; }
.knowledge-form label { display: grid; gap: .38rem; color: #475569; font-size: .82rem; }
.knowledge-form input:not([type="checkbox"]), .knowledge-form select, .knowledge-form textarea { width: 100%; border: 1px solid #dce3ed; border-radius: 10px; padding: .68rem .75rem; color: #1e293b; background: #fbfcfe; font: inherit; outline: none; }
.knowledge-form input:focus, .knowledge-form select:focus, .knowledge-form textarea:focus { border-color: #7fa3ef; box-shadow: 0 0 0 3px rgba(37,99,235,.09); }
.knowledge-form textarea { resize: vertical; line-height: 1.55; }
.knowledge-form .form-wide { grid-column: 1 / -1; }
.toggle-field { display: flex !important; grid-column: 1 / -1; align-items: center; grid-template-columns: auto 1fr; }
.form-actions { margin-top: .85rem; }
.knowledge-list { margin-top: 1rem; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .75rem; }
.knowledge-list article { border: 1px solid #e0e6ef; border-radius: 13px; padding: .9rem; background: #fff; }
.knowledge-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: .7rem; }
.knowledge-heading span { color: #2563eb; font-size: .72rem; font-weight: 700; }
.knowledge-heading h4 { margin: .18rem 0 0; color: #1e293b; }
.knowledge-heading em { border-radius: 999px; padding: .25rem .5rem; color: #18723a; background: #eaf8ef; font-size: .7rem; font-style: normal; white-space: nowrap; }
.knowledge-heading em.disabled { color: #64748b; background: #eef1f5; }
.knowledge-list article > p { margin: .7rem 0; color: #475569; font-size: .86rem; line-height: 1.55; }
.knowledge-list article > small { color: #8a96a8; }
.knowledge-actions { margin-top: .75rem; display: flex; gap: .45rem; }
.knowledge-actions button { border: 0; border-radius: 8px; padding: .42rem .65rem; color: #1d4ed8; background: #eef4ff; cursor: pointer; }
.knowledge-actions .danger-link { color: #b42318; background: #fff0ef; }
@media (max-width: 900px) {
  .stats-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .knowledge-list { grid-template-columns: 1fr; }
}
@media (max-width: 620px) {
  .knowledge-form { grid-template-columns: 1fr; }
  .knowledge-form .form-wide { grid-column: auto; }
  .unresolved-list > div { align-items: flex-start; flex-direction: column; }
}
</style>
