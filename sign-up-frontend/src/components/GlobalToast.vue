<script setup>
import { useToast } from '../composables/useToast'

const { toastState } = useToast()
</script>

<template>
  <Transition name="global-toast-fade">
    <div
      v-if="toastState.visible"
      :class="['global-toast', toastState.type === 'error' ? 'error' : 'success']"
    >
      {{ toastState.message }}
    </div>
  </Transition>
</template>

<style scoped>
.global-toast {
  position: fixed;
  top: 1rem;
  left: 50%;
  transform: translateX(-50%);
  z-index: 10000;
  border-radius: 999px;
  padding: 0.54rem 1.1rem;
  font-weight: 600;
  box-shadow: 0 10px 26px rgba(15, 23, 42, 0.18);
  border: 1px solid transparent;
  max-width: calc(100vw - 2rem);
  text-align: center;
}

.global-toast.success {
  border-color: rgba(22, 163, 74, 0.45);
  background: rgba(240, 253, 244, 0.98);
  color: #166534;
}

.global-toast.error {
  border-color: rgba(220, 38, 38, 0.45);
  background: rgba(254, 242, 242, 0.98);
  color: #991b1b;
}

.global-toast-fade-enter-active,
.global-toast-fade-leave-active {
  transition: opacity 0.28s ease, transform 0.28s ease;
}

.global-toast-fade-enter-from,
.global-toast-fade-leave-to {
  opacity: 0;
  transform: translate(-50%, -8px);
}
</style>
