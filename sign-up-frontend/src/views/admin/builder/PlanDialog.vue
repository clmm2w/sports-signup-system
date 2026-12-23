<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { X, Plus, ArrowRight, CircleAlert } from '@lucide/vue'
import { asText, basicFields, availableProjectCodes, projectOption, editablePlan, planEdits, countItems, projectRule, entryPolicyText } from '../../../utils/eventBuilder'
import { eventApi } from '../../../utils/api'
import { useAuth } from '../../../composables/useAuth'

const props = defineProps({ draft: Object, target: [String, Number], busy: Boolean, submitError: String })
const emit = defineEmits(['cancel', 'edit', 'commit', 'delete'])
const { currentUser } = useAuth()
const dialog = ref(null)
const nativeDialog = typeof window.HTMLDialogElement === 'function' &&
  typeof window.HTMLDialogElement.prototype.showModal === 'function'
const previousFocus = document.activeElement
const form = ref(editablePlan(props.draft.plan))
const project = computed(() => form.value.projects.find(p => p.code === props.target))
const candidates = availableProjectCodes(props.draft)
const option = computed(() => projectOption(props.target, props.draft.projectOptions))
const title = code => projectOption(code, props.draft.projectOptions).title
const newCode = ref(candidates[0])
const newGroup = ref('')
const omitting = ref(null)
const originalGroups = props.draft.plan.projects.find(p => p.code === props.target)?.groups || []
const accepted = ref(false)
const error = ref('')
const organizers = ref([])
const organizerId = ref(null)
const isAdmin = currentUser.value.role === 'admin'
const manual = [...new Set([...props.draft.manual, ...props.draft.check.warnings])]
const edits = computed(() => planEdits(props.draft.plan, form.value))
const heading = computed(() => {
  if (props.target === 'commit') return '确认创建赛事'
  if (props.target === 'delete') return '删除这个草稿？'
  if (props.target === 'add') return '补充竞赛项目'
  return '编辑' + (project.value ? title(props.target) : '基本信息')
})

onMounted(async () => {
  if (nativeDialog) dialog.value.showModal()
  else dialog.value.focus()
  if (isAdmin && props.target === 'commit') {
    try {
      organizers.value = (await eventApi.getOrganizers()).data.filter(u => u.enabled !== 0)
    } catch { error.value = '编排员列表读取失败，请关闭后重试。' }
  }
})

onBeforeUnmount(() => {
  if (nativeDialog && dialog.value?.open) dialog.value.close()
  previousFocus?.focus?.()
})

function fallbackKeys(event) {
  if (nativeDialog) return
  if (event.key === 'Escape' && !props.busy) {
    event.stopPropagation()
    emit('cancel')
  }
  if (event.key !== 'Tab') return
  const fields = dialog.value.querySelectorAll('button:enabled,input:enabled,select:enabled,textarea:enabled')
  const first = fields[0] || dialog.value
  const last = fields[fields.length - 1] || dialog.value
  if (document.activeElement === dialog.value || document.activeElement === (event.shiftKey ? first : last)) {
    event.preventDefault()
    const next = event.shiftKey ? last : first
    next.focus()
  }
}

function save() {
  if (props.busy) return
  if (omitting.value !== null) {
    const group = omitting.value
    return emit('edit', {
      message: '本场不开放' + title(props.target) + (group ? ' ' + group : '') + '报名',
      edits: [{ field: group ? 'omitGroup' : 'omitProject', code: props.target, group, value: '' }]
    })
  }
  if (props.target === 'add') return emit('edit', { message: '添加' + title(newCode.value), edits: [
    { field: 'addProject', code: newCode.value, value: '' }
  ] })
  if (props.target === 'delete') return emit('delete')
  if (props.target === 'commit') {
    if (manual.length && !accepted.value) return
    return emit('commit', { confirmed: true, acceptManual: accepted.value, organizerId: organizerId.value })
  }
  if (!edits.value.length) return emit('cancel')
  emit('edit', { message: heading.value, edits: edits.value })
}

function omit(name) {
  if (name && !originalGroups.some(g => g.name === name)) {
    project.value.groups = project.value.groups.filter(g => g.name !== name)
    return
  }
  if (edits.value.length) {
    error.value = '请先保存已有修改，再移出项目或组别。'
    return
  }
  error.value = ''
  omitting.value = name
}

