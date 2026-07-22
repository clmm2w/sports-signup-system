<script setup>
import { computed } from 'vue'
import { ArrowUpRight, CalendarRange, MapPin } from '@lucide/vue'
import StatusBadge from './StatusBadge.vue'

const props = defineProps({
  event: { type: Object, required: true },
  featured: { type: Boolean, default: false },
})

const serial = computed(() => `EVT-${String(props.event.id ?? 'NEW').padStart(4, '0')}`)
const actionLabel = computed(() => props.event.status === 'open' ? '立即报名' : '查看赛事')
const dateRange = computed(() => `${props.event.signupStart || '时间待定'} — ${props.event.signupEnd || '时间待定'}`)
</script>

<template>
  <article>
    <RouterLink class="event-pass" :class="{ featured }" :to="`/events/${event.id}`" :aria-label="`${actionLabel}：${event.name}`">
      <div class="pass-stripe" aria-hidden="true"><span></span><span></span><span></span></div>
      <div class="pass-main">
        <header class="pass-head">
          <span class="pass-serial">{{ serial }}</span>
          <StatusBadge :status="event.status" />
        </header>
        <div class="pass-copy">
          <p>SPORT EVENT ACCESS</p>
          <h3>{{ event.name }}</h3>
        </div>
        <dl class="pass-facts">
          <div><dt><MapPin :size="16" aria-hidden="true" />比赛场馆</dt><dd>{{ event.venue || '地点待定' }}</dd></div>
          <div><dt><CalendarRange :size="16" aria-hidden="true" />报名时间</dt><dd>{{ dateRange }}</dd></div>
        </dl>
      </div>
      <span class="pass-action"><span>{{ actionLabel }}</span><ArrowUpRight :size="19" aria-hidden="true" /></span>
    </RouterLink>
  </article>
</template>

<style scoped>
.event-pass { position: relative; min-width: 0; border: 1px solid var(--line, #d7dce4); border-radius: var(--radius-panel, 20px); display: grid; grid-template-columns: 10px minmax(0, 1fr); background: #fff; color: inherit; box-shadow: var(--shadow-card); overflow: hidden; text-decoration: none; transition: transform var(--duration-base) var(--ease-out), box-shadow var(--duration-base) ease, border-color 180ms ease; }
.pass-stripe { display: grid; grid-template-rows: 1.6fr .7fr .7fr; }.pass-stripe span:nth-child(1) { background: var(--brand, #2166f3); }.pass-stripe span:nth-child(2) { background: var(--finish, #b8f238); }.pass-stripe span:nth-child(3) { background: var(--coral, #ff5a4f); }
.pass-main { min-width: 0; padding: 1.1rem 1.15rem .95rem; }.pass-head { display: flex; align-items: center; justify-content: space-between; gap: .75rem; }.pass-serial { color: var(--text-muted); font: 700 .68rem/1 var(--font-data); letter-spacing: .1em; }
.pass-copy { margin-top: 1.3rem; }.pass-copy p { margin: 0 0 .42rem; color: var(--brand); font: 760 .68rem/1 var(--font-data); letter-spacing: .12em; }.pass-copy h3 { margin: 0; color: var(--ink); font-size: clamp(1.2rem, 2vw, 1.55rem); line-height: 1.22; letter-spacing: -.025em; overflow-wrap: anywhere; }
.pass-facts { margin: 1.25rem 0 0; padding-top: .95rem; border-top: 1px dashed #cad2df; display: grid; grid-template-columns: minmax(0,.8fr) minmax(0,1.2fr); gap: .85rem; }.pass-facts div { min-width: 0; }.pass-facts dt { display: flex; align-items: center; gap: .34rem; color: var(--text-muted); font-size: .74rem; }.pass-facts dd { margin: .32rem 0 0; color: var(--text-secondary); font-size: .87rem; font-weight: 650; overflow-wrap: anywhere; }
.pass-action { grid-column: 2; min-height: 50px; border-top: 1px solid var(--line); padding: 0 1.15rem; display: flex; align-items: center; justify-content: space-between; background: #f9fafc; color: var(--ink); font-weight: 740; transition: background 180ms ease, color 180ms ease; }
.event-pass:hover .pass-action { background: var(--brand); color: #fff; }.event-pass:active { transform: scale(.985); }.event-pass:focus-visible { outline: 3px solid var(--focus-ring); outline-offset: 3px; }
.featured { grid-template-columns: 12px minmax(0,1fr); }.featured .pass-copy h3 { font-size: clamp(1.5rem, 3vw, 2.15rem); }.featured .pass-main { padding: 1.4rem; }.featured .pass-action { padding-inline: 1.4rem; }
@media (hover: hover) and (pointer: fine) { .event-pass:hover { transform: translateY(-3px); border-color: #b8c9e6; box-shadow: var(--shadow-lift); } }
@media (max-width: 560px) { .pass-facts { grid-template-columns: 1fr; } }
@media (prefers-reduced-motion: reduce) { .event-pass { transition: box-shadow var(--duration-base) ease, border-color 180ms ease; }.event-pass:hover, .event-pass:active { transform: none; }.pass-action { transition: background 180ms ease, color 180ms ease; } }
</style>
