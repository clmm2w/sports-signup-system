<script setup>
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { X } from '@lucide/vue'

const props = defineProps({
  open: { type: Boolean, default: false },
  title: { type: String, default: '' },
  size: { type: String, default: 'medium' },
  dismissible: { type: Boolean, default: true },
})

const emit = defineEmits(['update:open', 'close', 'after-close'])
const panel = ref(null)
let restoreTarget = null
let previousOverflow = ''

const focusableSelector = 'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

function requestClose() {
  if (!props.dismissible) return
  emit('update:open', false)
  emit('close')
}

function handleKeydown(event) {
  if (event.key === 'Escape') {
    event.preventDefault()
    requestClose()
    return
  }
  if (event.key !== 'Tab' || !panel.value) return
  const focusable = [...panel.value.querySelectorAll(focusableSelector)]
  if (!focusable.length) {
    event.preventDefault()
    panel.value.focus()
    return
  }
  const first = focusable[0]
  const last = focusable[focusable.length - 1]
  if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus() }
  else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus() }
}

watch(() => props.open, async (open) => {
  if (open) {
    restoreTarget = document.activeElement
    previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    await nextTick()
    const first = panel.value?.querySelector(focusableSelector)
    ;(first || panel.value)?.focus()
  } else {
    document.body.style.overflow = previousOverflow
    restoreTarget?.focus?.()
    emit('after-close')
  }
})

onBeforeUnmount(() => { document.body.style.overflow = previousOverflow })
</script>

<template>
  <Teleport to="body">
    <Transition name="dialog-materialize">
      <div v-if="open" class="dialog-layer" @keydown="handleKeydown">
        <button v-if="dismissible" class="dialog-scrim" type="button" aria-label="关闭弹窗" @click="requestClose"></button>
        <section ref="panel" class="dialog-panel" :class="`size-${size}`" role="dialog" aria-modal="true" :aria-label="title" tabindex="-1">
          <header class="dialog-head">
            <div><slot name="eyebrow" /><h2>{{ title }}</h2></div>
            <button v-if="dismissible" class="dialog-close" type="button" aria-label="关闭" @click="requestClose"><X :size="20" /></button>
          </header>
          <div class="dialog-body"><slot /></div>
          <footer v-if="$slots.footer" class="dialog-footer"><slot name="footer" /></footer>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.dialog-layer { position: fixed; inset: 0; z-index: var(--z-modal, 1000); display: grid; place-items: center; padding: clamp(0.75rem, 3vw, 2rem); }
.dialog-scrim { position: absolute; inset: 0; width: 100%; height: 100%; border: 0; background: rgba(9, 16, 29, 0.48); backdrop-filter: blur(7px) saturate(120%); cursor: default; }
.dialog-panel { position: relative; width: min(100%, 620px); max-height: min(88vh, 860px); border: 1px solid rgba(255,255,255,.86); border-radius: 24px; background: rgba(255,255,255,.96); box-shadow: 0 32px 90px rgba(16,24,40,.24); overflow: auto; outline: none; }
.size-small { max-width: 440px; }.size-large { max-width: 960px; }.size-full { max-width: 1240px; }
.dialog-head { position: sticky; top: 0; z-index: 2; padding: 1.1rem 1.25rem; display: flex; align-items: center; justify-content: space-between; gap: 1rem; background: rgba(255,255,255,.86); backdrop-filter: blur(18px) saturate(160%); }
.dialog-head h2 { margin: 0; color: var(--ink, #101828); font-size: 1.2rem; letter-spacing: -.02em; }
.dialog-close { width: 40px; height: 40px; border: 0; border-radius: 50%; display: grid; place-items: center; background: var(--surface-soft, #edf1f6); color: var(--ink, #101828); cursor: pointer; transition: transform var(--duration-press) var(--ease-out), background var(--duration-fast) ease; }
.dialog-close:active { transform: scale(.97); }.dialog-close:focus-visible { outline: 3px solid var(--focus-ring); }
.dialog-body { padding: 0 1.25rem 1.25rem; }.dialog-footer { position: sticky; bottom: 0; padding: 1rem 1.25rem; display: flex; justify-content: flex-end; gap: .65rem; background: rgba(255,255,255,.9); backdrop-filter: blur(18px); border-top: 1px solid var(--line, #d7dce4); }
.dialog-materialize-enter-active { transition: opacity var(--duration-base) var(--ease-out); }
.dialog-materialize-leave-active { transition: opacity var(--duration-fast) var(--ease-out); }
.dialog-materialize-enter-active .dialog-panel { transition: transform var(--duration-panel) var(--ease-out), opacity var(--duration-base) var(--ease-out); }
.dialog-materialize-leave-active .dialog-panel { transition: transform 180ms var(--ease-out), opacity var(--duration-fast) var(--ease-out); }
.dialog-materialize-enter-from, .dialog-materialize-leave-to { opacity: 0; }
.dialog-materialize-enter-from .dialog-panel, .dialog-materialize-leave-to .dialog-panel { opacity: 0; transform: translateY(12px) scale(.98); }
@media (max-width: 620px) { .dialog-layer { padding: .5rem; align-items: end; }.dialog-panel { width: 100%; max-height: 94vh; border-radius: 24px 24px 16px 16px; }.dialog-materialize-enter-from .dialog-panel, .dialog-materialize-leave-to .dialog-panel { transform: translateY(36px); } }
@media (prefers-reduced-motion: reduce) { .dialog-materialize-enter-active, .dialog-materialize-leave-active, .dialog-materialize-enter-active .dialog-panel, .dialog-materialize-leave-active .dialog-panel { transition: opacity 120ms var(--ease-out); }.dialog-materialize-enter-from .dialog-panel, .dialog-materialize-leave-to .dialog-panel { transform: none; } }
@media (prefers-reduced-transparency: reduce) { .dialog-scrim { backdrop-filter: none; }.dialog-panel, .dialog-head, .dialog-footer { background: #fff; backdrop-filter: none; } }
</style>
