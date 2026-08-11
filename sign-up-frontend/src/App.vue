<script setup>
import AiAssistant from './components/AiAssistant.vue'
import GlobalToast from './components/GlobalToast.vue'
</script>

<template>
  <RouterView />
  <GlobalToast />
  <AiAssistant />
</template>
