<script setup>
defineProps({
  compact: { type: Boolean, default: false },
  inverse: { type: Boolean, default: false },
})
</script>

<template>
  <span class="brand-mark" :class="{ compact, inverse }" aria-label="博樾赛事">
    <svg class="brand-symbol" viewBox="0 0 48 48" aria-hidden="true">
      <path class="ticket-body" d="M8 5h27a5 5 0 0 1 5 5v7.2a7 7 0 0 0 0 13.6V38a5 5 0 0 1-5 5H8V31.5a7.5 7.5 0 0 0 0-15V5Z" />
      <path class="track-line" d="M17 14h13M17 21h9M17 28h13" />
      <path class="check-line" d="m19 34 4 4 9-10" />
    </svg>
    <span v-if="!compact" class="brand-copy">
      <strong>博樾赛事</strong>
      <small>BOYUE ARENA</small>
    </span>
  </span>
</template>

<style scoped>
.brand-mark {
  display: inline-flex;
  align-items: center;
  gap: 0.72rem;
  color: var(--ink, #101828);
}

.brand-symbol {
  width: 42px;
  height: 42px;
  flex: 0 0 auto;
  overflow: visible;
}

.ticket-body {
  fill: var(--brand, #2166f3);
}

.track-line {
  fill: none;
  stroke: rgba(255, 255, 255, 0.95);
  stroke-width: 2.5;
  stroke-linecap: round;
}

.check-line {
  fill: none;
  stroke: var(--finish, #b8f238);
  stroke-width: 3.25;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.brand-copy {
  display: grid;
  gap: 0.06rem;
}

.brand-copy strong {
  font-size: 1.02rem;
  line-height: 1.1;
  letter-spacing: -0.02em;
}

.brand-copy small {
  color: var(--text-muted, #667085);
  font-family: var(--font-data, ui-monospace, monospace);
  font-size: 0.61rem;
  font-weight: 700;
  letter-spacing: 0.13em;
}

.compact .brand-symbol {
  width: 36px;
  height: 36px;
}

.inverse {
  color: white;
}

.inverse .brand-copy small {
  color: rgba(255, 255, 255, 0.66);
}
</style>
