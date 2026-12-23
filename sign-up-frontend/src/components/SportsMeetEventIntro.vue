<script setup>
import { computed } from 'vue'
import { ArrowLeft, ArrowRight, CalendarDays, FileText, Trophy } from '@lucide/vue'
import BrandMark from './ui/BrandMark.vue'
import { useAuth } from '../composables/useAuth'
defineEmits(['regulation'])
const props = defineProps({ event: { type: Object, required: true }, downloading: Boolean })
const { currentUser } = useAuth()
const eligible = computed(() => currentUser.value?.role === 'user' && currentUser.value?.unitId && (!currentUser.value.userType || currentUser.value.userType === 'unit_admin'))
const date = value => value ? String(value).replace('T', ' ').slice(0, 16) : '待公布'
</script>
<template>
  <main class="sports-intro">
    <header class="intro-nav"><BrandMark compact /><RouterLink to="/"><ArrowLeft :size="16" /> 返回赛事列表</RouterLink></header>
    <section class="intro-hero">
      <div class="intro-copy">
        <h1>{{ event.name }}</h1>
        <div class="intro-actions">
          <RouterLink v-if="eligible" class="intro-primary" :to="`/events/${event.id}/sports-meet`">
            进入本学院报名 <ArrowRight :size="18" />
          </RouterLink>
          <RouterLink v-else-if="!currentUser" class="intro-primary" :to="{ path: '/login', query: { redirect: `/events/${event.id}/sports-meet` } }">
            登录后报名 <ArrowRight :size="18" />
          </RouterLink>
          <p v-else class="intro-permission">仅本学院单位管理员可报名</p>
          <RouterLink v-if="eligible" to="/unit-detail?tab=signup">查看报名记录</RouterLink>
        </div>
      </div>
      <div class="intro-track" aria-hidden="true">
        <div></div><div></div><div></div>
        <Trophy :size="52" :stroke-width="1.3" />
      </div>
    </section>
    <section class="intro-dates" aria-label="赛事时间"><div><CalendarDays :size="21" /><section><h2>报名时间</h2><p>{{ date(event.signupStart) }} — {{ date(event.signupEnd) }}</p><small>北京时间</small></section></div><div><CalendarDays :size="21" /><section><h2>比赛时间</h2><p>{{ date(event.gameStart) }} — {{ date(event.gameEnd) }}</p><small v-if="event.location || event.address">{{ event.location || event.address }}</small></section></div></section>
    <div class="intro-bottom">
      <aside class="intro-rules">
        <FileText :size="25" aria-hidden="true" />
        <h2>竞赛规程</h2>
        <button v-if="event.hasRegulation" type="button" :disabled="downloading" @click="$emit('regulation')">
          {{ downloading ? '正在准备规程…' : '查看规程' }} <ArrowRight :size="16" />
        </button>
        <p v-else>暂未发布</p>
      </aside>
    </div>
  </main>
</template>
<style scoped>
.sports-intro{--blue:#2457a7;--ink:#203653;--muted:#69798c;max-width:1120px;margin:auto;padding:28px 32px 64px;color:var(--ink);font-family:"PingFang SC","Microsoft YaHei",sans-serif}.intro-nav{display:flex;align-items:center;justify-content:space-between;gap:20px;margin-bottom:34px}.sports-intro a{color:var(--blue);text-decoration:none}.intro-nav a,.intro-actions a,.intro-rules button{display:inline-flex;align-items:center;gap:10px;font-size:14px}.intro-hero{display:grid;grid-template-columns:1fr 300px;min-height:280px;background:#eaf0f8;border:1px solid #dce5f1;border-radius:22px;overflow:hidden}.intro-copy{align-self:center;padding:38px 40px;position:relative;z-index:1}.intro-copy h1{font-family:"Avenir Next","PingFang SC",sans-serif;font-size:clamp(28px,4vw,42px);letter-spacing:-.04em;line-height:1.3;margin:0;overflow-wrap:anywhere}.intro-copy p{line-height:1.8;color:var(--muted);font-size:14px}.intro-actions{display:flex;gap:24px;align-items:center;flex-wrap:wrap;margin-top:26px}.intro-actions .intro-primary{background:var(--blue);color:white;padding:14px 20px;border-radius:10px;font-weight:600}.intro-track{position:relative;overflow:hidden;background:#dfe8f5;display:flex;align-items:center;justify-content:center;color:var(--blue)}.intro-track div{position:absolute;width:190px;height:360px;border:2px solid #fafcff;border-radius:120px;transform:rotate(28deg)}.intro-track div:nth-child(2){width:240px;height:410px}.intro-track div:nth-child(3){width:290px;height:460px}.intro-track svg{z-index:1;background:#dfe8f5;padding:20px;box-sizing:content-box}.intro-dates{display:grid;grid-template-columns:1fr 1fr;margin:24px 0 34px;border-bottom:1px solid #dce4ed;padding:4px 0 28px;gap:24px}.intro-dates>div{display:flex;gap:16px;padding:8px}.intro-dates svg{color:var(--blue);flex-shrink:0;margin-top:3px}.sports-intro h2{font-size:17px;margin:0 0 12px}.intro-dates h2{font-size:13px;color:var(--muted);margin-bottom:8px}.intro-dates p{font-size:14px;font-variant-numeric:tabular-nums;margin:0 0 8px;line-height:1.8}.sports-intro small{font-size:12px;color:var(--muted)}.intro-bottom{display:grid;grid-template-columns:1fr}.intro-rules p{font-size:13px;line-height:1.8;color:var(--muted);margin:0}.intro-rules{padding:28px;background:white;border:1px solid #dce4ed;border-radius:16px;align-self:start}.intro-rules>svg{color:var(--blue);margin-bottom:18px}.intro-rules button{padding:10px 14px;border:1px solid #cbd8e9;border-radius:8px;background:white;color:var(--blue);cursor:pointer}.sports-intro :focus-visible{outline:3px solid #2457a7;outline-offset:4px}.sports-intro a:hover,.intro-rules button:hover{filter:brightness(.85)}@media(max-width:700px){.sports-intro{padding:20px 18px 40px}.intro-nav{margin-bottom:22px}.intro-hero{grid-template-columns:1fr}.intro-track{display:none}.intro-copy{padding:25px}.intro-dates,.intro-bottom{grid-template-columns:1fr;gap:16px}.intro-actions{gap:18px}.intro-rules{margin-top:8px}}
</style>
