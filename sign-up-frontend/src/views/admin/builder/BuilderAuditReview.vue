<script setup>
import { computed, ref, watch } from 'vue'
import { eventApi, contestApi, loadEventContestConfig } from '../../../utils/api'
import { entryPolicyText, projectRule, titles } from '../../../utils/eventBuilder'
import { formatTeamMemberRule, getDisplayGenderScopeLabel, hasTeamGenderRule } from '../../../utils/projectCatalog'
import { useEventRegulation } from '../../../composables/useEventRegulation'
import BuilderManualChecks from './BuilderManualChecks.vue'

const props = defineProps({ event: { type: Object, required: true } })
const { previewRegulation, regulationDownloading } = useEventRegulation()
const data = ref(null)
const error = ref('')
const fileError = ref('')

// Review what registration currently uses. A draft can be older and is private to its author.
watch(() => props.event.id, async (id, _, onCleanup) => {
  let active = true
  onCleanup(() => { active = false })
  data.value = null
  error.value = ''
  fileError.value = ''
  try {
    const [roster, [projects, groups, items], scores] = await Promise.all([
      eventApi.getDelegationRules(id), loadEventContestConfig(id), contestApi.scoring(id)
    ])
    if (active) data.value = {
      roster: roster.data, projects: projects.data, groups: groups.data,
      items: items.data, scores: scores.data.projects
    }
  } catch {
    if (active) error.value = '未能读取当前报名配置，请重新打开审核详情核对。'
  }
}, { immediate: true })

const policy = computed(() => {
  const { policy = {}, enabled, rules } = data.value.roster
  return entryPolicyText({
    unitLimit: policy.maxAthletesPerUnit, maxDelegations: policy.maxDelegations,
    requirePreviousFull: policy.requirePreviousFull, delegations: enabled ? rules.map(rule => rule.maxAthletes) : []
  })
})
function summary(p) {
  const code = p.projectCode
  const answers = p.agePolicy === 'allow_younger_with_anchor' ? { ['younger:' + code]: 'anchor' } : {}
  return projectRule({
    code, perUnit: p.maxAthletesPerUnit, perDelegation: p.maxAthletesPerDelegation,
    exclusiveGroup: p.exclusiveGroup, multiple: p.allowMultipleItems, byMember: p.deduplicateByMember
  }, [], answers)
}
function itemText(item, code) {
  const scope = getDisplayGenderScopeLabel(item.genderScope, item.signupType, code, hasTeamGenderRule(item))
  const members = formatTeamMemberRule(item)
  const limit = item.maxAthletesPerUnit ? '每单位限 ' + item.maxAthletesPerUnit + ' 人' : ''
  return [scope, item.itemName, members, limit].filter(Boolean).join(' · ')
}
async function showRegulation() {
  fileError.value = ''
  try { await previewRegulation(props.event.id,props.event.regulationFileName) }
  catch { fileError.value = '规程暂时无法打开，请重试。' }
}
</script>

<template>
  <section class="review" aria-label="报名配置核对">
    <button type="button" class="btn btn-outline" :disabled="regulationDownloading" @click="showRegulation">
      {{ regulationDownloading ? '正在读取规程' : '查看规程原件' }}
    </button>
    <p v-if="fileError" role="alert">{{ fileError }}</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-else-if="!data" role="status">正在读取报名配置</p>
    <template v-else>
      <p>{{ policy }}</p>
      <p v-if="!data.projects.length">尚未配置竞赛项目。</p>
      <details v-for="p in data.projects" :key="p.id">
        <summary>{{ titles[p.projectCode] || p.name }} · {{ summary(p) }}</summary>
        <template v-for="rule in data.scores.filter(row => row.contestId === p.id)" :key="rule.contestId">
          <p v-if="rule.points.some(v => v != null)">名次积分 {{ rule.points.map(v => v ?? '不计').join('、') }}</p>
        </template>
        <div v-for="g in data.groups.filter(group => group.contestId === p.id)" :key="g.id">
          <strong>{{ g.name }} · {{ g.years }}</strong>
          <p v-if="g.maxMaleTeamsPerUnit">每单位限 {{ g.maxMaleTeamsPerUnit }} 支男队</p>
          <p v-if="g.maxFemaleTeamsPerUnit">每单位限 {{ g.maxFemaleTeamsPerUnit }} 支女队</p>
          <p v-for="item in data.items.filter(row => row.contestGroupId === g.id)" :key="item.id">{{ itemText(item,p.projectCode) }}</p>
        </div>
      </details>
    </template>
    <BuilderManualChecks :event-id="event.id" />
  </section>
</template>

<style scoped>
.review { grid-column: 1 / -1; display: grid; gap: 10px; color: #314054; font-size: 14px; line-height: 1.65; }
.review > button { justify-self: start; }
.review p { margin: 0; }
.review [role=alert] { color: #9b4018; }
.review summary { cursor: pointer; font-weight: 600; }
.review details > div { padding: 6px 0 4px 14px; }
</style>
