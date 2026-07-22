<script setup>
import { Inbox } from '@lucide/vue'

defineProps({ title: { type: String, required: true }, description: { type: String, default: '' } })
</script>

<template>
  <section class="empty-state" role="status">
    <div class="empty-icon"><slot name="icon"><Inbox :size="22" /></slot></div>
    <div class="empty-copy"><h3>{{ title }}</h3><p v-if="description">{{ description }}</p></div>
    <div v-if="$slots.action" class="empty-action"><slot name="action" /></div>
  </section>
</template>

<style scoped>
.empty-state { min-height: 150px; border: 1px dashed #c5cdd8; border-radius: var(--radius-panel); padding: 1.2rem; display: flex; align-items: center; justify-content: center; gap: .9rem; background: rgba(255,255,255,.72); }.empty-icon { width: 48px; height: 48px; border-radius: 16px; display: grid; place-items: center; flex: 0 0 auto; background: var(--brand-soft); color: var(--brand); }.empty-copy h3 { margin: 0; color: var(--ink); font-size: 1rem; }.empty-copy p { margin: .3rem 0 0; color: var(--text-muted); font-size: .84rem; }.empty-action { margin-left: .5rem; }
@media (max-width: 560px) { .empty-state { justify-content: flex-start; flex-wrap: wrap; }.empty-action { width: 100%; margin: .4rem 0 0; } }
</style>
