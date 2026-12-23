<script setup>
import { computed, ref } from 'vue'
import { contestApi } from '../utils/api'

const props = defineProps({ eventId: { type: [Number, String], required: true } })
const dialog = ref()
const config = ref(null)
const busy = ref(false)
const error = ref('')
const selected = ref(0)
const project = computed(() => config.value?.projects[selected.value])
const templates = [
  { label: '竞技', points: [9, 7, 5.5, null, 2.5, null, null, null] },
  { label: '个人品势', points: [9, 7, 6, 5, 4, 3, 2, 1] },
  { label: '团体 / 混双品势', points: [16, 12, 10, 8, 6, 4, 2, 1] }
]

async function open() {
  busy.value = true
  error.value = ''
  selected.value = 0
  config.value = null
  if (!dialog.value.open) dialog.value.showModal()
  try {
    config.value = (await contestApi.scoring(props.eventId)).data
  } catch (e) {
    error.value = '积分设置加载失败，请重试'
  } finally {
    busy.value = false
  }
}

async function save() {
  const invalid = config.value.projects.findIndex(item => item.points.some(value =>
    value != null && value !== '' && (!Number.isFinite(value) || value < 0 || value > 99999 || Number(value.toFixed(2)) !== value)))
  if (invalid !== -1) {
    selected.value = invalid
    error.value = '分值范围为 0 至 99999，最多两位小数'
    return
  }
  if (config.value.legacy && !confirm('启用后将按新规则重新计算本赛事榜单，未填分的项目只统计奖牌。确认切换？')) return
  busy.value = true
  error.value = ''
  try {
    const rules = config.value.projects.map(({ contestId, points, excluded }) => ({
      contestId, excluded, points: points.map(value => value === '' ? null : value)
    }))
    await contestApi.saveScoring(props.eventId, rules)
    dialog.value.close()
  } catch (e) {
    error.value = e.message && !/SQL|Exception|###/i.test(e.message) ? e.message : '保存失败，请稍后重试'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <button type="button" class="btn btn-outline" :disabled="busy" @click="open">团体积分</button>
  <Teleport to="body">
    <dialog ref="dialog" aria-label="团体积分" @cancel="busy && $event.preventDefault()">
      <form @submit.prevent="save">
        <header>
          <strong>团体积分</strong>
          <button class="close" type="button" aria-label="关闭" @click="dialog.close()">×</button>
        </header>
        <div v-if="!project" class="empty" role="status">
          {{ busy ? '正在加载项目…' : error || '请先添加竞赛项目' }}
          <button v-if="error" type="button" @click="open">重试</button>
        </div>
        <div v-else class="workspace" :inert="busy || undefined">
          <nav aria-label="竞赛项目">
            <button v-for="(item, i) in config.projects" :key="item.contestId" type="button"
              :aria-pressed="selected === i" @click="selected = i">
              {{ item.name }}
              <span v-if="item.points.some(v => v != null && v !== '')" aria-label="已填分">✓</span>
            </button>
          </nav>
          <section :key="project.contestId">
            <select v-model="selected" aria-label="选择项目">
              <option v-for="(item,i) in config.projects" :key="item.contestId" :value="i">{{ item.name }}</option>
            </select>
            <h3>{{ project.name }}</h3>
            <div class="presets">
              <button v-for="t in templates" :key="t.label" type="button"
                :aria-pressed="t.points.every((v,i) => v === (project.points[i] === '' ? null : project.points[i]))"
                @click="project.points = [...t.points]">{{ t.label }}</button>
            </div>
            <div class="line">
              <strong>名次分值</strong>
              <button type="button" @click="project.points = Array(8).fill(null)">清空分值</button>
            </div>
            <div class="points">
              <label v-for="n in 8" :key="n">第{{ n }}名
                <input v-model.number="project.points[n-1]" type="number" inputmode="decimal"
                  min="0" max="99999" step="0.01" placeholder="—" />
              </label>
            </div>
            <p>留空只统计奖牌</p>
            <div v-if="project.groups.length" class="groups">
              <strong>不计分组别</strong>
              <div class="choices">
                <label v-for="g in project.groups" :key="g.id">
                  <input v-model="project.excluded" type="checkbox" :value="g.id" />{{ g.name }}
                </label>
              </div>
            </div>
          </section>
        </div>
        <footer>
          <span v-if="project && error" role="alert">{{ error }}</span>
          <button type="button" :disabled="busy" @click="dialog.close()">取消</button>
          <button v-if="project" class="primary" :disabled="busy">{{ busy ? '保存中…' : config.legacy ? '启用新规则' : '保存' }}</button>
        </footer>
      </form>
    </dialog>
  </Teleport>
</template>

<style scoped>
dialog {
  margin:auto; width:min(930px,95vw); max-width:none; max-height:none; padding:0; border:0;
  border-radius:var(--radius-card); color:var(--ink); background:white; font-size:14px;
  box-shadow:var(--shadow-material); overflow:hidden;
}
dialog::backdrop { background:rgb(16 24 40 / 40%) }
form { display:flex; flex-direction:column; max-height:90vh; max-height:90dvh }
header,footer,.line,.presets,.choices { display:flex; align-items:center; gap:10px }
header,footer { flex:none; padding:14px 24px }
header,.line { justify-content:space-between }
header { font-size:20px; border-bottom:1px solid var(--line-soft) }
footer { justify-content:flex-end; flex-wrap:wrap; border-top:1px solid var(--line-soft) }
dialog button,select,input { font:inherit; color:inherit; border:1px solid var(--line); border-radius:9px; background:white }
dialog button,select { min-height:38px; padding:6px 14px; font-weight:600; cursor:pointer }
dialog button:hover:not(:disabled) { background:var(--surface-blue); color:var(--brand-strong) }
dialog button:disabled { cursor:default; opacity:.6 }
dialog .close { font:24px/1 sans-serif; color:var(--text-muted); border:0; padding:6px 10px }
dialog .primary { background:var(--brand); color:white; border-color:var(--brand); min-width:90px }
dialog .primary:hover:not(:disabled) { background:var(--brand-strong); color:white }
.empty { text-align:center; padding:48px 16px; color:var(--text-secondary) }
.workspace { display:grid; grid-template-columns:210px minmax(0,1fr); min-height:0; height:min(490px,65vh) }
nav,section { overflow:auto; overscroll-behavior:contain }
nav { background:var(--canvas); padding:12px; border-right:1px solid var(--line-soft) }
nav button { width:100%; display:flex; justify-content:space-between; align-items:center; text-align:left; background:transparent; border:0; padding:11px; color:var(--text-secondary) }
nav span { color:var(--success) }
dialog button[aria-pressed=true] { color:var(--brand-strong); background:var(--brand-soft); border-color:#afcaff }
section { padding:24px }
select { display:none }
h3 { font-size:18px; margin:0; font-weight:700 }
.presets,.choices { flex-wrap:wrap; margin-top:12px; gap:8px }
.presets button { font-size:13px; min-height:34px; padding:5px 10px; color:var(--text-secondary) }
.line { margin:18px 0 8px }
.line button { color:var(--brand); border:0; padding:4px; font-size:13px }
.points { display:grid; grid-template-columns:repeat(8,minmax(0,1fr)); gap:8px }
.points label,p { font-size:13px; color:var(--text-muted) }
.points label { text-align:center }
p { margin:8px 0 0 }
input[type=number] { display:block; margin-top:6px; width:100%; box-sizing:border-box; height:42px; text-align:center; font-size:16px; color:var(--ink); appearance:textfield }
input::-webkit-inner-spin-button { appearance:none }
dialog :focus-visible { outline:2px solid var(--brand); outline-offset:1px }
.groups { border-top:1px solid var(--line-soft); margin-top:20px; padding-top:18px }
.choices label { display:flex; align-items:center; gap:7px; padding:7px 10px; cursor:pointer; background:var(--canvas); border-radius:8px }
input[type=checkbox] { accent-color:var(--brand); width:16px; height:16px; margin:0 }
[role=alert] { color:var(--danger); margin-right:auto; overflow-wrap:anywhere }
@media(max-width:900px) {
  .points { grid-template-columns:repeat(4,minmax(0,1fr)) }
}
@media(max-width:720px) {
  nav,h3 { display:none }
  .workspace { grid-template-columns:minmax(0,1fr); height:auto; overflow:hidden; grid-template-rows:minmax(0,1fr) }
  select { display:block; width:100%; height:44px; font-size:16px }
  header,footer { padding:10px 16px }
  section { padding:16px }
  .presets button { padding:6px 8px }
  .line { margin-top:10px }
}
</style>
