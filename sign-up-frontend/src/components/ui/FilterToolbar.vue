<template>
  <section class="filter-toolbar" aria-label="筛选工具栏">
    <div class="filter-fields"><slot /></div>
    <div v-if="$slots.actions" class="filter-actions"><slot name="actions" /></div>
  </section>
</template>

<style scoped>
.filter-toolbar { padding: .75rem; border: 1px solid var(--line-soft); border-radius: var(--radius-card); display: flex; align-items: end; justify-content: space-between; gap: .75rem; background: #f9fafc; }.filter-fields { min-width: 0; flex: 1; display: flex; align-items: end; gap: .65rem; flex-wrap: wrap; }.filter-actions { display: flex; gap: .5rem; }
@media (max-width: 720px) { .filter-toolbar { align-items: stretch; flex-direction: column; }.filter-fields { display: grid; grid-template-columns: 1fr; }.filter-actions > :deep(*) { flex: 1; } }
</style>
