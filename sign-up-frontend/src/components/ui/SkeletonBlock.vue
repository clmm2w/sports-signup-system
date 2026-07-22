<script setup>
defineProps({ height: { type: String, default: '1rem' }, radius: { type: String, default: '12px' } })
</script>

<template><span class="skeleton-block" :style="{ height, borderRadius: radius }" aria-hidden="true"></span></template>

<style scoped>
.skeleton-block { position: relative; width: 100%; display: block; overflow: hidden; background: #e8ebf0; }
.skeleton-block::after { content: ''; position: absolute; inset: 0; background: linear-gradient(90deg,transparent,rgba(255,255,255,.72),transparent); transform: translateX(-100%); animation: skeleton-shimmer 1.35s linear infinite; }
@keyframes skeleton-shimmer { to { transform: translateX(100%); } }
@media (prefers-reduced-motion: reduce) { .skeleton-block::after { display: none; } }
</style>
