<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { pcaTextArr } from 'element-china-area-data'

const props = defineProps({
  modelValue: {
    type: String,
    default: '',
  },
  placeholder: {
    type: String,
    default: '请选择所属地区',
  },
})

const emit = defineEmits(['update:modelValue'])

const rootRef = ref(null)
const open = ref(false)
const regionTree = pcaTextArr

const selectedProvince = ref(regionTree[0] || null)
const selectedCity = ref(regionTree[0]?.children?.[0] || null)

function isRegionValueValid(raw) {
  const text = String(raw || '').trim()
  const parts = text.split('/').map((item) => item.trim()).filter(Boolean)
  if (parts.length !== 3) return false

  const [provinceName, cityName, districtName] = parts
  const foundProvince = regionTree.find((item) => item.label === provinceName)
  if (!foundProvince) return false

  const foundCity = foundProvince.children?.find((item) => item.label === cityName)
  if (!foundCity) return false

  const foundDistrict = foundCity.children?.find((item) => item.label === districtName)
  return !!foundDistrict
}

const displayText = computed(() => {
  return isRegionValueValid(props.modelValue) ? props.modelValue : props.placeholder
})

function chooseProvince(province, event) {
  event?.preventDefault()
  selectedProvince.value = province
  selectedCity.value = province?.children?.[0] || null
}

function chooseCity(city, event) {
  event?.preventDefault()
  selectedCity.value = city
}

function chooseDistrict(district, event) {
  event?.preventDefault()
  if (!selectedProvince.value || !selectedCity.value) return

  const value = `${selectedProvince.value.label} / ${selectedCity.value.label} / ${district.label}`
  emit('update:modelValue', value)
  open.value = false
}

function toggleOpen(event) {
  event?.preventDefault()
  open.value = !open.value
}

function clickOutside(event) {
  if (!rootRef.value) return
  if (!rootRef.value.contains(event.target)) {
    open.value = false
  }
}

function syncFromModelValue() {
  const raw = String(props.modelValue || '').trim()

  if (!raw) {
    selectedProvince.value = regionTree[0] || null
    selectedCity.value = regionTree[0]?.children?.[0] || null
    return
  }

  if (!isRegionValueValid(raw)) {
    selectedProvince.value = regionTree[0] || null
    selectedCity.value = regionTree[0]?.children?.[0] || null
    emit('update:modelValue', '')
    return
  }

  const parts = raw.split('/').map((item) => item.trim()).filter(Boolean)
  const [provinceName, cityName] = parts

  const foundProvince = regionTree.find((item) => item.label === provinceName)
  selectedProvince.value = foundProvince || regionTree[0] || null

  const foundCity = foundProvince?.children?.find((item) => item.label === cityName)
  selectedCity.value = foundCity || foundProvince?.children?.[0] || null
}

watch(
  () => props.modelValue,
  () => syncFromModelValue(),
  { immediate: true },
)

onMounted(() => {
  document.addEventListener('click', clickOutside)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', clickOutside)
})
</script>

<template>
  <div class="region-picker" ref="rootRef" @click.stop>
    <button type="button" class="picker-trigger" @click.stop.prevent="toggleOpen">
      <span>{{ displayText }}</span>
      <span class="arrow" :class="{ up: open }">⌄</span>
    </button>

    <div class="picker-panel" v-if="open" @click.stop>
      <ul class="col">
        <li
          v-for="province in regionTree"
          :key="province.value"
          :class="{ active: selectedProvince?.value === province.value }"
          @click.stop.prevent="chooseProvince(province, $event)"
        >
          <span>{{ province.label }}</span>
          <span>›</span>
        </li>
      </ul>

      <ul class="col">
        <li
          v-for="city in selectedProvince?.children || []"
          :key="city.value"
          :class="{ active: selectedCity?.value === city.value }"
          @click.stop.prevent="chooseCity(city, $event)"
        >
          <span>{{ city.label }}</span>
          <span>›</span>
        </li>
      </ul>

      <ul class="col">
        <li
          v-for="district in selectedCity?.children || []"
          :key="district.value"
          @click.stop.prevent="chooseDistrict(district, $event)"
        >
          <span>{{ district.label }}</span>
        </li>
      </ul>
    </div>
  </div>
</template>

<style scoped>
.region-picker {
  position: relative;
}

.picker-trigger {
  width: 100%;
  min-height: 42px;
  border-radius: 10px;
  border: 1px solid rgba(33, 102, 243, 0.24);
  padding: 0.55rem 0.75rem;
  background: #fff;
  color: #374151;
  display: flex;
  align-items: center;
  justify-content: space-between;
  cursor: pointer;
  text-align: left;
}

.picker-trigger span:first-child {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.arrow {
  font-size: 0.9rem;
  transition: transform var(--duration-base) var(--ease-in-out);
}

.arrow.up {
  transform: rotate(180deg);
}

.picker-panel {
  position: fixed;
  z-index: var(--z-popover);
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  width: min(860px, 96vw);
  max-height: 80vh;
  background: #fff;
  border: 1px solid #dbe3ee;
  border-radius: 10px;
  box-shadow: 0 16px 36px rgba(15, 23, 42, 0.18);
  display: grid;
  grid-template-columns: repeat(3, minmax(180px, 1fr));
  overflow: hidden;
}

.col {
  list-style: none;
  margin: 0;
  padding: 0;
  max-height: 260px;
  overflow: auto;
  border-left: 1px solid #eef2f7;
}

.col:first-child {
  border-left: none;
}

.col li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  padding: 0.65rem 0.8rem;
  cursor: pointer;
  color: #374151;
}

.col li:hover {
  background: #f8fafc;
}

.col li.active {
  background: rgba(59, 130, 246, 0.14);
  color: #1d4ed8;
  font-weight: 600;
}

@media (prefers-reduced-motion: reduce) { .arrow { transition: none; } }
</style>
