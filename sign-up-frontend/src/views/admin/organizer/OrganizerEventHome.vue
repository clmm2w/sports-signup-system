<script setup>
import { useRouter } from 'vue-router'
const sportsRouter = useRouter()
import { computed, ref, onMounted } from 'vue'
import { MapPin } from '@lucide/vue'
import { useToast } from '../../../composables/useToast'
import { useAuth } from '../../../composables/useAuth'
import { useSignupExport } from '../../../composables/useSignupExport'
import { useOrderBook } from '../../../composables/useOrderBook'
import { useBadgeExport } from '../../../composables/useBadgeExport'
import { useWeighInSheetExport } from '../../../composables/useWeighInSheetExport'
import { findBackofficeSelectedEvent, setBackofficeSelectedEvent } from '../../../composables/useBackofficeEventContext'
import { loadEventContestConfig, eventApi, contestGroupApi, contestGroupItemApi, contestApi, signupApi } from '../../../utils/api'
import TeamScoringEditor from '../../../components/TeamScoringEditor.vue'
import EventConfigEditor from '../../../components/EventConfigEditor.vue'
import EventRegulationPanel from '../../../components/EventRegulationPanel.vue'
import BuilderManualChecks from '../builder/BuilderManualChecks.vue'
import BadgeTemplatePanel from '../../../components/BadgeTemplatePanel.vue'
import { buildContestDisplayGroups, downloadEventConfigTemplate, loadProjectCatalog, parseEventConfigWorkbook } from '../../../utils/projectCatalog'
import { loadXlsx } from '../../../utils/xlsxLoader'
import { getThumbnailUrl } from '../../../utils/imageUrl'

const { showToast } = useToast()
const { currentUser } = useAuth()
const { exportSingleEvent, signupExporting, signupExportProgressLabel } = useSignupExport()
const { exportGeneratedOrderBook, orderBookExporting, orderBookExportProgressLabel } = useOrderBook()
const {
  exportBadges,
  downloadCurrentBadges,
  badgeExportTask,
  badgeExporting,
  badgeExportLabel,
} = useBadgeExport()
const { exportWeighInSheet, weighInSheetExporting, weighInSheetExportProgressLabel } = useWeighInSheetExport()

const loading = ref(false)
const adminEventList = ref([])
const adminEventSearch = ref('')
const adminEventSelectedId = ref(null)
const adminContestGroups = ref([])
const adminContestOpenKeys = ref(new Set())
const showOrderBookFormatModal = ref(false)
const showConfigEditor = ref(false)
const projectCatalog = ref([])

const adminEventOptions = computed(() => {
  const word = adminEventSearch.value.trim().toLowerCase()
  if (!word) return adminEventList.value
  return adminEventList.value.filter((item) => item.name.toLowerCase().includes(word))
})

const adminSelectedEvent = computed(() => {
  return adminEventList.value.find((item) => item.id === adminEventSelectedId.value) || adminEventList.value[0] || null
})

const isSportsMeet = computed(() => adminSelectedEvent.value?.registrationMode === 'SPORTS_MEET')

function openSportsMeet() {
  sportsRouter.push(`/admin/sports-meet/${adminEventSelectedId.value}`)
}

async function loadEvents() {
  loading.value = true
  try {
    projectCatalog.value = await loadProjectCatalog(contestApi)
    const res = await eventApi.getMyEvents()
    adminEventList.value = (res.data || []).filter(event => event.auditStatus === 'approved')
    if (adminEventList.value.length > 0) {
      const storedEvent = findBackofficeSelectedEvent(adminEventList.value, currentUser.value)
      adminEventSelectedId.value = storedEvent?.id || adminEventList.value[0].id
      setBackofficeSelectedEvent(adminSelectedEvent.value, currentUser.value)
      await loadContestGroups(adminEventSelectedId.value)
    } else {
      adminEventSelectedId.value = null
      adminContestGroups.value = []
      adminContestOpenKeys.value = new Set()
    }
  } catch (error) {
    console.error('加载赛事列表失败:', error)
    showToast('加载赛事列表失败', 'error')
  } finally {
    loading.value = false
  }
}

