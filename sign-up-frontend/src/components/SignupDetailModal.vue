<script setup>
import { computed, ref, watch } from 'vue'
import { buildSignupDetailGroups } from '../utils/signupDetailGrouping'

const props = defineProps({
  visible: { type: Boolean, default: false },
  signup: { type: Object, default: null },
  loading: { type: Boolean, default: false },
  coaches: { type: Array, default: () => [] },
  athletes: { type: Array, default: () => [] },
  showUnitName: { type: Boolean, default: true },
  canExportBadges: { type: Boolean, default: false },
  canExportRoster: { type: Boolean, default: false },
  rosterExporting: { type: Boolean, default: false },
  rosterExportLabel: { type: String, default: '正在生成 1%' }
})

const emit = defineEmits(['close', 'export-badges', 'export-roster'])

const expandedProjectKeys = ref([])
const groupedAthletes = computed(() => buildSignupDetailGroups(props.athletes))
const athleteTotal = computed(() => groupedAthletes.value.reduce((sum, project) => sum + project.total, 0))

watch(
  () => [props.visible, props.athletes],
  () => {
    if (!props.visible) {
      expandedProjectKeys.value = []
      return
    }
    expandedProjectKeys.value = groupedAthletes.value[0]?.key ? [groupedAthletes.value[0].key] : []
  },
  { immediate: true }
)

function closeModal() {
  emit('close')
}

function exportBadges() {
  emit('export-badges')
}

function exportRoster() {
  emit('export-roster')
}

function isProjectExpanded(project) {
  return expandedProjectKeys.value.includes(project.key)
}

function toggleProject(project) {
  if (isProjectExpanded(project)) {
    expandedProjectKeys.value = expandedProjectKeys.value.filter(key => key !== project.key)
    return
  }
  expandedProjectKeys.value = [...expandedProjectKeys.value, project.key]
}

function statusLabel(status) {
  switch (status) {
    case 'approved':
      return '已通过'
    case 'rejected':
      return '已驳回'
    case 'withdrawn':
      return '已撤回'
    case 'draft':
      return '未完成报名'
    default:
      return '待审核'
  }
}

function statusTone(status) {
  if (status === 'approved') return 'pass'
  if (status === 'rejected') return 'reject'
  if (status === 'withdrawn' || status === 'draft') return 'warning'
  return 'pending'
}
</script>

