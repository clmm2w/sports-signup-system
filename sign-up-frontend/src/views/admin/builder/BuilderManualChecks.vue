<script setup>
import { ref, watch } from 'vue'
import api from '../../../utils/api'
import { aiEventBuilderEnabled, aiEventBuilderV2Enabled } from '../../../utils/eventBuilder'

const props = defineProps({ eventId: { type: [Number, String], required: true } })
const notes = ref([])
const unavailable = ref(false)
watch(() => props.eventId, async (id, _, onCleanup) => {
  notes.value = []
  unavailable.value = false
  if ((!aiEventBuilderEnabled && !aiEventBuilderV2Enabled) || !Number.isSafeInteger(Number(id)) || Number(id) <= 0) return
  let active = true
  onCleanup(() => { active = false })
  try {
    const { data } = await api.get((aiEventBuilderEnabled ? '/ai/event-builder/manual/' : '/ai/event-builder-v2/manual/') + Number(id))
    if (active) notes.value = data
  } catch {
    if (active) unavailable.value = true
  }
}, { immediate: true })
</script>

<template>
  <details v-if="notes.length" class="builder-checks">
    <summary>建赛时标记的人工审核事项（{{ notes.length }}）</summary>
    <ul><li v-for="note in notes" :key="note">{{ note }}</li></ul>
  </details>
  <p v-else-if="unavailable" role="alert">未能读取人工审核事项，请刷新重试。</p>
</template>

<style scoped>
.builder-checks { padding: 14px 18px; border: 1px solid var(--line); border-radius: 12px; background: white; font-size: 14px; }
summary { font-weight: 600; cursor: pointer; }
li { margin-top: 6px; }
</style>
