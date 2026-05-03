<script setup>
import GlobalToast from './components/GlobalToast.vue'
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <RouterView v-slot="{ Component, route: currentRoute }">
    <Transition v-if="!currentRoute.path.startsWith('/admin')" name="route-smooth" mode="out-in" appear>
      <component :is="Component" :key="currentRoute.fullPath" />
    </Transition>
    <component v-else :is="Component" :key="currentRoute.fullPath" />
  </RouterView>
  <GlobalToast />
</template>

<style>
.route-smooth-enter-active,
.route-smooth-leave-active {
  transition: opacity 0.32s cubic-bezier(0.22, 1, 0.36, 1), transform 0.32s cubic-bezier(0.22, 1, 0.36, 1), filter 0.32s ease;
  will-change: opacity, transform, filter;
}

.route-smooth-enter-from {
  opacity: 0;
  transform: translate3d(0, 14px, 0) scale(0.995);
  filter: blur(2px);
}

.route-smooth-leave-to {
  opacity: 0;
  transform: translate3d(0, -10px, 0) scale(0.997);
  filter: blur(1px);
}
</style>