async function loadContestGroups(eventId) {
  if (adminEventList.value.find(e => Number(e.id) === Number(eventId))?.registrationMode === 'SPORTS_MEET') {
    adminContestGroups.value = []
    adminContestOpenKeys.value = new Set()
    return
  }
  try {
    const [contestRes, groupRes, itemRes] = await loadEventContestConfig(eventId)

    adminContestGroups.value = buildContestDisplayGroups(groupRes.data || [], contestRes.data || [], itemRes.data || [], { includeEmpty: true })
    if (adminContestGroups.value.length > 0) {
      adminContestOpenKeys.value = new Set(adminContestGroups.value.map((g) => g.key))
    }
  } catch (error) {
    console.error('加载组别列表失败:', error)
    showToast('加载组别列表失败: ' + (error.message || '未知错误'), 'error')
    adminContestGroups.value = []
  }
}

function getContestRowGridStyle(row) {
  const columnCount = Math.max(row?.displayCells?.length || 1, 1)
  return {
    '--admin-contest-grid-template': `280px repeat(${columnCount}, minmax(0, 1fr))`
  }
}

async function chooseAdminEvent() {
  if (adminEventSelectedId.value) {
    setBackofficeSelectedEvent(adminSelectedEvent.value, currentUser.value)
    await loadContestGroups(adminEventSelectedId.value)
  }
}

async function handleRegulationUpdated() {
  setBackofficeSelectedEvent(adminSelectedEvent.value, currentUser.value)
  await loadEvents()
}

async function searchAdminEvent() {
  if (!adminEventOptions.value.length) {
    showToast('未找到匹配赛事', 'error')
    return
  }
  adminEventSelectedId.value = adminEventOptions.value[0].id
  adminEventSearch.value = adminEventOptions.value[0].name
  setBackofficeSelectedEvent(adminEventOptions.value[0], currentUser.value)
  await loadContestGroups(adminEventSelectedId.value)
}

function isAdminContestOpen(key) {
  return adminContestOpenKeys.value.has(key)
}

function toggleAdminContest(key) {
  const next = new Set(adminContestOpenKeys.value)
  if (next.has(key)) next.delete(key)
  else next.add(key)
  adminContestOpenKeys.value = next
}

async function adminDownloadSignup() {
  await exportSingleEvent(
    adminEventSelectedId.value,
    adminSelectedEvent.value,
    (id, onDownloadProgress) => signupApi.getFullInfoByEventId(id, onDownloadProgress),
    showToast
  )
}

async function handleExportOrderBook() {
  if (!adminEventSelectedId.value) {
    showToast('请先选择赛事', 'error')
    return
  }
  showOrderBookFormatModal.value = true
}

function closeOrderBookFormatModal() {
  showOrderBookFormatModal.value = false
}

async function confirmExportOrderBook(format) {
  showOrderBookFormatModal.value = false
  await exportGeneratedOrderBook(adminEventSelectedId.value, showToast, format)
}

async function exportCurrentEventBadges(selection) {
  if (!adminEventSelectedId.value) {
    showToast('请先选择赛事', 'error')
    return
  }
  await exportBadges({ ...selection, eventId: adminEventSelectedId.value }, showToast)
}

