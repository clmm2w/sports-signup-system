<script setup>
import { computed, useId } from 'vue'

const props = defineProps({
  modelValue: { type: [String, Number], default: '' },
  label: { type: String, required: true },
  type: { type: String, default: 'text' },
  placeholder: { type: String, default: '' },
  hint: { type: String, default: '' },
  error: { type: String, default: '' },
  disabled: { type: Boolean, default: false },
  required: { type: Boolean, default: false },
})

const emit = defineEmits(['update:modelValue'])
const uid = useId()
const fieldId = `app-field-${uid}`
const messageId = `${fieldId}-message`
const message = computed(() => props.error || props.hint)
</script>

<template>
  <label class="app-field" :for="fieldId">
    <span class="field-label">{{ label }}<em v-if="required" aria-hidden="true">*</em></span>
    <span class="field-control" :class="{ invalid: error }">
      <slot name="prefix" />
      <input
        :id="fieldId"
        :value="modelValue"
        :type="type"
        :placeholder="placeholder"
        :disabled="disabled"
        :required="required"
        :aria-invalid="error ? 'true' : undefined"
        :aria-describedby="message ? messageId : undefined"
        @input="emit('update:modelValue', $event.target.value)"
      />
      <slot name="suffix" />
    </span>
    <small v-if="message" :id="messageId" :class="{ error }">{{ message }}</small>
  </label>
</template>

<style scoped>
.app-field { display: grid; gap: .42rem; color: var(--ink); }.field-label { color: var(--text-secondary); font-size: .8rem; font-weight: 680; }.field-label em { margin-left: .2rem; color: var(--danger); font-style: normal; }.field-control { min-height: 46px; border: 1px solid #cbd2dc; border-radius: var(--radius-control); padding: 0 .8rem; display: flex; align-items: center; gap: .5rem; background: #fff; color: var(--text-muted); transition: border-color 160ms ease, box-shadow 160ms ease; }.field-control:focus-within { border-color: var(--brand); box-shadow: 0 0 0 4px var(--focus-ring); }.field-control.invalid { border-color: #ef8b84; }.field-control input { min-width: 0; width: 100%; height: 44px; border: 0; outline: 0; background: transparent; color: var(--ink); }.app-field small { color: var(--text-muted); font-size: .75rem; }.app-field small.error { color: var(--danger); }
</style>
