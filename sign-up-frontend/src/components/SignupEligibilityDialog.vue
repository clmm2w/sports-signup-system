<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { AlertTriangle, CheckCircle2, FileText, Users, X, XCircle } from '@lucide/vue'
import { getBirthdateForAgeGroup } from '../utils/idCard'
import { ELIGIBILITY_STATUS } from '../utils/signupEligibility'

const props = defineProps({
  visible: {
    type: Boolean,
    default: false
  },
  evaluation: {
    type: Object,
    default: null
  },
  members: {
    type: Array,
    default: () => []
  },
  selected: {
    type: Boolean,
    default: false
  },
  hasRegulation: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['close', 'confirm', 'open-regulation'])
const dialogRef = ref(null)

const isBlocked = computed(() => props.evaluation?.status === ELIGIBILITY_STATUS.BLOCKED)
const isReview = computed(() => props.evaluation?.status === ELIGIBILITY_STATUS.REVIEW)
const title = computed(() => isBlocked.value ? '暂时不能报名' : '报名前请再确认')
const actionLabel = computed(() => {
  if (props.selected) return '从选择中移除'
  return '我已了解，继续选择'
})

watch(() => props.visible, async visible => {
  if (!visible) return
  await nextTick()
  dialogRef.value?.focus()
})

function getMemberMeta(member) {
  const birthdate = getBirthdateForAgeGroup(member)
  const year = birthdate ? `${birthdate.slice(0, 4)}年出生` : '出生日期未知'
  return `${member?.gender || '性别未知'} · ${year}`
}

function handleKeydown(event) {
  if (event.key !== 'Escape') return
  event.preventDefault()
  event.stopPropagation()
}

function handleKeyup(event) {
  if (event.key !== 'Escape') return
  event.preventDefault()
  event.stopPropagation()
}
</script>

<template>
  <Transition name="eligibility-dialog">
    <div
      v-if="visible && evaluation"
      class="eligibility-overlay"
      @click.self="emit('close')"
    >
      <section
        ref="dialogRef"
        class="eligibility-dialog"
        :class="{ blocked: isBlocked, review: isReview }"
        role="dialog"
        aria-modal="true"
        :aria-labelledby="`eligibility-title-${evaluation.contest.id}`"
        tabindex="-1"
        @keydown="handleKeydown"
        @keyup="handleKeyup"
      >
        <header class="eligibility-header">
          <span class="eligibility-icon" aria-hidden="true">
            <XCircle v-if="isBlocked" :size="24" />
            <AlertTriangle v-else :size="24" />
          </span>
          <div>
            <p class="eligibility-eyebrow">{{ evaluation.contest.name }}</p>
            <h2 :id="`eligibility-title-${evaluation.contest.id}`">{{ title }}</h2>
            <p>{{ evaluation.shortReason }}</p>
          </div>
          <button type="button" class="eligibility-close" aria-label="关闭报名条件说明" @click="emit('close')">
            <X :size="20" aria-hidden="true" />
          </button>
        </header>

        <div class="eligibility-body">
          <section class="eligibility-section">
            <div class="eligibility-section-title">
              <Users :size="17" aria-hidden="true" />
              <h3>系统核对的成员</h3>
            </div>
            <div v-if="members.length" class="eligibility-members">
              <div v-for="member in members" :key="member.id" class="eligibility-member">
                <span>{{ (member.name || '未').slice(0, 1) }}</span>
                <div>
                  <strong>{{ member.name || '未填写姓名' }}</strong>
                  <small>{{ getMemberMeta(member) }}</small>
                </div>
              </div>
            </div>
            <p v-else class="eligibility-empty">还没有选择参赛成员。</p>
          </section>

          <section v-if="evaluation.reasons.length" class="eligibility-section">
            <div class="eligibility-section-title">
              <XCircle :size="17" aria-hidden="true" />
              <h3>不符合的条件</h3>
            </div>
            <ul class="eligibility-check-list failed">
              <li v-for="reason in evaluation.reasons" :key="`${reason.code}-${reason.summary}`">
                <XCircle :size="17" aria-hidden="true" />
                <div>
                  <strong>{{ reason.summary }}</strong>
                  <p>{{ reason.detail }}</p>
                </div>
              </li>
            </ul>
          </section>

          <section v-if="evaluation.passedChecks?.length" class="eligibility-section">
            <div class="eligibility-section-title">
              <CheckCircle2 :size="17" aria-hidden="true" />
              <h3>系统已确认符合</h3>
            </div>
            <ul class="eligibility-check-list passed">
              <li v-for="check in evaluation.passedChecks" :key="check">
                <CheckCircle2 :size="17" aria-hidden="true" />
                <div>
                  <strong>{{ check }}</strong>
                </div>
              </li>
            </ul>
          </section>

          <section v-if="evaluation.manualNotes.length" class="eligibility-section manual-section">
            <div class="eligibility-section-title">
              <AlertTriangle :size="17" aria-hidden="true" />
              <h3>系统无法自动核验</h3>
            </div>
            <ul>
              <li v-for="note in evaluation.manualNotes" :key="note">{{ note }}</li>
            </ul>
            <p>这些条件需要您对照赛事规程确认，系统不会把无法识别的信息当成“已符合”。</p>
          </section>

          <aside v-if="evaluation.suggestion" class="eligibility-suggestion">
            <strong>怎么调整</strong>
            <p>{{ evaluation.suggestion }}</p>
          </aside>
        </div>

        <footer class="eligibility-footer">
          <button
            v-if="hasRegulation"
            type="button"
            class="eligibility-regulation"
            @click="emit('open-regulation')"
          >
            <FileText :size="17" aria-hidden="true" />
            查看赛事规程
          </button>
          <span class="eligibility-footer-spacer"></span>
          <button type="button" class="eligibility-cancel" @click="emit('close')">
            {{ isBlocked ? '知道了' : '返回修改' }}
          </button>
          <button
            v-if="isReview"
            type="button"
            class="eligibility-confirm"
            @click="emit('confirm')"
          >
            {{ actionLabel }}
          </button>
        </footer>
      </section>
    </div>
  </Transition>
</template>

<style scoped>
.eligibility-overlay {
  position: fixed;
  inset: 0;
  z-index: 1400;
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgba(15, 23, 42, 0.54);
  backdrop-filter: blur(5px);
}

.eligibility-dialog {
  width: min(680px, 100%);
  max-height: min(86vh, 780px);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid rgba(148, 163, 184, 0.34);
  border-radius: 18px;
  background: #ffffff;
  box-shadow: 0 28px 75px rgba(15, 23, 42, 0.25);
  outline: none;
}

.eligibility-header {
  position: relative;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  gap: 0.85rem;
  align-items: start;
  padding: 1.2rem 1.25rem 1rem;
  border-bottom: 1px solid #e2e8f0;
  background: #f8fafc;
}

.eligibility-dialog.review .eligibility-header {
  background: #fffbeb;
}

.eligibility-icon {
  width: 42px;
  height: 42px;
  display: grid;
  place-items: center;
  border-radius: 12px;
  background: #e2e8f0;
  color: #475569;
}

.review .eligibility-icon {
  background: #fef3c7;
  color: #b45309;
}

.eligibility-eyebrow {
  margin: 0 0 0.2rem;
  color: #64748b;
  font-size: 0.78rem;
  font-weight: 800;
}

.eligibility-header h2 {
  margin: 0;
  color: #0f172a;
  font-size: 1.2rem;
  letter-spacing: -0.02em;
}

.eligibility-header p:last-child {
  margin: 0.35rem 0 0;
  color: #475569;
  font-size: 0.9rem;
  line-height: 1.55;
}

.eligibility-close {
  width: 36px;
  height: 36px;
  display: grid;
  place-items: center;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: #64748b;
  cursor: pointer;
}

.eligibility-close:hover,
.eligibility-close:focus-visible {
  background: rgba(148, 163, 184, 0.15);
  color: #0f172a;
  outline: none;
}

.eligibility-body {
  display: grid;
  gap: 1rem;
  padding: 1.1rem 1.25rem;
  overflow-y: auto;
}

.eligibility-section {
  display: grid;
  gap: 0.65rem;
}

.eligibility-section-title {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  color: #334155;
}

.eligibility-section-title h3 {
  margin: 0;
  font-size: 0.92rem;
}

.eligibility-members {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.5rem;
}

.eligibility-member {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0.65rem;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #f8fafc;
}

.eligibility-member > span {
  width: 32px;
  height: 32px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border-radius: 9px;
  background: #e2e8f0;
  color: #334155;
  font-weight: 850;
}

.eligibility-member div {
  min-width: 0;
  display: grid;
}

.eligibility-member strong {
  overflow: hidden;
  color: #0f172a;
  font-size: 0.9rem;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.eligibility-member small {
  margin-top: 0.08rem;
  color: #64748b;
  font-size: 0.76rem;
}

.eligibility-check-list,
.manual-section ul {
  display: grid;
  gap: 0.55rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.eligibility-check-list li {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 0.55rem;
  align-items: start;
  padding: 0.65rem 0.72rem;
  border-radius: 10px;
}

.eligibility-check-list.failed li {
  background: #f8fafc;
  color: #475569;
}

.eligibility-check-list.passed li {
  background: #f0fdf4;
  color: #15803d;
}

.eligibility-check-list svg {
  margin-top: 0.08rem;
}

.eligibility-check-list strong {
  color: #1e293b;
  font-size: 0.88rem;
}

.eligibility-check-list p {
  margin: 0.2rem 0 0;
  color: #64748b;
  font-size: 0.8rem;
  line-height: 1.5;
}

.manual-section {
  padding: 0.8rem;
  border: 1px solid #fcd34d;
  border-radius: 11px;
  background: #fffbeb;
}

.manual-section .eligibility-section-title {
  color: #a16207;
}

.manual-section li {
  position: relative;
  padding-left: 1rem;
  color: #854d0e;
  font-size: 0.84rem;
  line-height: 1.5;
}

.manual-section li::before {
  position: absolute;
  left: 0.1rem;
  content: '•';
}

.manual-section > p {
  margin: 0;
  color: #92400e;
  font-size: 0.78rem;
  line-height: 1.5;
}

.eligibility-suggestion {
  padding: 0.75rem 0.85rem;
  border-left: 3px solid #2563eb;
  border-radius: 0 9px 9px 0;
  background: #eff6ff;
}

.eligibility-suggestion strong {
  color: #1d4ed8;
  font-size: 0.84rem;
}

.eligibility-suggestion p,
.eligibility-empty {
  margin: 0.2rem 0 0;
  color: #475569;
  font-size: 0.82rem;
  line-height: 1.5;
}

.eligibility-footer {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0.85rem 1.25rem;
  border-top: 1px solid #e2e8f0;
  background: #ffffff;
}

.eligibility-footer-spacer {
  flex: 1;
}

.eligibility-footer button {
  min-height: 38px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.4rem;
  padding: 0.5rem 0.8rem;
  border-radius: 9px;
  font-weight: 800;
  cursor: pointer;
}

.eligibility-regulation {
  border: 0;
  background: transparent;
  color: #2563eb;
}

.eligibility-cancel {
  border: 1px solid #cbd5e1;
  background: #ffffff;
  color: #334155;
}

.eligibility-confirm {
  border: 1px solid #d97706;
  background: #d97706;
  color: #ffffff;
}

.eligibility-footer button:focus-visible {
  outline: 3px solid rgba(37, 99, 235, 0.28);
  outline-offset: 2px;
}

.eligibility-dialog-enter-active,
.eligibility-dialog-leave-active {
  transition: opacity 160ms ease;
}

.eligibility-dialog-enter-active .eligibility-dialog,
.eligibility-dialog-leave-active .eligibility-dialog {
  transition: transform 180ms ease, opacity 160ms ease;
}

.eligibility-dialog-enter-from,
.eligibility-dialog-leave-to {
  opacity: 0;
}

.eligibility-dialog-enter-from .eligibility-dialog,
.eligibility-dialog-leave-to .eligibility-dialog {
  opacity: 0;
  transform: translateY(10px) scale(0.985);
}

@media (max-width: 640px) {
  .eligibility-overlay {
    align-items: end;
    padding: 0;
  }

  .eligibility-dialog {
    width: 100%;
    max-height: 90dvh;
    border-radius: 18px 18px 0 0;
  }

  .eligibility-header,
  .eligibility-body,
  .eligibility-footer {
    padding-left: 1rem;
    padding-right: 1rem;
  }

  .eligibility-members {
    grid-template-columns: 1fr;
  }

  .eligibility-footer {
    flex-wrap: wrap;
  }

  .eligibility-regulation {
    width: 100%;
    justify-content: flex-start !important;
    padding-left: 0 !important;
  }

  .eligibility-footer-spacer {
    display: none;
  }

  .eligibility-cancel,
  .eligibility-confirm {
    flex: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .eligibility-dialog-enter-active,
  .eligibility-dialog-leave-active,
  .eligibility-dialog-enter-active .eligibility-dialog,
  .eligibility-dialog-leave-active .eligibility-dialog {
    transition: none;
  }
}
</style>