<template>
  <div v-if="visible" class="signup-detail-mask" @click.self="closeModal">
    <section class="signup-detail-modal">
      <header class="signup-detail-head">
        <div>
          <p class="detail-kicker">报名详情</p>
          <h3>{{ signup?.unitName || signup?.eventName || '报名详情' }}</h3>
        </div>
        <button type="button" class="modal-close" aria-label="关闭报名详情" @click="closeModal"><IconX :size="18" aria-hidden="true" /><span class="sr-only">关闭</span></button>
      </header>

      <div class="signup-detail-body">
        <div v-if="loading" class="detail-loading" role="status" aria-live="polite">
          <span class="detail-loading-spinner" aria-hidden="true"></span>
          正在加载报名详情…
        </div>

        <div class="detail-summary">
          <div class="summary-item event-name">
            <span class="summary-label">比赛名称</span>
            <span class="summary-value">{{ signup?.eventName || '未知赛事' }}</span>
          </div>
          <div v-if="showUnitName" class="summary-item">
            <span class="summary-label">报名单位</span>
            <span class="summary-value">{{ signup?.unitName || '未知单位' }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-label">审核状态</span>
            <span :class="['status-tag', statusTone(signup?.status)]">{{ statusLabel(signup?.status) }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-label">报名时间</span>
            <span class="summary-value">{{ signup?.createdAt || '-' }}</span>
          </div>
        </div>

        <section class="detail-section">
          <div class="section-heading">
            <h4>教练/领队信息</h4>
            <span>{{ coaches.length }} 人</span>
          </div>
          <div v-if="coaches.length === 0" class="empty-tip">暂无教练/领队信息</div>
          <div v-else class="coach-grid">
            <article v-for="coach in coaches" :key="coach.id || coach.coachId || coach.name" class="coach-row">
              <strong>{{ coach.name }}</strong>
              <span>{{ coach.role || '未知角色' }}</span>
              <span>{{ coach.idCard || '未知' }}</span>
              <span>{{ coach.phone || '未知' }}</span>
            </article>
          </div>
        </section>

        <section class="detail-section">
          <div class="section-heading">
            <h4>运动员/项目信息</h4>
            <span>{{ groupedAthletes.length }} 个项目，{{ athleteTotal }} 条报名</span>
          </div>
          <div v-if="groupedAthletes.length === 0" class="empty-tip">暂无运动员信息</div>
          <div v-else class="project-stack">
            <article v-for="project in groupedAthletes" :key="project.key" class="project-group">
              <button type="button" class="project-toggle" @click="toggleProject(project)">
                <span class="toggle-icon">{{ isProjectExpanded(project) ? '−' : '+' }}</span>
                <span class="project-name">{{ project.name }}</span>
                <span class="project-count">{{ project.total }} 条</span>
              </button>

              <div v-if="isProjectExpanded(project)" class="project-content">
                <section v-for="typeGroup in project.types" :key="typeGroup.key" class="type-group">
                  <div class="type-heading">
                    <span :class="['type-pill', typeGroup.type]">{{ typeGroup.label }}</span>
                    <span>{{ typeGroup.total }} 条</span>
                  </div>

                  <div class="level-stack">
                    <div v-for="levelGroup in typeGroup.levels" :key="levelGroup.key" class="level-group">
                      <div class="level-heading">
                        <strong>{{ levelGroup.groupName }}</strong>
                        <span>{{ levelGroup.level }}</span>
                        <em>{{ levelGroup.total }} 条</em>
                      </div>

                      <div class="entry-list">
                        <article v-for="athlete in levelGroup.items" :key="athlete.id" class="entry-row">
                          <div class="entry-main">
                            <strong>{{ athlete.name }}</strong>
                            <span v-if="athlete.delegationName" class="delegation-tag">{{ athlete.delegationName }}</span>
                            <span v-if="athlete.athleteNumber && athlete.athleteNumber !== '—'" class="number-tag">
                              {{ athlete.athleteNumber }}
                            </span>
                          </div>
                          <div class="entry-meta">
                            <span v-if="athlete.memberNames">成员：{{ athlete.memberNames }}</span>
                            <span>性别：{{ athlete.gender }}</span>
                            <span>身份证号：{{ athlete.idCard }}</span>
                            <span>联系电话：{{ athlete.phone }}</span>
                          </div>
                        </article>
                      </div>
                    </div>
                  </div>
                </section>
              </div>
            </article>
          </div>
        </section>
      </div>

      <div class="signup-detail-actions">
        <button v-if="canExportRoster" class="btn btn-primary" type="button" :disabled="rosterExporting" @click="exportRoster">
          {{ rosterExporting ? rosterExportLabel : '导出报名名单' }}
        </button>
        <button v-if="canExportBadges" class="btn btn-green" type="button" @click="exportBadges">导出名牌</button>
        <button class="btn btn-outline" type="button" @click="closeModal">关闭</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.signup-detail-mask {
  position: fixed;
  inset: 0;
  z-index: var(--z-modal);
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgba(15, 23, 42, 0.62);
}

.signup-detail-modal {
  width: min(1120px, 100%);
  max-height: calc(100vh - 2rem);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid #dbe3ef;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 24px 80px rgba(15, 23, 42, 0.22);
}

.signup-detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  padding: 1rem 1.25rem;
  border-bottom: 1px solid #e5e7eb;
}

.detail-kicker {
  margin: 0 0 0.18rem;
  color: #64748b;
  font-size: 0.78rem;
  font-weight: 700;
}

.signup-detail-head h3 {
  margin: 0;
  color: #0f172a;
  font-size: 1.18rem;
  font-weight: 700;
  line-height: 1.35;
}

.modal-close {
  border: none;
  background: transparent;
  color: #64748b;
  cursor: pointer;
  font-size: 1.8rem;
  line-height: 1;
}

.signup-detail-body {
  position: relative;
  overflow: auto;
  padding: 1.15rem 1.25rem;
}

.detail-loading {
  position: absolute;
  inset: 0;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.65rem;
  background: rgba(255, 255, 255, 0.9);
  color: #475569;
  font-weight: 600;
}

.detail-loading-spinner {
  width: 1.15rem;
  height: 1.15rem;
  border: 2px solid #cbd5e1;
  border-top-color: #2563eb;
  border-radius: 50%;
  animation: detail-loading-spin 0.75s linear infinite;
}

@keyframes detail-loading-spin {
  to { transform: rotate(360deg); }
}

.detail-summary {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(160px, 0.8fr) minmax(130px, 0.55fr) minmax(160px, 0.7fr);
  gap: 0.8rem;
  padding-bottom: 1rem;
  border-bottom: 1px solid #e5e7eb;
}

.summary-item {
  display: grid;
  gap: 0.24rem;
  min-width: 0;
}

.summary-label {
  color: #64748b;
  font-size: 0.82rem;
}

.summary-value {
  min-width: 0;
  overflow-wrap: anywhere;
  color: #1f2937;
  font-weight: 700;
  line-height: 1.45;
}

.status-tag {
  width: fit-content;
  border-radius: 999px;
  padding: 0.26rem 0.72rem;
  font-size: 0.84rem;
  font-weight: 700;
}

.delegation-tag {
  width: fit-content;
  border-radius: 999px;
  padding: 0.2rem 0.55rem;
  background: #dbeafe;
  color: #1d4ed8;
  font-size: 0.78rem;
  font-weight: 750;
}

.status-tag.pending { background: #fef3c7; color: #92400e; }
.status-tag.pass { background: #dcfce7; color: #166534; }
.status-tag.reject { background: #fee2e2; color: #991b1b; }
.status-tag.warning { background: #ffedd5; color: #c2410c; }

.detail-section {
  margin-top: 1.1rem;
}

.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 0.65rem;
}

.section-heading h4 {
  margin: 0;
  border-left: 3px solid #2563eb;
  padding-left: 0.45rem;
  color: #0f172a;
  font-size: 1rem;
  font-weight: 700;
}

.section-heading span {
  color: #64748b;
  font-size: 0.86rem;
}

.empty-tip {
  border-radius: 8px;
  background: #f8fafc;
  color: #64748b;
  padding: 0.72rem 0.8rem;
}

.coach-grid {
  overflow: hidden;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
}

.coach-row {
  display: grid;
  grid-template-columns: minmax(90px, 1fr) minmax(78px, 0.8fr) minmax(160px, 1.4fr) minmax(120px, 1fr);
  gap: 0.75rem;
  align-items: center;
  padding: 0.62rem 0.8rem;
  border-bottom: 1px solid #e5e7eb;
  color: #334155;
  font-size: 0.9rem;
}

.coach-row:last-child {
  border-bottom: none;
}

.coach-row strong {
  color: #0f172a;
}

.project-stack {
  display: grid;
  gap: 0.75rem;
}

.project-group {
  overflow: hidden;
  border: 1px solid #dbe3ef;
  border-radius: 8px;
  background: #fff;
}

.project-toggle {
  width: 100%;
  display: grid;
  grid-template-columns: 28px minmax(0, 1fr) auto;
  gap: 0.7rem;
  align-items: center;
  border: none;
  background: #f8fafc;
  color: #0f172a;
  cursor: pointer;
  padding: 0.78rem 0.9rem;
  text-align: left;
}

.toggle-icon {
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  border: 1px solid #cbd5e1;
  border-radius: 50%;
  background: #fff;
  color: #2563eb;
  font-weight: 800;
}

.project-name {
  min-width: 0;
  overflow-wrap: anywhere;
  font-weight: 800;
  line-height: 1.4;
}

.project-count {
  border-radius: 999px;
  background: #e0ecff;
  color: #1d4ed8;
  font-size: 0.82rem;
  font-weight: 700;
  padding: 0.22rem 0.58rem;
}

.project-content {
  display: grid;
  gap: 0.85rem;
  padding: 0.9rem;
}

.type-group {
  border-left: 2px solid #cbd5e1;
  padding-left: 0.75rem;
}

.type-heading {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  margin-bottom: 0.6rem;
  color: #64748b;
  font-size: 0.86rem;
}

.type-pill {
  border-radius: 999px;
  padding: 0.24rem 0.62rem;
  font-weight: 800;
}

.type-pill.individual { background: #eef2ff; color: #3730a3; }
.type-pill.mixed { background: #fce7f3; color: #9d174d; }
.type-pill.team { background: #ecfdf5; color: #047857; }

.level-stack {
  display: grid;
  gap: 0.65rem;
}

.level-group {
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fff;
}

.level-heading {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  flex-wrap: wrap;
  padding: 0.58rem 0.72rem;
  border-bottom: 1px solid #e5e7eb;
  background: #fbfdff;
}

.level-heading strong {
  color: #0f172a;
}

.level-heading span {
  color: #334155;
}

.level-heading em {
  margin-left: auto;
  color: #64748b;
  font-size: 0.82rem;
  font-style: normal;
}

.entry-list {
  display: grid;
}

.entry-row {
  display: grid;
  grid-template-columns: minmax(170px, 0.75fr) minmax(0, 1.6fr);
  gap: 0.8rem;
  padding: 0.68rem 0.72rem;
  border-bottom: 1px solid #eef2f7;
}

.entry-row:last-child {
  border-bottom: none;
}

.entry-main {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

.entry-main strong {
  overflow-wrap: anywhere;
  color: #0f172a;
}

.number-tag {
  border: 1px solid #bfdbfe;
  border-radius: 999px;
  color: #1d4ed8;
  font-size: 0.78rem;
  font-weight: 800;
  padding: 0.12rem 0.45rem;
}

.entry-meta {
  min-width: 0;
  display: flex;
  gap: 0.5rem 0.9rem;
  flex-wrap: wrap;
  color: #475569;
  font-size: 0.86rem;
  line-height: 1.45;
}

.entry-meta span {
  overflow-wrap: anywhere;
}

.signup-detail-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.6rem;
  padding: 0.85rem 1.25rem 1rem;
  border-top: 1px solid #e5e7eb;
}

.btn {
  border: none;
  border-radius: 10px;
  padding: 0.56rem 0.92rem;
  color: #fff;
  cursor: pointer;
  font-weight: 700;
  white-space: nowrap;
}

.btn-green { background: #16a34a; }
.btn-primary { background: #2563eb; }
.btn:disabled { cursor: wait; opacity: 0.65; }
.btn-outline {
  border: 1px solid rgba(37, 99, 235, 0.45);
  background: #fff;
  color: #2563eb;
}

@media (max-width: 900px) {
  .detail-summary {
    grid-template-columns: 1fr 1fr;
  }

  .coach-row,
  .entry-row {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 640px) {
  .signup-detail-mask {
    padding: 0.5rem;
  }

  .signup-detail-modal {
    max-height: calc(100vh - 1rem);
  }

  .signup-detail-head,
  .signup-detail-body,
  .signup-detail-actions {
    padding-left: 0.9rem;
    padding-right: 0.9rem;
  }

  .detail-summary,
  .project-toggle {
    grid-template-columns: 1fr;
  }

  .project-count {
    width: fit-content;
  }

  .signup-detail-actions {
    flex-direction: column;
  }
}
</style>
