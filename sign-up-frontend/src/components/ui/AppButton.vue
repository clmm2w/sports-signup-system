<script setup>
import { LoaderCircle } from '@lucide/vue'

defineProps({
  variant: { type: String, default: 'primary' },
  size: { type: String, default: 'medium' },
  loading: { type: Boolean, default: false },
  disabled: { type: Boolean, default: false },
  type: { type: String, default: 'button' },
})

defineEmits(['click'])
</script>

<template>
  <button
    :type="type"
    class="app-button"
    :class="[`is-${variant}`, `is-${size}`, { 'is-loading': loading }]"
    :disabled="disabled || loading"
    @click="$emit('click', $event)"
  >
    <LoaderCircle v-if="loading" :size="18" class="button-spinner" aria-hidden="true" />
    <slot name="icon" />
    <span><slot /></span>
  </button>
</template>

<style scoped>
.app-button {
  min-height: 44px;
  border: 1px solid transparent;
  border-radius: var(--radius-control, 12px);
  padding: 0 1rem;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.48rem;
  font: inherit;
  font-weight: 720;
  cursor: pointer;
  transition: transform var(--duration-press) var(--ease-out), box-shadow var(--duration-fast) ease, background-color var(--duration-fast) ease, border-color var(--duration-fast) ease;
  -webkit-tap-highlight-color: transparent;
}

.app-button:active:not(:disabled) { transform: scale(0.97); }
.app-button:focus-visible { outline: 3px solid var(--focus-ring, rgba(33, 102, 243, 0.28)); outline-offset: 2px; }
.app-button:disabled { cursor: not-allowed; opacity: 0.52; }
.is-primary { background: var(--brand, #2166f3); color: #fff; box-shadow: 0 8px 18px rgba(33, 102, 243, 0.2); }
.is-primary:hover:not(:disabled) { background: var(--brand-strong, #174fbd); box-shadow: 0 10px 24px rgba(33, 102, 243, 0.26); }
.is-secondary { background: #fff; color: var(--ink, #101828); border-color: var(--line, #d7dce4); }
.is-secondary:hover:not(:disabled) { border-color: var(--brand, #2166f3); color: var(--brand, #2166f3); }
.is-quiet { background: transparent; color: var(--text-secondary, #475467); }
.is-quiet:hover:not(:disabled) { background: var(--surface-soft, #edf1f6); color: var(--ink, #101828); }
.is-danger { background: var(--danger, #d92d20); color: #fff; }
.is-small { min-height: 36px; border-radius: 10px; padding: 0 0.78rem; font-size: 0.875rem; }
.is-large { min-height: 50px; padding: 0 1.25rem; }
.button-spinner { animation: spin 0.8s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .app-button { transition: box-shadow var(--duration-fast) ease, background-color var(--duration-fast) ease, border-color var(--duration-fast) ease; } .button-spinner { animation-duration: 1.4s; } }
</style>
