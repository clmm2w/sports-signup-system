<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { CalendarDays, MapPin, ChevronRight, FileSearch, PencilLine, X, ListFilter, ArrowUpRight, Check, Download, Plus } from '@lucide/vue'
import { createBuilderApi } from './builderApi'
import { asText, availableProjectCodes, projectOption, countItems, projectRule, entryPolicyText } from '../../../utils/eventBuilder'
const props = defineProps({ draft: Object, disabled: Boolean, v2: Boolean })
const builderApi = createBuilderApi(props.v2)
const emit = defineEmits(['edit', 'close', 'confirm', 'questions', 'open'])
const mode = ref('preview')
const filter = ref('')
const selected = ref(null)
const downloading = ref(false)
const downloadError = ref('')
const content = ref(null)
const plan = computed(() => props.draft.plan)
const sources = computed(() => props.draft.sources.filter(s => (s.label + s.quote + s.location)
  .replace(/\s/g, '').toLowerCase().includes(filter.value.replace(/\s/g, '').toLowerCase())))
const ready = computed(() => !(props.draft.pendingChange || props.draft.check.errors.length || props.draft.check.pending.length))

watch(() => props.draft.id, () => {
  mode.value = 'preview'
  filter.value = ''
  selected.value = null
  downloadError.value = ''
  nextTick(() => content.value?.scrollTo(0, 0))
})

async function download() {
  downloading.value = true
  downloadError.value = ''
  try { await builderApi.source(props.draft) }
  catch (e) { downloadError.value = e.message || '无法读取原始规程。' }
  finally { downloading.value = false }
}

function showSources(label) {
  mode.value = 'sources'
  filter.value = label || ''
}
function openProject(code) {
  mode.value = 'preview'
  selected.value = code
  nextTick(() => {
    if (code == null) content.value?.scrollTo(0, 0)
    else content.value?.querySelector('.fold[aria-expanded="true"]')?.scrollIntoView({ block: 'start' })
  })
}
defineExpose({ showSources, openProject })
</script>

