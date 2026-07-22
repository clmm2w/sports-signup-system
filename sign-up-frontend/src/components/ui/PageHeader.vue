<script setup>
defineProps({ eyebrow: { type: String, default: '' }, title: { type: String, required: true }, description: { type: String, default: '' } })
</script>

<template>
  <header class="page-header">
    <div><p v-if="eyebrow">{{ eyebrow }}</p><h1>{{ title }}</h1><span v-if="description">{{ description }}</span></div>
    <div v-if="$slots.actions" class="page-actions"><slot name="actions" /></div>
  </header>
</template>

<style scoped>
.page-header { display: flex; align-items: end; justify-content: space-between; gap: 1.5rem; }.page-header p { margin: 0; color: var(--brand); font: 760 .68rem/1 var(--font-data); letter-spacing: .11em; text-transform: uppercase; }.page-header h1 { margin: .55rem 0 0; color: var(--ink); font-size: clamp(1.55rem,3vw,2.2rem); line-height: 1.08; letter-spacing: -.04em; }.page-header span { display: block; margin-top: .55rem; color: var(--text-muted); font-size: .88rem; }.page-actions { display: flex; flex-wrap: wrap; gap: .55rem; }
@media (max-width: 620px) { .page-header { align-items: stretch; flex-direction: column; }.page-actions > :deep(*) { flex: 1; } }
</style>
