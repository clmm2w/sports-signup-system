<script setup>
import { computed, onMounted, ref } from 'vue'
import api from '../utils/api'
import { normalizedProjectMapping, canConfirmMeetSync } from '../utils/meetIntegration'

const props = defineProps({ eventId: { type: [String, Number], required: true }, exportPreview: { type: Object, default: null } })
const path = computed(() => `/event/${props.eventId}/sports-meet/integration`)
const state = ref(null), code = ref(null), busy = ref(false), error = ref(''), notice = ref(''), result = ref(null), mapping = ref({}), previewMapping = ref('')
const preview = computed(() => result.value?.preview || null)
const mappingKey = () => JSON.stringify(normalizedProjectMapping(mapping.value))
const mappingChanged = computed(() => !!result.value && previewMapping.value !== mappingKey())
const canCommit = computed(() => canConfirmMeetSync(result.value, mapping.value, props.exportPreview?.revision))
function message(e) { return e?.message || '操作失败，请稍后重试' }
async function refresh() { try { state.value = (await api.get(path.value)).data } catch (e) { error.value = message(e) } }
async function createCode() {
  busy.value = true; error.value = ''; notice.value = ''; code.value = null
  try { code.value = (await api.post(`${path.value}/code`)).data } catch (e) { error.value = message(e) } finally { busy.value = false }
}
async function previewSync() {
  if (!props.exportPreview) { error.value = '请先预览导出范围'; return }
  busy.value = true; error.value = ''; notice.value = ''; result.value = null
  try {
    const selected = mappingKey()
    const values = Object.fromEntries(JSON.parse(selected))
    result.value = (await api.post(`${path.value}/preview`, { revision: props.exportPreview.revision, mapping: values })).data
    previewMapping.value = selected
    result.value.mappingKey = selected
  } catch (e) { error.value = message(e) } finally { busy.value = false }
}
async function commitSync() {
  if (!canCommit.value) return
  busy.value = true; error.value = ''; notice.value = ''
  try { await api.post(`${path.value}/commit`, { previewId: result.value.previewId }); notice.value = '名单已同步至田径编排系统。'; result.value = null } catch (e) { error.value = message(e) } finally { busy.value = false }
}
onMounted(refresh)
</script>

<template>
  <section class="integration">
    <h3>田径编排系统</h3>
    <p v-if="!state">正在获取关联状态…</p>
    <template v-else-if="state.pending">
      <p>关联待确认。回到田径编排系统使用原关联码重试。原码遗失时可为当前赛事生成恢复码。</p>
      <button type="button" :disabled="busy" @click="createCode">生成恢复关联码</button>
      <p v-if="code">恢复关联码：<strong class="code">{{ code.code }}</strong></p>
      <button type="button" :disabled="busy" @click="refresh">刷新关联状态</button>
    </template>
    <template v-else-if="!state.linked">
      <p>在田径编排系统选定赛事并输入关联码。关联码有效期为 10 分钟。</p>
      <button type="button" :disabled="busy" @click="createCode">生成关联码</button>
      <p v-if="code">关联码：<strong class="code">{{ code.code }}</strong><br />有效期至 {{ code.expiresAt?.replace('T', ' ') }}</p>
      <button type="button" :disabled="busy" @click="refresh">刷新关联状态</button>
    </template>
    <template v-else>
      <p>已关联 · 田径赛事编号 {{ state.gameId }}</p>
      <button type="button" :disabled="busy || !exportPreview || !exportPreview.athletes" @click="previewSync">预览同步至田径系统</button>
      <p v-if="!exportPreview">请先点击“预览导出范围”。</p>
      <section v-if="preview" class="integration-preview">
        <p>版本 {{ result.revision }} · 学生 {{ preview.students }} 人 · 个人报名 {{ preview.entries }} 条 · 接力 {{ preview.relays }} 队</p>
        <p v-for="change in preview.changes || []" :key="change">{{ change }}</p>
        <p v-for="issue in preview.errors || []" :key="issue" class="integration-error">{{ issue }}</p>
        <p v-if="Object.keys(preview.resetCounts || {}).length" class="integration-error">本次变更会清除已有编排或成绩，不能通过同步执行；请先在田径系统处理后重试。</p>
        <div v-for="project in preview.sourceProjects || []" :key="project.id">
          <label>{{ project.gender }} {{ project.name }} 项目匹配
            <select v-model="mapping[project.id]"><option value="">自动匹配</option><option v-for="option in preview.projectOptions || []" :key="option.id" :value="option.id">{{ option.name }}</option></select>
          </label>
        </div>
        <p v-if="mappingChanged || result.revision !== exportPreview?.revision" class="integration-error">项目匹配或名单版本已修改，请重新预览后确认同步。</p>
        <button type="button" :disabled="busy" @click="previewSync">重新预览匹配</button>
        <button type="button" :disabled="busy || !canCommit" @click="commitSync">确认同步</button>
      </section>
    </template>
    <p v-if="notice">{{ notice }}</p>
    <p v-if="error" class="integration-error">{{ error }}</p>
  </section>
</template>
<style scoped>
.integration { margin: 20px 0; padding: 18px; border: 1px solid #dce4ee; border-radius: 12px; }
.integration h3 { margin: 0 0 12px; }
.integration button { margin: 4px 8px 4px 0; }
.integration-preview { margin-top: 12px; padding: 12px; background: #f6f8fb; border-radius: 8px; }
.integration-error { color: #b42318; }
.code { overflow-wrap: anywhere; user-select: all; }
</style>