function addGroup() {
  const name = newGroup.value.trim()
  if (!name || project.value.groups.some(g => g.name === name)) {
    error.value = '请填写未使用的组名。'
    return
  }
  error.value = ''
  project.value.groups.push({ name, start: '', end: '', male: '', female: '', shared: '' })
  newGroup.value = ''
}
</script>

<template>
  <button v-if="!nativeDialog" class="shade modal-shade" aria-label="关闭弹窗" tabindex="-1" @click="!busy && emit('cancel')"></button>
  <dialog ref="dialog" :open="nativeDialog ? undefined : true" :class="{ 'dialog-compat': !nativeDialog }"
    role="dialog" aria-modal="true" aria-labelledby="builder-dialog-title" tabindex="-1" @keydown="fallbackKeys"
    @cancel.prevent="!busy && emit('cancel')" @click.self="!busy && emit('cancel')">
    <form @submit.prevent="save">
      <header><h2 id="builder-dialog-title">{{ heading }}</h2><button type="button" class="tool" :disabled="busy" aria-label="关闭" @click="emit('cancel')"><X /></button></header>
      <div class="form-scroll" :inert="busy">
        <template v-if="target === 'delete'">
          <p>这会删除“{{ draft.plan.name || draft.fileName }}”的对话、配置和原始附件。此操作无法撤销。</p>
        </template>
        <template v-else-if="target === 'commit'">
          <h3>{{ draft.plan.name }}</h3>
          <p class="subtle">{{ draft.plan.location }} · {{ draft.plan.gameStart.slice(0,10) }} 至 {{ draft.plan.gameEnd.slice(0,10) }}</p>
          <p>报名 {{ draft.plan.signupStart.replace('T',' ') }} 至 {{ draft.plan.signupEnd.replace('T',' ') }}</p>
          <p>{{ entryPolicyText(draft.plan) }}</p>
          <div v-for="p of draft.plan.projects" :key="p.code" class="confirm-summary">
            <strong>{{ title(p.code) }} · {{ countItems(p) }} 项</strong>
            <span>{{ projectRule(p, [], draft.plan.answers, draft.projectOptions) }}<template v-if="p.points.length"> · 名次积分 {{ asText(p.points) }}</template></span>
          </div>
          <label v-if="isAdmin" class="input-label">编排员
            <select v-model="organizerId">
              <option :value="null">暂不分配</option>
              <option v-for="o in organizers" :key="o.id" :value="o.id">{{ o.nickname || o.username }}</option>
            </select>
          </label>
          <template v-if="manual.length">
            <h4>由主办方核对</h4>
            <ul><li v-for="m in manual" :key="m">{{ m }}</li></ul>
            <label class="check-row"><input type="checkbox" v-model="accepted" required />我已了解以上限制，接受人工核验</label>
          </template>
          <p class="subtle">审核通过后，访客可以查看赛事联系方式和规程原件。请确认两者都适合公开。</p>
        </template>
        <label v-else-if="target === 'add'" class="input-label">选择规程中需要补充的项目
          <select v-model="newCode"><option v-for="code in candidates" :key="code" :value="code">{{ title(code) }}</option></select>
        </label>
        <div v-else-if="target === 'basic'" class="inputs">
          <label v-for="(title, key) in basicFields" :key="key" class="input-label" :class="{ full: ['name', 'host'].includes(key) }">
            {{ title }}
            <input v-model="form[key]" :type="/(Start|End)$/.test(key) ? 'datetime-local' : 'text'" :maxlength="key === 'contact' ? 50 : 200" required />
          </label>
          <label class="input-label">每单位全场运动员上限
            <input v-model="form.unitLimit" type="number" min="1" max="99999" placeholder="不限" />
          </label>
          <label class="input-label">每单位最多队数
            <input v-model="form.maxDelegations" type="number" min="2" max="99999" placeholder="多队时留空为不限" />
          </label>
          <label class="input-label full">各队人数上限
            <input v-model="form.delegations" placeholder="留空为单队，多队可填 40、不限" />
            <small>留空为单队。允许多队时请按顺序填写，后续队沿用最后一队上限。</small>
          </label>
          <label class="check-row full">
            <input type="checkbox" v-model="form.requirePreviousFull" />前一队报满才可开下一队
          </label>
          <label class="input-label full">人工审核补充说明
            <input v-model="form.reviewNote" maxlength="300" placeholder="供编排员和审核管理员查看，不改变报名限制" />
          </label>
        </div>
        <template v-else-if="omitting !== null">
          <p>确定将「{{ title(props.target) }} {{ omitting }}」移出本场报名吗？</p>
          <p class="subtle">这项变更将列入审核清单。创建前可以撤销。</p>
        </template>
        <template v-else-if="project">
          <div class="inputs">
            <label class="input-label">每单位项目总人数
              <input v-model="project.perUnit" type="number" min="1" max="99999" placeholder="不限" />
            </label>
            <label class="input-label">每支代表队项目总人数
              <input v-model="project.perDelegation" type="number" min="1" max="99999" placeholder="不限" />
            </label>
            <label v-if="option.type === 'team'" class="input-label">每组人数
              <input v-model="project.members" type="number" min="2" max="100" required />
            </label>
            <label v-else-if="option.type === 'individual'" class="input-label">每单位同年龄组、同性别、同小项人数
              <input v-model="project.perLevel" type="number" min="1" max="99999" placeholder="不限" />
            </label>
            <label class="input-label">不可兼报的项目组
              <input v-model.trim="project.exclusiveGroup" maxlength="30" placeholder="留空为不限制" />
              <small>填相同组名的不同项目不可兼报。</small>
            </label>
            <label class="input-label full">从第 1 名起的积分（最多 8 名）
              <input v-model="project.points" placeholder="用顿号分隔，留空不设置积分" />
            </label>
            <label v-if="option.type !== 'individual' && !draft.questions.some(q => q.id === 'member:' + project.code)" class="check-row full">
              <input type="checkbox" v-model="project.byMember" />同一人换搭档也不能再报
            </label>
            <label v-if="option.type === 'individual'" class="check-row full">
              <input type="checkbox" v-model="project.multiple" />允许同一人兼报本项目的不同小项
            </label>
          </div>
          <section v-for="g of project.groups" :key="g.name" class="inputs editor-group">
            <div class="full group-heading">
              <h3>{{ g.name }}</h3>
              <button type="button" class="text-action" @click="omit(g.name)">移出组别</button>
            </div>
            <label class="input-label">出生起日<input v-model="g.start" type="date" required /></label>
            <label class="input-label">出生止日<input v-model="g.end" type="date" required /></label>
            <template v-if="option.teamQuota">
              <label class="input-label">每单位男子队数<input v-model="g.maleTeams" type="number" min="1" max="99999" placeholder="不限" /></label>
              <label class="input-label">每单位女子队数<input v-model="g.femaleTeams" type="number" min="1" max="99999" placeholder="不限" /></label>
            </template>
            <template v-if="option.separate">
              <label class="input-label full">男子级别<textarea v-model="g.male" rows="2" placeholder="各级别用顿号分隔" :required="!g.shared" /></label>
              <label class="input-label full">女子级别<textarea v-model="g.female" rows="2" placeholder="各级别用顿号分隔" :required="!g.shared" /></label>
            </template>
            <label v-if="option.sharedLabel || g.shared" class="input-label full">
              {{ (option.sharedLabel || '不限性别') + '级别' }}
              <textarea v-model="g.shared" rows="2" placeholder="各级别用顿号分隔" :required="!option.separate" />
            </label>
          </section>
          <div class="add-group">
            <input v-model="newGroup" placeholder="新组名" aria-label="新组名" maxlength="25" @keydown.enter.prevent="addGroup" />
            <button class="secondary" type="button" @click="addGroup"><Plus :size="14" />新增组别</button>
          </div>
          <button type="button" class="text-action omit-project" @click="omit('')">移出整个项目</button>
        </template>
      </div>
      <p v-if="error || submitError" class="invalid dialog-alert" role="alert"><CircleAlert :size="15" /> {{ error || submitError }}</p>
      <footer>
        <button type="button" class="secondary" :disabled="busy" @click="omitting !== null ? omitting = null : emit('cancel')">取消</button>
        <button v-if="busy" disabled class="primary">处理中…</button>
        <button v-else-if="omitting !== null" class="primary danger">确认移出</button>
        <button v-else-if="target === 'add'" class="primary">添加项目</button>
        <button v-else-if="target === 'commit'" class="primary" :disabled="manual.length > 0 && !accepted">创建并提交审核 <ArrowRight :size="15" /></button>
        <button v-else-if="target === 'delete'" class="primary danger">删除草稿</button>
        <button v-else class="primary" :disabled="!edits.length">保存修改{{ edits.length ? '（' + edits.length + '）' : '' }}</button>
      </footer>
    </form>
  </dialog>
</template>
