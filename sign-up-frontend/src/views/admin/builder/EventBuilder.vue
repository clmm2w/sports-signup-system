<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft, ArrowUp, ArrowUpRight, Check, CheckCircle2, ChevronDown, ChevronRight,
  ClipboardCheck, FileText, FileUp, History, LoaderCircle, PanelLeft, PanelRight, Paperclip, PencilLine,
  Plus, Search, Square, SquarePen, Trash2, Undo2, X
} from '@lucide/vue'
import { useAuth } from '../../../composables/useAuth'
import { countItems, projectRule, takeRegulation, projectOption, proposalDecision } from '../../../utils/eventBuilder'
import { createBuilderApi, jobId } from './builderApi'
import PlanPreview from './PlanPreview.vue'
import QuestionBox from './QuestionBox.vue'
import PlanDialog from './PlanDialog.vue'
import './builder.css'

const props = defineProps({ v2: Boolean })
const builderApi = createBuilderApi(props.v2)
const route = useRoute()
const router = useRouter()
const { currentUser } = useAuth()
const organizer = computed(() => currentUser.value?.role === 'organizer')
const back = computed(() => organizer.value ? '/admin/org-event' : '/admin/event')
const nickname = computed(() => currentUser.value?.nickname || currentUser.value?.username || '用户')
const width = ref(window.innerWidth)
const compact = computed(() => width.value < 1050)
const sidebar = ref(width.value >= 1050)
const preview = ref(false)
const previewRef = ref(null)
const list = ref([])
const filter = ref('')
const onlineModel = ref(false)
const modelEnabled = ref(false)
const serviceReady = ref(false)
const readOnly = ref(false)
const elapsed = ref(0)
let ticker
const recent = computed(() => list.value.filter(d => d.title.toLowerCase().includes(filter.value.trim().toLowerCase())))
const draft = ref(null)
const plan = computed(() => draft.value?.plan)
const committed = computed(() => !!draft.value?.eventId)
const target = ref(null)
const modalError = ref('')
const message = ref('')
const upload = ref(null)
const input = ref(null)
const fileChooser = ref(null)
const scroller = ref(null)
const drag = ref(false)
const steps = ref([])
const liveText = ref('')
const error = ref('')
const active = ref('')
const pending = computed(() => !!active.value)
const cancellable = computed(() => ['upload','turn','recheck'].includes(active.value))
const fresh = computed(() => !draft.value && !pending.value)
const selection = ref(null)
const questions = computed(() => selection.value ? [selection.value] : draft.value?.check.pending || [])
const pausedDecision = computed(() => draft.value?.questions.find(q =>
  ['required', 'wait'].includes(plan.value.answers[q.id]) && selection.value?.id !== q.id))
const proposedChoices = computed(() => selection.value ? {} : draft.value?.history.at(-1)?.proposedChoices || {})
const headlines = computed(() => {
  if (!draft.value) return []
  const { check, suggestions, incomplete } = draft.value
  const notes = check.pending.some(q => q.id === 'years')
    ? ['原文的年份可能有误，请核对待确认规则中的日期。'] : []
  if (!incomplete) notes.push(...suggestions.filter(t => !t.startsWith('仅写日期时')))
  return notes.slice(0, 2)
})
function recordLabel(turn, index) {
  if (turn.origin === 'UNAVAILABLE') return index === 0 ? '规程分析未完成' : 'AI 暂不可用'
  if (turn.origin === 'BLOCKED') return '未通过校验，草稿未变'
  if (turn.origin === 'RECHECK') return '已重新核对原文'
  if (index === 0) return '查看规程分析过程'
  if (turn.origin === 'KIMI') return props.v2 ? '查看 Kimi 处理过程' : 'Kimi · 已核对草稿'
  return '查看处理过程'
}
const proposal = computed(() => draft.value?.pendingChange)
const cannotCreate = computed(() => !!(proposal.value || draft.value?.check.errors.length || draft.value?.check.pending.length))
const intro = ref(false)
let controller, job
let disposed = false