function openBadgeTemplatePanel() {
  document.getElementById('badge-template-panel')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

async function exportCurrentWeighInSheet() {
  await exportWeighInSheet(adminEventSelectedId.value, adminSelectedEvent.value, showToast)
}

async function adminDownloadConfigTemplate() {
  const XLSX = await loadXlsx()
  downloadEventConfigTemplate(XLSX, projectCatalog.value.length ? projectCatalog.value : undefined)
  showToast('配置模板下载成功', 'success')
}

function openConfigEditor() {
  if (!adminEventSelectedId.value) {
    showToast('请先选择赛事', 'error')
    return
  }
  showConfigEditor.value = true
}

async function handleConfigSaved() {
  await loadContestGroups(adminEventSelectedId.value)
}

function openAdminConfigImport() {
  const input = document.getElementById('organizer-config-upload')
  input?.click()
}

async function onAdminConfigImportChange(event) {
  const file = event.target.files?.[0]
  if (!file) return

  if (!adminEventSelectedId.value) {
    showToast('请先选择赛事', 'error')
    event.target.value = ''
    return
  }

  loading.value = true
  try {
    const arrayBuffer = await file.arrayBuffer()
    const XLSX = await loadXlsx()
    const workbook = XLSX.read(arrayBuffer, { type: 'array' })
    const [catalog, existingContestRes] = await Promise.all([
      loadProjectCatalog(contestApi),
      contestApi.getList(adminEventSelectedId.value, { fresh: true })
    ])
    projectCatalog.value = catalog
    const parsed = parseEventConfigWorkbook(XLSX, workbook, {
      eventId: adminEventSelectedId.value,
      catalog,
      existingContests: existingContestRes.data || []
    })
    if (parsed.errors.length > 0) {
      showToast(parsed.errors.slice(0, 6).join('\n'), 'error')
      return
    }

    const contestRes = await contestApi.createBatch(parsed.contestsToCreate)
    const savedContests = contestRes.data || []
    const savedContestMap = new Map(savedContests.map(contest => [Number(contest.projectCode), contest.id]))

    const groupsToCreate = parsed.groupRows.map(row => ({
      name: row.groupName,
      contestId: savedContestMap.get(Number(row.projectCode)),
      eventId: adminEventSelectedId.value,
      years: row.years,
      maleItems: row.maleItems,
      femaleItems: row.femaleItems
    })).filter(row => row.contestId)

    let savedGroups = []
    if (groupsToCreate.length > 0) {
      const groupRes = await contestGroupApi.createBatch(groupsToCreate)
      savedGroups = groupRes.data || []
    }

    const savedGroupMap = new Map(savedGroups.map(group => [`${group.contestId}|${group.name}|${group.years}`, group.id]))
    const itemsToCreate = []
    for (const row of parsed.groupRows) {
      const contestId = savedContestMap.get(Number(row.projectCode))
      const groupId = savedGroupMap.get(`${contestId}|${row.groupName}|${row.years}`)
      if (!groupId) continue
      for (const item of row.items || []) {
        itemsToCreate.push({
          contestGroupId: groupId,
          signupType: item.signupType,
          genderScope: item.genderScope,
          itemName: item.itemName,
          minMembers: item.minMembers,
          maxMembers: item.maxMembers,
          minMale: item.minMale,
          maxMale: item.maxMale,
          minFemale: item.minFemale,
          maxFemale: item.maxFemale
        })
      }
    }
    if (itemsToCreate.length > 0) {
      await contestGroupItemApi.createBatch(itemsToCreate)
    }

    showToast(`成功导入 ${savedContests.length} 个竞赛项目，${groupsToCreate.length} 个组别，${itemsToCreate.length} 个可报项`, 'success')
    await loadContestGroups(adminEventSelectedId.value)
  } catch (error) {
    console.error('导入失败:', error)
    showToast('导入失败: ' + (error.message || '未知错误'), 'error')
  } finally {
    loading.value = false
    event.target.value = ''
  }
}

onMounted(() => {
  loadEvents()
})
</script>

<template>
  <div class="panel-card event-home-panel">
    <section class="admin-event-top">
      <div class="admin-event-picker">
        <label for="organizer-event-search">赛事名称</label>
        <div class="admin-event-picker-main">
          <input id="organizer-event-search" v-model="adminEventSearch" type="text" />
          <button type="button" class="btn btn-primary" @click="searchAdminEvent">查询</button>
          <select v-model="adminEventSelectedId" aria-label="选择赛事" @change="chooseAdminEvent">
            <option v-for="item in adminEventOptions" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </div>
      </div>
    </section>

    <section v-if="adminSelectedEvent" class="admin-event-hero">
      <div class="admin-event-logo" aria-hidden="true">
        <img v-if="adminSelectedEvent.coverUrl" :src="getThumbnailUrl(adminSelectedEvent.coverUrl, { width: 1200, height: 640, quality: 86 })" alt="" decoding="async" fetchpriority="high" />
        <span v-else>赛事图</span>
      </div>
      <h2>{{ adminSelectedEvent.name }}</h2>
      <div v-if="adminSelectedEvent.location" class="admin-event-meta">
        <MapPin :size="17" aria-hidden="true" />
        <span>{{ adminSelectedEvent.location }}</span>
      </div>
      <div class="admin-event-hero-actions">
        <button v-if="isSportsMeet" type="button" class="btn btn-orange" @click="openSportsMeet">进入运动会报名</button>
        <template v-else>
          <button type="button" class="btn btn-outline" :disabled="signupExporting" @click="adminDownloadSignup">
            {{ signupExporting ? signupExportProgressLabel : '报名信息下载' }}
          </button>
          <button type="button" class="btn btn-outline" :disabled="orderBookExporting" @click="handleExportOrderBook">
            {{ orderBookExporting ? orderBookExportProgressLabel : '导出秩序册' }}
          </button>
          <button type="button" class="btn btn-outline" :disabled="weighInSheetExporting" @click="exportCurrentWeighInSheet">
            {{ weighInSheetExporting ? weighInSheetExportProgressLabel : '导出称重表' }}
          </button>
          <button type="button" class="btn btn-outline" @click="openBadgeTemplatePanel">
            名牌模板与导出
          </button>
        </template>
      </div>
    </section>

    <section v-if="adminSelectedEvent" class="admin-event-info-grid">
      <article class="admin-event-info-panel">
        <h3>组织机构</h3>
        <div class="admin-field-grid">
          <p class="label">主办单位</p>
          <p class="value">{{ adminSelectedEvent.host || '-' }}</p>
          <p class="label">承办单位</p>
          <p class="value">{{ adminSelectedEvent.organizer || '-' }}</p>
        </div>
      </article>

      <article class="admin-event-info-panel">
        <div class="admin-field-grid">
          <p class="label">状态</p>
          <p class="value">{{ adminSelectedEvent.status }}</p>
          <p class="label">报名时间</p>
          <p class="value">{{ adminSelectedEvent.signupStart }} - {{ adminSelectedEvent.signupEnd }}</p>
          <p class="label">比赛时间</p>
          <p class="value">{{ [adminSelectedEvent.gameStart || adminSelectedEvent.date, adminSelectedEvent.gameEnd].filter(Boolean).join(' - ') || '-' }}</p>
          <p class="label">联系方式</p>
          <p class="value">{{ adminSelectedEvent.contact || '-' }}</p>
        </div>
      </article>
    </section>

    <BuilderManualChecks v-if="adminSelectedEvent && !isSportsMeet" :event-id="adminSelectedEvent.id" />
    <EventRegulationPanel
      v-if="adminSelectedEvent"
      :event="adminSelectedEvent"
      @updated="handleRegulationUpdated"
    />

    <BadgeTemplatePanel
      v-if="adminSelectedEvent && !isSportsMeet"
      :key="adminSelectedEvent.id"
      :event="adminSelectedEvent"
      :badge-exporting="badgeExporting"
      :badge-export-label="badgeExportLabel"
      :badge-export-task="badgeExportTask"
      @export="exportCurrentEventBadges"
      @download="downloadCurrentBadges(showToast)"
    />

    <section v-if="adminSelectedEvent && !isSportsMeet" class="admin-contest-section">
      <div class="admin-section-head">
        <h3 class="admin-section-title">竞技项目</h3>
        <div class="admin-config-actions">
          <TeamScoringEditor :key="adminSelectedEvent.id" :event-id="adminSelectedEvent.id" />
          <button type="button" class="btn btn-orange" @click="adminDownloadConfigTemplate">配置模板下载</button>
          <input id="organizer-config-upload" class="hidden-upload" type="file" accept=".xlsx,.xls,.csv,.json" @change="onAdminConfigImportChange" />
          <button type="button" class="btn btn-primary" @click="openAdminConfigImport">导入配置</button>
          <button type="button" class="btn btn-outline" @click="openConfigEditor">手动设置项目</button>
        </div>
      </div>

      <article v-for="group in adminContestGroups" :key="group.key" class="admin-contest-card">
        <div class="admin-contest-header">
          <button type="button" class="admin-contest-toggle" @click="toggleAdminContest(group.key)">
            <span class="admin-triangle" :class="{ closed: !isAdminContestOpen(group.key) }">▼</span>
            <span>{{ group.title }}</span>
          </button>
        </div>

        <div class="admin-contest-table" v-show="isAdminContestOpen(group.key)">
          <div v-if="!group.rows.length" class="admin-cell">暂无组别</div>
          <div v-for="row in group.rows" :key="group.key + '-' + row.name" class="admin-contest-row" :style="getContestRowGridStyle(row)">
            <div class="admin-cell age">
              <p class="admin-group-name">{{ row.name }}</p>
            </div>

            <div v-for="cell in row.displayCells" :key="cell.key" class="admin-cell types">
              <p class="admin-type-title">{{ cell.title }}</p>
              <p class="admin-group-years">({{ cell.years }})</p>
              <p class="admin-type-value">{{ cell.value }}</p>
            </div>
          </div>
        </div>
      </article>
    </section>

    <div v-if="showOrderBookFormatModal" class="admin-modal-overlay" @click.self="closeOrderBookFormatModal">
      <div class="order-book-format-modal" role="dialog" aria-modal="true" aria-labelledby="order-book-format-title">
        <div class="order-book-format-header">
          <h2 id="order-book-format-title">导出秩序册</h2>
          <button type="button" class="order-book-format-close" @click="closeOrderBookFormatModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
        </div>
        <div class="order-book-format-body">
          <button type="button" class="order-book-format-btn" @click="confirmExportOrderBook('docx')">
            <span class="order-book-format-name">Word</span>
            <span class="order-book-format-ext">.docx</span>
          </button>
          <button type="button" class="order-book-format-btn" @click="confirmExportOrderBook('pdf')">
            <span class="order-book-format-name">PDF</span>
            <span class="order-book-format-ext">.pdf</span>
          </button>
      </div>
      </div>
    </div>

    <EventConfigEditor
      v-if="!isSportsMeet"
      :visible="showConfigEditor"
      :event-id="adminEventSelectedId"
      @close="showConfigEditor = false"
      @saved="handleConfigSaved"
    />
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.admin-event-top { border-bottom: 1px solid rgba(148, 163, 184, 0.24); padding-bottom: 0.95rem; }
.admin-event-picker { display: grid; grid-template-columns: 88px minmax(0, 1fr); gap: 0.8rem; align-items: center; }
.admin-event-picker label { color: #334155; font-weight: 560; }
.admin-event-picker-main { display: grid; grid-template-columns: minmax(220px, 360px) auto minmax(260px, 1fr); gap: 0.6rem; align-items: center; }
.admin-event-picker-main input, .admin-event-picker-main select { height: 40px; border: 1px solid rgba(148, 163, 184, 0.42); border-radius: 10px; padding: 0 0.7rem; background: #fff; }
.admin-event-hero { margin-top: 1rem; border-bottom: 1px solid rgba(148, 163, 184, 0.24); padding: 1.4rem 1rem 1rem; text-align: center; }
.admin-event-logo { width: 90px; height: 66px; border-radius: 12px; margin: 0 auto; border: 1px solid rgba(148, 163, 184, 0.3); background: linear-gradient(145deg, #f8fafc, #e2e8f0); color: #64748b; display: grid; place-items: center; overflow: hidden; }
.admin-event-logo img { width: 100%; height: 100%; object-fit: cover; display: block; }
.admin-event-hero h2 { margin-top: 0.9rem; color: #0f172a; font-size: clamp(1.25rem, 2.3vw, 1.8rem); }
.admin-event-meta { margin-top: 0.5rem; display: flex; align-items: center; justify-content: center; gap: 0.4rem; color: #475569; }
.admin-event-meta svg { flex-shrink: 0; }
.admin-event-info-grid { margin-top: 1rem; display: grid; grid-template-columns: 1fr 1fr; gap: 0.85rem; }
.admin-event-info-panel { border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 0.95rem; }
.admin-event-info-panel h3 { margin: 0 0 0.85rem; color: #0f172a; font-size: 1.2rem; }
.admin-field-grid { display: grid; grid-template-columns: 110px 1fr; gap: 0.7rem 0.85rem; }
.admin-contest-section { margin-top: 1rem; }
.admin-section-head { margin-bottom: 0.8rem; display: flex; align-items: center; justify-content: space-between; gap: 0.8rem; flex-wrap: wrap; }
.admin-section-title { margin: 0; color: #0f172a; font-size: 1.4rem; }
.admin-config-actions { display: flex; align-items: center; gap: 0.6rem; flex-wrap: wrap; }
.admin-contest-card { border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 10px; overflow: hidden; background: #fff; margin-bottom: 0.65rem; }
.admin-contest-header { display: flex; justify-content: space-between; align-items: center; border-bottom: 1px solid rgba(148, 163, 184, 0.2); }
.admin-contest-toggle { flex: 1; border: none; background: #f8fafc; text-align: left; padding: 0.7rem 0.9rem; font-size: 1.2rem; font-weight: 650; color: #1f2937; display: flex; align-items: center; gap: 0.45rem; cursor: pointer; }
.admin-triangle { display: inline-block; font-size: 0.9rem; line-height: 1; transform: rotate(0deg); transition: transform var(--duration-base) var(--ease-in-out); }
.admin-triangle.closed { transform: rotate(-90deg); }
.admin-contest-row { display: grid; grid-template-columns: var(--admin-contest-grid-template, 280px 1fr 1fr); border-top: 1px solid rgba(148, 163, 184, 0.2); }
.admin-contest-row:first-child { border-top: none; }
.admin-cell { padding: 0.9rem 1rem; }
.admin-cell + .admin-cell { border-left: 1px solid rgba(148, 163, 184, 0.2); }
.admin-group-name { margin: 0; font-weight: 700; color: #111827; }
.admin-group-years { margin: 0.4rem 0 0; color: #6b7280; }
.admin-type-title { margin: 0 0 0.48rem; color: #374151; font-weight: 600; border-bottom: 1px dashed rgba(148, 163, 184, 0.4); padding-bottom: 0.3rem; }
.admin-type-value { margin: 0; color: #4b5563; line-height: 1.65; }
.label { color: #374151; font-weight: 560; }
.value { padding: 0.65rem 0.75rem; border: 1px solid rgba(255, 106, 0, 0.22); border-radius: 10px; background: rgba(255, 255, 255, 0.94); color: #475569; }
.btn { border: none; border-radius: 10px; padding: 0.56rem 0.92rem; color: #fff; cursor: pointer; font-weight: 600; white-space: nowrap; }
.btn-primary { background: #2563eb; }
.btn-green { background: #16a34a; }
.btn-orange { background: #f97316; }
.btn-outline { background: #fff; color: #2563eb; border: 1px solid rgba(37, 99, 235, 0.45); }
.admin-event-hero-actions { margin-top: 1rem; display: flex; flex-wrap: wrap; gap: 0.8rem; justify-content: center; }
.hidden-upload { display: none; }
.admin-modal-overlay { position: fixed; inset: 0; background: rgba(15, 23, 42, 0.48); display: flex; align-items: center; justify-content: center; z-index: var(--z-modal); padding: 1rem; }
.order-book-format-modal { width: min(420px, 100%); border-radius: 16px; background: #fff; border: 1px solid rgba(148, 163, 184, 0.24); box-shadow: 0 18px 42px rgba(15, 23, 42, 0.18); overflow: hidden; }
.order-book-format-header { padding: 1rem 1.15rem; display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid rgba(148, 163, 184, 0.18); }
.order-book-format-header h2 { margin: 0; color: #0f172a; font-size: 1.15rem; }
.order-book-format-close { width: 34px; height: 34px; border-radius: 50%; border: 1px solid rgba(148, 163, 184, 0.35); background: #fff; color: #334155; cursor: pointer; font-size: 1.4rem; line-height: 1; display: grid; place-items: center; }
.order-book-format-close:hover { background: #f8fafc; }
.order-book-format-body { padding: 1.15rem; display: grid; grid-template-columns: 1fr 1fr; gap: 0.8rem; }
.order-book-format-btn { min-height: 84px; border: 1px solid rgba(37, 99, 235, 0.28); border-radius: 10px; background: #fff; color: #1e40af; cursor: pointer; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 0.25rem; font-weight: 700; }
.order-book-format-btn:hover { border-color: #2563eb; background: #eff6ff; }
.order-book-format-name { font-size: 1.05rem; }
.order-book-format-ext { color: #64748b; font-size: 0.86rem; font-weight: 600; }

@media (max-width: 980px) { .admin-event-info-grid { grid-template-columns: 1fr; } .admin-event-picker { grid-template-columns: 1fr; } .admin-event-picker-main { grid-template-columns: 1fr; } .admin-contest-row { grid-template-columns: 1fr; } .admin-cell + .admin-cell { border-left: none; border-top: 1px solid rgba(148, 163, 184, 0.2); } }
@media (prefers-reduced-motion: reduce) { .admin-triangle { transition: none; } }
</style>
