<script setup>
import { CircleCheck, CircleX } from '@lucide/vue'
import { useToast } from '../composables/useToast'

const { toastState } = useToast()
</script>

<template>
  <Transition name="global-toast-fade">
    <div
      v-if="toastState.visible"
      :class="['global-toast', toastState.type === 'error' ? 'error' : 'success']"
      :role="toastState.type === 'error' ? 'alert' : 'status'"
      aria-live="polite"
    >
      <CircleX v-if="toastState.type === 'error'" :size="18" aria-hidden="true" />
      <CircleCheck v-else :size="18" aria-hidden="true" />
      <span>{{ toastState.message }}</span>
    </div>
  </Transition>
</template>

<style scoped>
.global-toast {
  position: fixed;
  top: 1rem;
  left: 50%;
  transform: translateX(-50%);
  z-index: var(--z-toast);
  min-height: 46px;
  border-radius: 14px;
  padding: 0.64rem 0.9rem;
  display: flex;
  align-items: center;
  gap: .5rem;
  font-weight: 680;
  box-shadow: 0 16px 42px rgba(15, 23, 42, 0.18);
  border: 1px solid transparent;
  max-width: calc(100vw - 2rem);
  text-align: left;
  backdrop-filter: blur(18px) saturate(150%);
}

.global-toast.success {
  border-color: #bde69f;
  background: rgba(239, 251, 234, 0.94);
  color: #176b3a;
}

.global-toast.error {
  border-color: #ffc6c2;
  background: rgba(255, 241, 240, 0.94);
  color: #9f2924;
}

.global-toast-fade-enter-active { transition: opacity var(--duration-base) var(--ease-out), transform var(--duration-base) var(--ease-out); }
.global-toast-fade-leave-active { transition: opacity var(--duration-fast) var(--ease-out), transform var(--duration-fast) var(--ease-out); }

.global-toast-fade-enter-from,
.global-toast-fade-leave-to {
  opacity: 0;
  transform: translate(-50%, -8px);
}

@media (prefers-reduced-motion: reduce) {
  .global-toast-fade-enter-active,
  .global-toast-fade-leave-active { transition: opacity 120ms var(--ease-out); }
  .global-toast-fade-enter-from,
  .global-toast-fade-leave-to { transform: translateX(-50%); }
}

@media (prefers-reduced-transparency: reduce) {
  .global-toast { backdrop-filter: none; }
}
</style>