async function refresh() {
  try {
    const { data } = await builderApi.recent()
    list.value = data.drafts
    onlineModel.value = data.model
    modelEnabled.value = data.modelEnabled ?? data.model
    serviceReady.value = true
  } catch (e) {
    serviceReady.value = false
    error.value = e.message || '对话列表加载失败'
  }
}
function resize() {
  const wasCompact = compact.value
  width.value = window.innerWidth
  if (!wasCompact && compact.value) { sidebar.value = false; preview.value = false }
}
onMounted(async () => {
  window.addEventListener('resize', resize)
  const carry = !props.v2 && takeRegulation(currentUser.value?.id)
  if (carry && !route.query.draft) {
    message.value = carry.prompt
    attach(carry.file)
    resizeInput()
  }
  await refresh()
  if (typeof route.query.draft === 'string' && /^[\da-f-]{36}$/.test(route.query.draft)) await open(route.query.draft)
  else input.value?.focus()
})
onBeforeUnmount(() => {
  disposed = true
  clearInterval(ticker)
  window.removeEventListener('resize', resize)
  if (cancellable.value) stop()
})

async function scroll(end = true) {
  await nextTick()
  if (scroller.value) scroller.value.scrollTop = end ? scroller.value.scrollHeight : 0
}
function remember(id) {
  router.replace({ name: props.v2 ? 'event-builder-v2' : 'event-builder', query: id ? { draft: id } : {} })
}
function reset() {
  if (pending.value) return
  draft.value = null
  readOnly.value = false
  message.value = ''
  upload.value = null
  selection.value = null
  preview.value = false
  error.value = ''
  intro.value = false
  if (compact.value) sidebar.value = false
  remember()
  nextTick(() => input.value?.focus())
}
async function open(id) {
  if (pending.value) return
  active.value = 'load'
  error.value = ''
  if (compact.value) sidebar.value = false
  try {
    draft.value = (await builderApi.get(id)).data
    readOnly.value = false
    selection.value = null
    message.value = ''
    upload.value = null
    preview.value = !compact.value
    if (width.value < 1320) sidebar.value = false
    remember(id)
    await scroll(draft.value.history.length > 1 || committed.value)
  } catch (e) { error.value = e.message } finally { active.value = '' }
}
function enterEvent() {
  router.push({ path: back.value, query: { eventId: draft.value.eventId, fromBuilder: '1' } })
}
function attach(file) {
  drag.value = false
  if (!file || pending.value || draft.value) return
  if (!/\.(pdf|docx?)$/i.test(file.name) || !file.size || file.size > 12 * 1024 * 1024) {
    error.value = '请上传 12 MB 以内的 PDF、DOC 或 DOCX 文件。'
    return
  }
  error.value = ''
  upload.value = file
  intro.value = false
  input.value?.focus()
}
function choose(event) {
  attach(event.target.files?.[0])
  event.target.value = ''
}
function showPreview(code, sources = false) {
  preview.value = true
  if (compact.value) sidebar.value = false
  nextTick(() => {
    if (sources) previewRef.value?.showSources()
    else previewRef.value?.openProject(code)
  })
}
function ask(question) {
  selection.value = question || null
  if (compact.value) preview.value = false
  scroll()
}
function stop() {
  if (!cancellable.value) return
  builderApi.stop(job).catch(() => {})
  controller?.abort()
}
async function run(kind, endpoint, body, text) {
  if (pending.value) return
  const inModal = target.value !== null && kind === 'turn'
  if (!inModal) target.value = null
  if (kind === 'commit' && compact.value) preview.value = false
  modalError.value = ''
  active.value = kind
  error.value = ''
  liveText.value = text
  steps.value = []
  job = kind === 'commit' ? null : jobId()
  controller = new AbortController()
  elapsed.value = 0
  const started = Date.now()
  ticker = setInterval(() => { elapsed.value = Math.floor((Date.now() - started) / 1000) }, 1000)
  scroll()
  try {
    const next = await builderApi.run({
      endpoint, body, job, signal: controller.signal,
      onStep: step => { steps.value.push(step); scroll() }
    })
    if (disposed) return
    draft.value = next
    target.value = null
    if (body.edits?.[0]?.field === 'addProject') {
      await nextTick()
      const code = body.edits[0].code
      showPreview(code)
      target.value = code
    }
    if (kind === 'upload') {
      preview.value = !compact.value
      if (width.value < 1320) sidebar.value = false
      upload.value = null
      remember(next.id)
    }
    selection.value = null
    await refresh()
  } catch (e) {
    const detail = e.name === 'AbortError' ? '已请求停止。如已进入保存步骤，请重开草稿核对。' : (e.message || '本次处理未完成，请重试。')
    if (inModal) modalError.value = detail
    else error.value = detail
    if (kind === 'upload' && !message.value) message.value = body.get('message') || ''
    if (kind === 'turn' && !message.value && !body.edits?.length && !body.undo) message.value = text
    if (kind === 'commit') {
      try {
        const current = (await builderApi.get(draft.value.id)).data
        if (current.eventId) { draft.value = current; error.value = ''; await refresh() }
      } catch { /* keep the original error */ }
    }
  } finally {
    clearInterval(ticker)
    active.value = ''
    resizeInput()
    await scroll(kind !== 'upload')
  }
}
async function send() {
  if (pending.value) return
  const value = message.value.trim()
  if (!draft.value) {
    if (!upload.value) {
      intro.value = true
      fileChooser.value.click()
      return
    }
    if (!serviceReady.value || (modelEnabled.value && !onlineModel.value)) {
      await refresh()
      if (!serviceReady.value || (modelEnabled.value && !onlineModel.value)) {
        error.value = '建赛服务未就绪，未发送文件。请稍后重试或联系管理员。'
        return
      }
    }
    const data = new FormData()
    data.append('file', upload.value)
    data.append('message', value)
    message.value = ''
    return run('upload', '/analyze', data, value || '这场比赛能建吗？请帮我核对规程。')
  }
  if (!value) return
  message.value = ''
  return turn({ message: value, readOnly: readOnly.value })
}
function recheck() {
  if (!draft.value || committed.value || pending.value) return
  run('recheck', '/' + draft.value.id + '/recheck', { revision: draft.value.revision }, '重新核对原规程')
}
function turn(body) {
  if (pending.value || committed.value) return
  return run('turn', '/' + draft.value.id + '/turn', { undo: false, readOnly: false, edits: [], ...body, revision: draft.value.revision }, body.message)
}
function commit(body) {
  if (cannotCreate.value || committed.value) return
  return run('commit', '/' + draft.value.id + '/commit', { ...body, revision: draft.value.revision }, '确认配置，创建并提交审核')
}
async function remove() {
  target.value = null
  try {
    await builderApi.remove(draft.value)
    reset()
    await refresh()
  } catch (e) { preview.value = false; error.value = e.message }
}
function resizeInput() {
  nextTick(() => {
    if (!input.value) return
    input.value.style.height = 'auto'
    input.value.style.height = Math.min(156, input.value.scrollHeight) + 'px'
  })
}
function key(event) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
    event.preventDefault()
    send()
  }
}
function escape() {
  if (target.value !== null) return
  if (compact.value && (sidebar.value || preview.value)) { sidebar.value = false; preview.value = false }
  else if (cancellable.value) stop()
}
</script>

