<script setup>
defineProps({
  modelValue: { type: [String, Number, Boolean], required: true },
  options: { type: Array, required: true },
  label: { type: String, default: '选择选项' },
})

defineEmits(['update:modelValue'])
</script>

<template>
  <div class="segmented-control" role="tablist" :aria-label="label">
    <button
      v-for="option in options"
      :key="option.value"
      type="button"
      role="tab"
      :aria-selected="modelValue === option.value"
      :disabled="option.disabled"
      :class="{ active: modelValue === option.value }"
      @click="$emit('update:modelValue', option.value)"
    >
      <component v-if="option.icon" :is="option.icon" :size="17" aria-hidden="true" />
      <span>{{ option.label }}</span>
    </button>
  </div>
</template>

<style scoped>
.segmented-control { min-height: 48px; padding: 4px; border: 1px solid var(--line-soft); border-radius: 14px; display: flex; gap: 4px; background: var(--surface-soft); }.segmented-control button { min-height: 38px; flex: 1; border: 0; border-radius: 10px; padding: 0 .75rem; display: inline-flex; align-items: center; justify-content: center; gap: .4rem; background: transparent; color: var(--text-muted); font: inherit; font-size: .85rem; font-weight: 680; cursor: pointer; transition: transform var(--duration-press) var(--ease-out), background var(--duration-fast) ease, color var(--duration-fast) ease, box-shadow var(--duration-fast) ease; }.segmented-control button.active { background: #fff; color: var(--brand); box-shadow: 0 3px 12px rgba(16,24,40,.08); }.segmented-control button:disabled { opacity: .5; cursor: not-allowed; }
</style>