<template>
  <header class="side-head">
    <button :class="{ active: mode === 'preview' }" @click="mode = 'preview'">配置预览</button>
    <button :class="{ active: mode === 'sources' }" @click="showSources()"><FileSearch :size="15" /> 原文依据</button>
    <button class="tool close-side" aria-label="收起预览" @click="emit('close')"><X /></button>
  </header>
  <div v-if="mode === 'preview'" class="side-body" ref="content">
    <section class="facts">
      <h2>{{ plan.name || '待补充赛事名称' }}</h2>
      <div><MapPin :size="15" />{{ plan.location || '地点待补充' }}</div>
      <div><CalendarDays :size="15" />{{ plan.gameStart.slice(0,10) }} 至 {{ plan.gameEnd.slice(0,10) }}</div>
      <dl>
        <dt>主办单位</dt><dd>{{ plan.host || '未填写' }}</dd>
        <dt>联系方式</dt><dd>{{ plan.contact || '未填写' }}</dd>
        <dt>报名开始</dt><dd>{{ plan.signupStart.replace('T',' ') || '未填写' }}</dd>
        <dt>报名截止</dt><dd>{{ plan.signupEnd.replace('T',' ') || '未填写' }}<span v-if="draft.check.pending.some(q => q.id === 'deadline')">（待确认）</span></dd>
        <dt>报名人数</dt><dd>{{ entryPolicyText(plan, draft.check.pending) }}</dd>
      </dl>
      <button v-if="!draft.eventId" class="secondary" :disabled="disabled" @click="emit('edit', 'basic')"><PencilLine :size="14" /> 编辑基本信息</button>
    </section>
    <section class="plan-projects">
      <h3>竞赛项目 <span>{{ plan.projects.length }}</span></h3>
      <div v-for="p in plan.projects" :key="p.code" class="plan-project">
        <button class="fold" :aria-expanded="selected === p.code" @click="selected === p.code ? selected = null : openProject(p.code)">
          <ChevronRight :size="16" :class="{ expanded: selected === p.code }" />
          <strong>{{ projectOption(p.code, draft.projectOptions).title }}</strong>
          <span>{{ p.groups.length }} 组 · {{ countItems(p) }} 项</span>
        </button>
        <div v-if="selected === p.code" class="plan-project-content">
          <button v-if="!draft.eventId" class="secondary" :disabled="disabled" @click="emit('edit', p.code)"><PencilLine :size="14" /> 编辑{{ projectOption(p.code, draft.projectOptions).title }}</button>
          <p>{{ projectRule(p, draft.check.pending, plan.answers, draft.projectOptions) }}</p>
          <p v-if="p.points.length">前 {{ p.points.length }} 名积分 {{ asText(p.points) }}</p>
          <div v-for="g of p.groups" :key="g.name" class="group-preview">
            <div><strong>{{ g.name }}</strong><span>{{ g.start }} 至 {{ g.end }}</span></div>
            <p v-if="g.male.length"><b class="male">男</b>{{ asText(g.male) }} {{ g.maleTeams ? ' · 每单位限 ' + g.maleTeams + ' 队' : '' }}</p>
            <p v-if="g.female.length"><b class="female">女</b>{{ asText(g.female) }} {{ g.femaleTeams ? ' · 每单位限 ' + g.femaleTeams + ' 队' : '' }}</p>
            <p v-if="g.shared?.length">{{ projectOption(p.code, draft.projectOptions).sharedLabel || '不限性别' }} · {{ asText(g.shared) }}</p>
          </div>
        </div>
      </div>
      <button v-if="!draft.eventId && availableProjectCodes(draft).length" class="link add-project" :disabled="disabled"
        @click="emit('edit', 'add')"><Plus :size="15" /> 补充竞赛项目</button>
    </section>
    <section v-if="draft.check.errors.length" class="invalid">
      <h3>需处理的问题</h3>
      <ul><li v-for="e in draft.check.errors" :key="e">{{ e }}</li></ul>
    </section>
    <section v-if="draft.questions.length" class="decisions">
      <h3>规则确认</h3>
      <details v-for="q in draft.questions" :key="q.id">
        <summary>{{ q.title }}</summary>
        <p v-if="draft.check.pending.some(item => item.id === q.id)">尚未确认</p>
        <p v-else>{{ q.choices.find(c => c.key === plan.answers[q.id])?.label || (plan.answers[q.id] ? '手动设置' : '尚未确认') }}</p>
        <button v-if="!draft.eventId" class="link" :disabled="disabled || !!draft.pendingChange" @click="emit('questions', q)">调整选择</button>
      </details>
    </section>
    <section v-if="draft.manual.length || draft.check.warnings.length">
      <h3>人工审核</h3>
      <ul><li v-for="item in new Set([...draft.manual, ...draft.check.warnings])" :key="item">{{ item }}</li></ul>
      <button v-if="!draft.eventId" class="link" :disabled="disabled" @click="emit('edit', 'basic')">
        {{ plan.reviewNote ? '修改补充说明' : '补充审核说明' }}
      </button>
    </section>
    <section v-if="draft.suggestions.length">
      <h3>配置说明</h3>
      <ul><li v-for="item in draft.suggestions" :key="item">{{ item }}</li></ul>
    </section>
  </div>
  <div v-else class="side-body">
    <div class="source-search"><ListFilter :size="16" /><input v-model="filter" placeholder="查找条款、级别或页码" type="search" aria-label="搜索原文依据" /></div>
    <p class="caption">{{ draft.fileName }} · {{ sources.length }} 条摘录</p>
    <button class="link" :disabled="downloading" @click="download"><Download :size="15" />{{ downloading ? '读取中…' : '下载原始规程' }}</button>
    <details v-if="draft.coverage?.length" class="coverage" :open="!!draft.incomplete">
      <summary>规程读取范围</summary>
      <div v-for="part in draft.coverage" :key="part.range">
        <strong>{{ part.range }}</strong>
        <p>项目表{{ part.projects ? '已读取' : '未读完' }} · 报名规则{{ part.rules ? '已读取' : '未读完' }}</p>
      </div>
    </details>
    <p v-if="downloadError" role="alert" class="invalid">{{ downloadError }}</p>
    <div v-for="(item,i) in sources" :key="i" class="citation">
      <div><strong>{{ item.label }}</strong><span>{{ item.location }}</span></div>
      <p>{{ item.quote }}</p>
    </div>
    <p v-if="!sources.length">未匹配到摘录，请换个关键词。</p>
  </div>
  <footer class="side-actions">
    <button v-if="draft.eventId" class="primary" @click="emit('open')">进入赛事管理 <ArrowUpRight :size="16" /></button>
    <button v-else-if="ready" class="primary" :disabled="disabled" @click="emit('confirm')"><Check :size="16" /> 确认创建</button>
    <button v-else-if="draft.pendingChange" class="secondary" @click="emit('close')">返回对话核对修改</button>
    <button v-else-if="draft.check.pending.length" class="secondary" @click="emit('questions')">还有 {{ draft.check.pending.length }} 条规则需确认 <ChevronRight :size="15" /></button>
    <button v-else class="secondary" disabled>请先处理配置问题</button>
  </footer>
</template>
