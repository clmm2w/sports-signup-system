<script setup>
import { computed, provide, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import AiAssistant from './components/AiAssistant.vue'
import GlobalToast from './components/GlobalToast.vue'

const route = useRoute()
const assistantLauncherTarget = shallowRef(null)
provide('setAssistantLauncherTarget', element => {
  assistantLauncherTarget.value = element
})
const eventViewKey = computed(() => {
  if (route.name === 'event-detail') return JSON.stringify([route.name, route.params.eventId])
  if (route.name === 'unit-sports-meet') {
    return JSON.stringify([route.name, route.params.eventId, route.query.unitId, route.query.tab])
  }
  return undefined
})
</script>

<template>
  <RouterView :key="eventViewKey" />
  <GlobalToast />
  <AiAssistant :launcher-target="assistantLauncherTarget" />
</template>
