<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { getCountryByCode, searchCountries } from '../utils/countries'

const props = defineProps({
  modelValue: {
    type: String,
    default: '',
  },
  placeholder: {
    type: String,
    default: '输入国家、地区或代码搜索',
  },
})

const emit = defineEmits(['update:modelValue'])
const rootRef = ref(null)
const inputRef = ref(null)
const open = ref(false)
const query = ref('')
const activeIndex = ref(0)
const invalidMessage = ref('')
let blurTimer = null

const selectedCountry = computed(() => getCountryByCode(props.modelValue))
const filteredCountries = computed(() => {
  return searchCountries(query.value)
})
const listboxId = `country-list-${Math.random().toString(36).slice(2)}`

watch(
  () => props.modelValue,
  () => {
    if (!open.value) query.value = selectedCountry.value?.label || ''
  },
  { immediate: true },
)

function openList() {
  clearTimeout(blurTimer)
  open.value = true
  invalidMessage.value = ''
  query.value = ''
  activeIndex.value = 0
  nextTick(() => inputRef.value?.select())
}

function handleInput(event) {
  query.value = event.target.value
  emit('update:modelValue', '')
  invalidMessage.value = ''
  open.value = true
  activeIndex.value = 0
}

function selectCountry(country) {
  clearTimeout(blurTimer)
  emit('update:modelValue', country.code)
  query.value = country.label
  invalidMessage.value = ''
  open.value = false
}

function handleKeydown(event) {
  if (event.key === 'ArrowDown') {
    event.preventDefault()
    open.value = true
    activeIndex.value = Math.min(activeIndex.value + 1, filteredCountries.value.length - 1)
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    activeIndex.value = Math.max(activeIndex.value - 1, 0)
  } else if (event.key === 'Enter' && open.value && filteredCountries.value[activeIndex.value]) {
    event.preventDefault()
    selectCountry(filteredCountries.value[activeIndex.value])
  } else if (event.key === 'Escape') {
    open.value = false
    query.value = selectedCountry.value?.label || ''
  }
}

function handleBlur() {
  blurTimer = window.setTimeout(() => {
    const hadUnselectedInput = Boolean(query.value.trim()) && !props.modelValue
    open.value = false
    query.value = selectedCountry.value?.label || ''
    invalidMessage.value = hadUnselectedInput ? '请选择列表中的签发国家或地区' : ''
  }, 120)
}

onBeforeUnmount(() => clearTimeout(blurTimer))
</script>

<template>
  <div ref="rootRef" class="country-combobox">
    <div class="country-input-shell" :class="{ open, invalid: invalidMessage }">
      <input
        ref="inputRef"
        data-testid="country-combobox-input"
        :value="query"
        type="text"
        role="combobox"
        aria-label="签发国家或地区"
        autocomplete="off"
        :placeholder="placeholder"
        :aria-expanded="open"
        :aria-controls="listboxId"
        aria-autocomplete="list"
        @focus="openList"
        @click="openList"
        @input="handleInput"
        @keydown="handleKeydown"
        @blur="handleBlur"
      />
      <button type="button" tabindex="-1" aria-label="展开国家和地区列表" @mousedown.prevent="openList">⌄</button>
    </div>

    <div v-if="open" class="country-options" :id="listboxId" role="listbox">
      <button
        v-for="(country, index) in filteredCountries"
        :key="country.code"
        type="button"
        role="option"
        :aria-selected="country.code === modelValue"
        :class="{ active: index === activeIndex, selected: country.code === modelValue }"
        @mousedown.prevent="selectCountry(country)"
        @mouseenter="activeIndex = index"
      >
        <span>{{ country.zhName }} <small>{{ country.enName }}</small></span>
        <strong>{{ country.code }}</strong>
      </button>
      <p v-if="!filteredCountries.length" class="country-empty">没有匹配结果，请换一个名称或代码</p>
    </div>

    <small v-if="invalidMessage" class="country-error">{{ invalidMessage }}</small>
  </div>
</template>

<style scoped>
.country-combobox { position: relative; min-width: 0; }
.country-input-shell { height: 44px; display: grid; grid-template-columns: 1fr 42px; border: 1px solid #d1d5db; border-radius: 8px; background: #fff; transition: border-color 160ms ease, box-shadow 160ms ease; }
.country-input-shell.open { border-color: #3b82f6; box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.12); }
.country-input-shell.invalid { border-color: #dc2626; }
.country-input-shell input { width: 100%; min-width: 0; height: 42px; border: 0 !important; outline: 0; background: transparent; padding: 0 0.75rem; color: #0f172a; font: inherit; box-shadow: none !important; }
.country-input-shell button { border: 0; border-left: 1px solid #e5e7eb; background: transparent; color: #64748b; cursor: pointer; font-size: 1rem; }
.country-options { position: absolute; z-index: var(--z-popover, 80); top: calc(100% + 6px); left: 0; right: 0; max-height: 280px; overflow-y: auto; padding: 0.35rem; border: 1px solid #dbe3ee; border-radius: 10px; background: #fff; box-shadow: 0 16px 36px rgba(15, 23, 42, 0.18); }
.country-options button { width: 100%; display: flex; align-items: center; justify-content: space-between; gap: 0.75rem; border: 0; border-radius: 7px; padding: 0.62rem 0.7rem; background: transparent; color: #334155; text-align: left; cursor: pointer; }
.country-options button:is(.active, :hover) { background: #eff6ff; color: #1d4ed8; }
.country-options button.selected { font-weight: 700; }
.country-options small { color: #64748b; font-weight: 400; }
.country-options strong { flex: none; color: #2563eb; font-size: 0.76rem; letter-spacing: 0.08em; }
.country-empty { margin: 0; padding: 0.9rem 0.7rem; color: #64748b; font-size: 0.88rem; }
.country-error { display: block; margin-top: 0.35rem; color: #dc2626; font-size: 0.78rem; line-height: 1.35; }
@media (prefers-reduced-motion: reduce) { .country-input-shell { transition: none; } }
</style>
