<script setup>
import { ChevronLeft, ChevronRight } from '@lucide/vue'

const props = defineProps({ page: { type: Number, default: 1 }, totalPages: { type: Number, default: 1 }, total: { type: Number, default: 0 } })
const emit = defineEmits(['update:page'])
function move(offset) { emit('update:page', Math.min(Math.max(props.page + offset, 1), Math.max(props.totalPages, 1))) }
</script>

<template>
  <nav class="pagination-bar" aria-label="分页">
    <span>共 {{ total }} 条</span>
    <div>
      <button type="button" aria-label="上一页" :disabled="page <= 1" @click="move(-1)"><ChevronLeft :size="18" /></button>
      <strong>{{ page }}</strong><span>/ {{ Math.max(totalPages, 1) }}</span>
      <button type="button" aria-label="下一页" :disabled="page >= totalPages" @click="move(1)"><ChevronRight :size="18" /></button>
    </div>
  </nav>
</template>

<style scoped>
.pagination-bar { min-height: 58px; padding: .7rem .85rem; border-top: 1px solid var(--line-soft); display: flex; align-items: center; justify-content: space-between; gap: 1rem; color: var(--text-muted); font-size: .82rem; background: #fbfcfd; }.pagination-bar > div { display: flex; align-items: center; gap: .42rem; }.pagination-bar button { width: 38px; height: 38px; border: 1px solid var(--line); border-radius: 10px; display: grid; place-items: center; background: #fff; color: var(--ink); cursor: pointer; }.pagination-bar button:disabled { opacity: .4; cursor: not-allowed; }.pagination-bar strong { min-width: 36px; height: 36px; border-radius: 10px; display: grid; place-items: center; background: var(--brand); color: #fff; font-family: var(--font-data); }
</style>