<template>
  <div class="event-builder" :class="{ 'side-open': preview && draft, 'nav-open': sidebar }"
    @keydown.esc="escape" @dragover.prevent="drag = fresh && $event.dataTransfer.types.includes('Files')"
    @drop.prevent="attach($event.dataTransfer.files[0])">
    <input hidden ref="fileChooser" type="file" accept=".doc,.docx,.pdf" aria-label="选择赛事规程" @change="choose" />
    <div v-if="drag" class="drop-target" @dragleave.self="drag = false">
      <FileUp :size="36" /><strong>松开上传规程</strong>
    </div>
    <button v-if="compact && (sidebar || preview)" class="shade" aria-label="返回对话" @click="sidebar = preview = false"></button>
    <aside v-if="sidebar" class="conversations">
      <header>
        <button class="back" @click="router.push(back)"><ArrowLeft :size="17" /> 赛事管理</button>
        <button class="tool" aria-label="收起侧栏" @click="sidebar = false"><PanelLeft /></button>
      </header>
      <button class="new-chat" :disabled="pending" @click="reset"><SquarePen :size="18" /> 新建对话</button>
      <label class="history-search"><Search :size="16" /><input type="search" placeholder="搜索赛事" v-model="filter" /></label>
      <div class="list-heading"><History :size="14" /> 最近对话</div>
      <nav aria-label="历史对话">
        <button v-for="item in recent" :key="item.id" :class="{ current: item.id === draft?.id }"
          :title="item.title + ' · ' + item.updatedAt.replace('T',' ').slice(0,16)" :disabled="pending" @click="open(item.id)">
          <span>{{ item.title }}</span>
          <CheckCircle2 v-if="item.eventId" :size="14" aria-label="已创建" />
        </button>
        <p v-if="!recent.length">{{ filter ? '没有找到相关赛事' : '还没有对话' }}</p>
      </nav>
      <div class="identity"><span>{{ nickname.slice(0, 1) }}</span><strong>{{ nickname }}</strong>
        <small>{{ organizer ? '编排员' : '管理员' }}</small>
      </div>
    </aside>

    <main :class="{ fresh }">
      <header class="chat-head">
        <button v-if="!sidebar" class="tool" aria-label="展开侧栏" @click="sidebar = true"><PanelLeft /></button>
        <strong>{{ draft?.plan.name || (v2 ? 'AI 建赛' : 'AI 创建赛事') }}</strong>
        <span v-if="v2" class="agent-version">V2</span>
        <span v-if="draft" class="draft-label">{{ committed ? '已创建' : '草稿' }}</span>
        <div v-if="draft" class="head-tools">
          <button v-if="!committed && draft.canUndo" class="tool" :disabled="pending" aria-label="撤销上次修改" title="撤销上次修改" @click="turn({ undo: true, message: '撤销上次修改' })"><Undo2 /></button>
          <button v-if="!committed" class="tool delete" :disabled="pending" aria-label="删除草稿" title="删除草稿" @click="target = 'delete'"><Trash2 /></button>
          <button class="tool" :class="{ on: preview }" aria-label="切换配置预览" title="配置预览" @click="preview = !preview"><PanelRight /></button>
        </div>
        <button v-else-if="!sidebar" class="back" @click="router.push(back)">赛事管理 <ArrowUpRight :size="15" /></button>
      </header>

      <div v-if="fresh" class="welcome">
        <svg class="mat" viewBox="0 0 84 60" fill="none" aria-hidden="true">
          <path d="m4 32 38 18 38-18v7L42 58 4 39z" fill="#c1d6fd"/>
          <path d="M4 27 42 8l38 19-38 19z" fill="#2867e9"/>
          <path d="m17 27 25-12.5L67 27 42 39.5z" stroke="white" stroke-width="1.7"/>
          <path d="m36 27 6-3 6 3-6 3z" fill="white"/>
          <path d="m65 2 1.9 6.1L73 10l-6.1 1.9L65 18l-1.9-6.1L57 10l6.1-1.9z" fill="#2867e9"/>
        </svg>
        <h1>{{ v2 ? '这场比赛能直接建吗？' : '准备办一场什么比赛？' }}</h1>
        <p v-if="v2">上传跆拳道规程，Kimi 会查项目库、试配报名规则，并列出需要你决定的事。</p>
        <p v-else>上传跆拳道规程，一起核对报名规则、配置项目和级别。</p>
      </div>
      <div v-else ref="scroller" class="thread">
        <div class="conversation">
          <template v-if="draft">
            <article v-for="(turnItem, i) in draft.history" :key="draft.id + '-' + i">
              <div class="user-post">
                <button v-if="i === 0" class="attachment" @click="showPreview(null, true)">
                  <FileText :size="20"/><span>{{ draft.fileName }}</span><ArrowUpRight :size="14"/>
                </button>
                <p>{{ turnItem.user }}</p>
              </div>
              <details class="run-record" v-if="turnItem.steps?.length">
                <summary :class="{ interrupted: ['BLOCKED', 'UNAVAILABLE'].includes(turnItem.origin) }">
                  <Check v-if="!['BLOCKED', 'UNAVAILABLE'].includes(turnItem.origin)" :size="15" />
                  {{ recordLabel(turnItem, i) }}<ChevronRight :size="14"/>
                </summary>
                <div v-for="(step, n) in turnItem.steps" :key="n">{{ step }}</div>
              </details>
              <div class="answer">
                <template v-for="(line, n) of turnItem.assistant.split('\n')" :key="n">
                  <blockquote v-if="line.startsWith('〔')">{{ line }}</blockquote>
                  <p v-else-if="i === 0 && n === 0 && line.includes('。')"><strong>{{ line.slice(0, line.indexOf('。') + 1) }}</strong>{{ line.slice(line.indexOf('。') + 1) }}</p>
                  <p v-else>{{ line }}</p>
                </template>
              </div>
              <div v-if="i === 0 && plan.projects.length" class="project-card">
                <header><strong>当前项目配置</strong><span>{{ plan.projects.length }} 项</span></header>
                <button v-for="p in plan.projects" :key="p.code" @click="showPreview(p.code)">
                  <span>{{ projectOption(p.code, draft.projectOptions).title }}</span>
                  <span>{{ countItems(p) }} 项</span>
                  <span>{{ projectRule(p, draft.check.pending, plan.answers, draft.projectOptions) }}</span>
                  <ChevronRight :size="15"/>
                </button>
              </div>
              <div v-if="i === 0" class="analysis-links">
                <button class="link" @click="showPreview(null, true)">查看原文依据 <ArrowUpRight :size="14"/></button>
                <button v-if="onlineModel && !committed" class="link" :disabled="pending" @click="recheck"
                  title="让 Kimi 重读原文，保留当前设置并列出差异">重新核对</button>
                <span>{{ draft.analysisMode }}</span>
              </div>
              <div v-if="i === 0 && headlines.length" class="highlights">
                <p v-for="note of headlines" :key="note">{{ note }}</p>
              </div>
              <details v-if="i === 0 && draft.manual.length" class="manual">
                <summary><ClipboardCheck :size="16" /> {{ draft.manual.length }} 项需人工核对 <ChevronDown :size="14" /></summary>
                <ul><li v-for="m in draft.manual" :key="m">{{ m }}</li></ul>
              </details>
              <details v-if="turnItem.changes?.length" class="changes" :open="i === draft.history.length - 1 && !committed">
                <summary>{{ turnItem.changes.length }} 处变更 <ChevronDown :size="14" /></summary>
                <div v-for="(change, j) in turnItem.changes" :key="j">
                  <span>{{ change.split(' → ')[0] }}</span>
                  <strong v-if="change.includes(' → ')"> → {{ change.split(' → ').slice(1).join(' → ') }}</strong>
                </div>
              </details>
            </article>
            <section v-if="!committed" v-show="!pending">
              <section v-if="proposal" class="clarify proposal" aria-label="待采纳的修改" :key="proposal.id">
                <div class="question-nav"><PencilLine :size="16" /><strong>核对修改</strong><span class="caption">尚未应用</span></div>
                <ul><li v-for="(change, i) in proposal.changes" :key="i">{{ change }}</li></ul>
                <details v-if="proposal.requestText || proposal.evidence?.length">
                  <summary>查看修改依据</summary>
                  <p v-if="proposal.requestText">{{ proposal.requestText }}</p>
                  <template v-for="quote in new Set(proposal.evidence)" :key="quote">
                    <p v-if="quote !== proposal.requestText">引用「{{ quote }}」</p>
                  </template>
                </details>
                <div class="next-actions">
                  <button class="primary" :disabled="pending" @click="turn(proposalDecision(proposal.id, true))">采纳修改</button>
                  <button class="secondary" :disabled="pending" @click="turn(proposalDecision(proposal.id, false))">放弃修改</button>
                </div>
              </section>
              <section v-else-if="draft.check.errors.length" class="alert">
                <strong>创建前请补齐或核对以下信息</strong>
                <ul><li v-for="problem in draft.check.errors" :key="problem">{{ problem }}</li></ul>
                <button v-if="draft.incomplete && onlineModel" class="link" @click="recheck">重新核对规程</button>
                <button v-if="pausedDecision" class="link" :disabled="pending" @click="ask(pausedDecision)">调整暂停创建的选择</button>
                <button v-if="draft.check.errors.some(e => /请补充|日期、时刻|报名开始/.test(e))" class="link"
                  @click="target = 'basic'">编辑基本信息</button>
                <button v-for="topic in draft.check.unmetAutomation" :key="topic" class="link" :disabled="pending"
                  @click="turn({ message: topic + '改由人工核对', edits: [{ field: 'automation', group: topic, value: 'manual' }] })">
                  {{ topic }}改由人工核对
                </button>
              </section>
              <p v-for="w in draft.check.warnings" :key="w" class="warning">{{ w }}</p>
              <QuestionBox v-if="questions.length && !proposal" :key="draft.id + ':' + draft.revision" :questions="questions" :proposed="proposedChoices" :busy="pending" @confirm="turn" />
              <div v-else-if="!preview" class="next-actions">
                <button class="secondary" @click="showPreview(null)">查看全部配置</button>
                <button v-if="!cannotCreate" class="primary" @click="target = 'commit'">确认创建</button>
              </div>
            </section>
            <section v-if="committed" class="completed">
              <CheckCircle2 :size="21" />
              <div><strong>赛事已创建并提交审核</strong><p>编号 {{ draft.eventId }} · 创建时已核对 {{ plan.projects.reduce((n,p) => n + countItems(p), 0) }} 个级别及原始规程。</p>
                <button class="link" @click="enterEvent">进入赛事管理 <ArrowUpRight :size="15" /></button>
              </div>
            </section>
          </template>
          <div v-if="pending" class="activity" :class="{ 'agent-steps': v2 }" role="status" aria-live="polite">
            <div v-if="liveText && active !== 'load'" class="user-post"><p>{{ liveText }}</p></div>
            <div v-for="(step, n) in steps.slice(0, -1)" :key="n"><Check :size="15" />{{ step }}</div>
            <div><LoaderCircle class="spinner" :size="16" />{{ steps.at(-1) || (active === 'commit' ? '正在提交赛事' : active === 'load' ? '正在打开对话' : '正在核对') }}
              <span v-if="elapsed && active !== 'load'" class="caption">{{ elapsed }} 秒</span>
            </div>
          </div>
        </div>
      </div>

      <div class="composer-wrap">
        <div v-if="error" class="chat-error" role="alert">
          <span>{{ error }}</span>
          <button v-if="draft && !pending" class="link" @click="open(draft.id)">刷新</button>
          <button class="tool" @click="error = ''" aria-label="关闭提示"><X/></button>
        </div>
        <button v-if="committed" class="secondary" @click="reset"><Plus :size="16" /> 新建对话</button>
        <div v-else class="composer">
          <div v-if="upload" class="attachment"><FileText :size="18"/><span>{{ upload.name }}</span>
            <button class="tool" :disabled="pending" aria-label="移除附件" @click="upload = null"><X /></button>
          </div>
          <textarea ref="input" v-model="message" rows="1" maxlength="2000" aria-label="输入要求"
            :placeholder="!onlineModel ? '查找规程原文，修改请在预览中操作' : fresh ? '这场比赛能建吗？帮我按规程配置…' : readOnly ? '仅提问，不会修改草稿…' : '继续提问，或告诉我需要修改的地方…'"
            @input="resizeInput" @keydown="key" @paste="attach($event.clipboardData?.files?.[0])" />
          <div class="composer-tools">
            <button v-if="!draft" class="attach" :disabled="pending" @click="fileChooser.click()"><Paperclip :size="16" /> 上传规程</button>
            <button v-else class="tool" :disabled="pending" @click="reset" aria-label="上传另一份规程，开启新对话" title="开启新对话"><Plus /></button>
            <button v-if="draft" class="caption source-action" @click="showPreview(null, true)"><FileText :size="14"/> 规程</button>
            <label v-if="draft && onlineModel" class="only-ask" title="本轮只答疑，禁止更改草稿">
              <input type="checkbox" v-model="readOnly" :disabled="pending" />仅提问
            </label>
            <span v-if="draft" class="saved">{{ pending ? '处理中' : '草稿已保存' }}</span>
            <button v-if="cancellable" class="send" aria-label="停止" @click="stop"><Square :size="13" fill="currentColor" /></button>
            <button v-else class="send" :disabled="pending || (!message.trim() && !upload)" aria-label="发送" @click="send"><ArrowUp :size="19" /></button>
          </div>
        </div>
        <p v-if="fresh" class="format-note">{{ intro ? '请先选择规程文件，已有的要求会随文件一起发送。' : '支持 PDF、DOC、DOCX · 最大 12 MB · 可拖放文件' }}</p>
        <p v-if="fresh && onlineModel" class="format-note">规程正文会脱敏后发给 Kimi。请先移除名单、证件和收款信息。</p>
        <p v-else-if="fresh && serviceReady" class="format-note">{{ modelEnabled ? 'Kimi 暂不可用，文件不会发送。' : '本地预填模式，报名规则需手动配置。' }}</p>
      </div>
    </main>
    <aside v-if="draft && preview" class="plan-pane">
      <PlanPreview ref="previewRef" :v2="v2" :draft="draft" :disabled="pending" @close="preview = false" @edit="target = $event"
        @confirm="target = 'commit'" @open="enterEvent" @questions="ask" />
    </aside>
    <PlanDialog v-if="target !== null && draft" :target="target" :draft="draft" :busy="pending" :submit-error="modalError"
      @cancel="target = null; modalError = ''" @edit="turn" @commit="commit" @delete="remove" />
  </div>
</template>
