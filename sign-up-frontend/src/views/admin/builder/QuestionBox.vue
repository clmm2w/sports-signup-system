<script setup>
import { computed, ref, watch } from 'vue'
import { Check, ChevronLeft, ChevronRight, CircleHelp } from '@lucide/vue'

const props = defineProps({ questions: Array, busy: Boolean, proposed: Object })
const emit = defineEmits(['confirm'])
const selections = ref({})
const current = ref(0)
const question = computed(() => props.questions[current.value])
const done = computed(() => props.questions.every(q => selections.value[q.id]))
watch(() => props.questions, list => {
  current.value = Math.max(0, Math.min(current.value, list.length - 1))
  selections.value = Object.fromEntries(list.filter(q => q.choices.some(c => c.key === selections.value[q.id]))
    .map(q => [q.id, selections.value[q.id]]))
})

function submit() {
  if (!done.value) {
    const next = props.questions.findIndex((q, i) => i > current.value && !selections.value[q.id])
    current.value = next >= 0 ? next : props.questions.findIndex(q => !selections.value[q.id])
    return
  }
  const edits = props.questions.map(q => ({ field: 'answer', group: q.id, value: selections.value[q.id] }))
  const text = props.questions.map(q => q.choices.find(c => c.key === selections.value[q.id]).label).join('，')
  emit('confirm', { message: text, edits })
}
</script>

<template>
  <section v-if="question" class="clarify" aria-label="待确认规则">
    <div class="question-nav">
      <CircleHelp :size="16" /> <strong>需要你确认</strong>
      <div v-if="questions.length > 1" class="question-pages">
        <button class="tool" :disabled="!current || busy" aria-label="上一条" @click="current--"><ChevronLeft /></button>
        <span>{{ current + 1 }} / {{ questions.length }}</span>
        <button class="tool" :disabled="current === questions.length - 1 || busy" aria-label="下一条" @click="current++"><ChevronRight /></button>
      </div>
    </div>
    <p aria-live="polite">{{ question.title }}</p>
    <label v-for="choice in question.choices" :key="choice.key" class="choice" :class="{ chosen: selections[question.id] === choice.key }">
      <input v-model="selections[question.id]" type="radio" :value="choice.key" :name="question.id" :disabled="busy" />
      <span>{{ choice.label }}</span>
      <small v-if="proposed?.[question.id] === choice.key">根据你的回复建议</small>
      <Check v-if="selections[question.id] === choice.key" :size="15" />
    </label>
    <div class="question-bottom">
      <span>核对后选择一项</span>
      <button class="primary" :disabled="!selections[question.id] || busy" @click="submit">
        {{ done ? '确认选择' : '继续' }}<ChevronRight :size="15" />
      </button>
    </div>
  </section>
</template>
