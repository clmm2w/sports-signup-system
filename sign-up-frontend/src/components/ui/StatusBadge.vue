<script setup>
import { computed } from 'vue'
import { CircleCheck, CircleDashed, CircleX, Clock3, RotateCcw, ShieldAlert } from '@lucide/vue'

const props = defineProps({ status: { type: String, default: 'neutral' }, label: { type: String, default: '' } })

const statusMap = {
  open: { label: '报名开放', tone: 'success', icon: CircleCheck },
  approved: { label: '已通过', tone: 'success', icon: CircleCheck },
  running: { label: '比赛进行', tone: 'success', icon: CircleCheck },
  pending: { label: '待审核', tone: 'warning', icon: Clock3 },
  upcoming: { label: '报名未开始', tone: 'info', icon: CircleDashed },
  waiting: { label: '等待开赛', tone: 'info', icon: Clock3 },
  rejected: { label: '已驳回', tone: 'danger', icon: ShieldAlert },
  withdrawn: { label: '已撤回', tone: 'neutral', icon: RotateCcw },
  ended: { label: '报名已结束', tone: 'neutral', icon: CircleX },
  closed: { label: '报名已结束', tone: 'neutral', icon: CircleX },
}

const meta = computed(() => statusMap[props.status] || { label: props.status || '状态未知', tone: 'neutral', icon: CircleDashed })
</script>

<template>
  <span class="status-badge" :class="`tone-${meta.tone}`">
    <component :is="meta.icon" :size="14" aria-hidden="true" />
    <span>{{ label || meta.label }}</span>
  </span>
</template>

<style scoped>
.status-badge { min-height: 28px; width: fit-content; border: 1px solid; border-radius: 999px; padding: 0.25rem 0.58rem; display: inline-flex; align-items: center; gap: 0.32rem; font-size: 0.76rem; font-weight: 720; line-height: 1; white-space: nowrap; }
.tone-success { color: #176b3a; background: #effbea; border-color: #bde69f; }
.tone-warning { color: #8a4b08; background: #fff8e7; border-color: #f2d18a; }
.tone-danger { color: #9f2924; background: #fff1f0; border-color: #ffc6c2; }
.tone-info { color: #1856a7; background: #edf5ff; border-color: #b7d5ff; }
.tone-neutral { color: #536176; background: #f3f5f8; border-color: #d7dce4; }
</style>
