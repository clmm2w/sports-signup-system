<script setup>
import {ref,computed,onMounted} from 'vue'
import { Trophy, ArrowRight, RefreshCw } from '@lucide/vue'
import {useAuth} from '../composables/useAuth'
import api,{eventApi} from '../utils/api'
const {currentUser}=useAuth()
const manager=computed(()=>['admin','organizer'].includes(currentUser.value?.role))
const events=ref([]),selected=ref(''),rows=ref([]),error=ref(''),busy=ref(false)
const emptyMessage = computed(() => {
  if (!manager.value) return '本学院暂无可报名的运动会'
  if (selected.value) return '尚未配置参赛学院'
  return events.value.length ? '请选择运动会' : '暂无可管理的运动会'
})
const label=s=>({draft:'草稿',pending:'待审核',approved:'已通过',rejected:'已驳回',withdrawn:'已撤回'}[s]||s)
async function load(){busy.value=true;error.value='';try{rows.value=manager.value?(selected.value?(await api.get(`/event/${selected.value}/sports-meet`)).data.submissions:[]):(await api.get('/sports-meet/my')).data}catch(e){error.value=e.message}finally{busy.value=false}}
async function initialize() {
  busy.value = true; error.value = ''
  try {
    if (manager.value) {
      const result = await (currentUser.value.role === 'organizer' ? eventApi.getMyEvents() : eventApi.getList())
      events.value = (result.data || []).filter(event => event.registrationMode === 'SPORTS_MEET')
      selected.value = events.value.some(event => event.id === selected.value) ? selected.value : (events.value[0]?.id || '')
    }
    await load()
  } catch (e) { error.value = e.message || '赛事加载失败，请重试。' }
  finally { busy.value = false }
}
onMounted(initialize)
</script>
<template>
<section class="sports-signups" :aria-busy="busy">
 <header class="sports-heading">
   <h2 :class="{ 'sr-only': manager }"><Trophy :size="21" aria-hidden="true" /> 运动会报名</h2>
   <div v-if="manager" class="sports-event-actions">
     <label>赛事
       <select v-model="selected" :disabled="busy" @change="load">
         <option value="">请选择赛事</option>
         <option v-for="event in events" :key="event.id" :value="event.id">{{ event.name }}</option>
       </select>
     </label>
     <RouterLink v-if="selected" :to="`/admin/sports-meet/${selected}?tab=summary`">审核与导出</RouterLink>
   </div>
   <button type="button" :disabled="busy" @click="load"><RefreshCw :size="15" aria-hidden="true" /> 刷新</button>
 </header>
 <div v-if="error" class="sports-error" role="alert">{{error}} <button :disabled="busy" @click="initialize">重新加载</button></div><p v-else-if="busy" class="sports-empty" role="status">正在加载报名记录…</p>
 <div v-else-if="rows.length" class="sports-cards"><article v-for="r in rows" :key="manager?r.unitId:r.eventId"><header><h3>{{manager?r.unitName:r.eventName}}</h3><span class="sports-status" :class="r.status">{{label(r.status)}}</span></header><p v-if="r.reason" class="sports-reason"><strong>审核意见：</strong>{{r.reason}}</p><RouterLink :to="manager?`/admin/sports-meet/${selected}?unitId=${r.unitId}`:`/events/${r.eventId}/sports-meet`">{{['pending','approved'].includes(r.status)?'查看报名名单':r.status==='rejected'?'修改并重新提交':'继续填报'}} <ArrowRight :size="16" /></RouterLink></article></div>
 <div v-else class="sports-empty">
   <Trophy :size="28" aria-hidden="true" />
   <h3>{{ emptyMessage }}</h3>
   <RouterLink v-if="!manager" to="/">浏览赛事 <ArrowRight :size="16" /></RouterLink>
 </div>
</section>
</template>
<style scoped>
.sports-signups{padding:24px 24px 28px;margin-bottom:0;border-bottom:1px solid #dce4ed;color:#203653}.sports-heading{display:flex;justify-content:space-between;align-items:center;gap:18px;margin-bottom:20px}.sports-event-actions,.sports-event-actions label{display:flex;align-items:center;gap:10px;min-width:0}.sports-event-actions{flex-wrap:wrap;gap:16px}.sports-event-actions label{font-size:13px}.sports-signups h2{display:flex;align-items:center;gap:10px;font-size:18px;margin:0}.sports-signups h2 svg{color:#2457a7}.sports-signups p{color:#69798c;line-height:1.8;font-size:13px;margin:0}.sports-signups button{display:inline-flex;align-items:center;gap:7px;background:white;color:#2457a7;border:1px solid #dce4ed;border-radius:8px;padding:9px 12px;font:inherit;font-size:13px;cursor:pointer}.sports-signups button:disabled{opacity:.5;cursor:not-allowed}.sports-signups select{padding:10px;border:1px solid #dce4ed;border-radius:8px;min-width:0;max-width:100%;font:inherit}.sports-cards{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}.sports-cards article{border:1px solid #dce4ed;background:#fff;border-radius:12px;padding:22px;display:flex;flex-direction:column;align-items:flex-start;gap:14px}.sports-cards article header{display:flex;justify-content:space-between;align-items:flex-start;gap:14px;width:100%}.sports-signups h3{font-size:16px;margin:0;line-height:1.5;overflow-wrap:anywhere}.sports-status{white-space:nowrap;font-size:12px;border-radius:6px;padding:4px 9px;background:#edf1f6;color:#617187}.sports-status.approved{background:#e1f2e9;color:#27704f}.sports-status.pending{background:#fff1d8;color:#906514}.sports-status.rejected{background:#ffebe7;color:#a94438}.sports-signups a{display:inline-flex;align-items:center;gap:8px;font-size:13px;color:#2457a7;text-decoration:none;font-weight:600}.sports-cards a{margin-top:auto;padding-top:4px}.sports-signups .sports-reason{color:#a94438;background:#fff3ef;border-radius:6px;padding:10px;width:100%;box-sizing:border-box}.sports-empty{text-align:center;padding:32px 20px;background:#f6f8fb;border:1px dashed #d4deea;border-radius:12px}.sports-empty svg{color:#7e93af}.sports-empty h3{margin:12px 0 0}.sports-empty a{margin-top:16px}.sports-error{padding:16px;background:#fff0ed;border-radius:8px;color:#a33222}.sports-signups :focus-visible{outline:2px solid #2457a7;outline-offset:3px}.sports-signups{box-sizing:border-box}@media(max-width:700px){.sports-signups{padding:18px 14px 24px}.sports-cards{grid-template-columns:1fr}.sports-heading{align-items:flex-start}.sports-heading>button{flex-shrink:0}.sports-cards article{padding:18px}.sports-cards article header{flex-wrap:wrap}}
</style>
