<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Bot,
  EyeOff,
  ExternalLink,
  GripVertical,
  LoaderCircle,
  MessageCircle,
  Send,
  Square,
  ThumbsDown,
  ThumbsUp,
  X,
} from '@lucide/vue'
import { useAuth } from '../composables/useAuth'
import { aiApi } from '../utils/api'
import { streamAiChat } from '../utils/aiStream'

const route = useRoute()
const router = useRouter()
const { currentUser, isAuthenticated } = useAuth()

const isOpen = ref(false)
const input = ref('')
const sending = ref(false)
const conversationId = ref(crypto.randomUUID?.() || `chat_${Date.now()}`)
const messages = ref([])
const messageList = ref(null)
const inputBox = ref(null)
const streamController = ref(null)
const assistantRef = ref(null)
const isHidden = ref(false)
const position = ref(null)
const isDragging = ref(false)
const dragStart = ref(null)
const didDrag = ref(false)

const positionStorageKey = 'ai-assistant-position'
const assistantStyle = computed(() => {
  if (!position.value) return undefined
  return {
    left: `${position.value.x}px`,
    top: `${position.value.y}px`,
    right: 'auto',
    bottom: 'auto',
  }
})

const canShow = computed(() => isAuthenticated.value && route.name !== 'login')
const currentEventId = computed(() => {
  const value = route.params.eventId || route.query.eventId
  if (value === undefined || value === null || value === '') return null
  const numeric = Number(value)
  return Number.isFinite(numeric) ? numeric : null
})

const starterQuestions = computed(() => {
  if (route.name === 'event-detail') {
    return ['怎么报名？', '为什么我不能报名？', '报名后还能修改吗？', '报名什么时候截止？']
  }
  if (route.name === 'unit-detail') {
    return ['在哪里添加运动员？', '怎么批量导入运动员？', '在哪里查看报名状态？', '如何撤回报名？']
  }
  if (currentUser.value?.role === 'admin' || currentUser.value?.role === 'organizer') {
    return ['在哪里审核报名？', '怎么查看待审核报名？', '赛事报名流程是什么？']
  }
  return ['在哪里添加运动员？', '怎么参加赛事报名？', '报名后还能修改吗？', '为什么看不到报名按钮？']
})

function resetConversation() {
  messages.value = []
  conversationId.value = crypto.randomUUID?.() || `chat_${Date.now()}`
}

async function toggleOpen() {
  isOpen.value = !isOpen.value
  if (isOpen.value) {
    await nextTick()
    inputBox.value?.focus()
  }
}

function hideAssistant() {
  isOpen.value = false
  isHidden.value = true
}

async function revealAssistant() {
  isHidden.value = false
  await nextTick()
  constrainPosition()
}

function getDragBounds() {
  const root = assistantRef.value
  if (!root) return null

  const rootRect = root.getBoundingClientRect()
  let minX = 8
  let maxX = window.innerWidth - rootRect.width - 8
  let minY = 8
  let maxY = window.innerHeight - rootRect.height - 8

  const panel = root.querySelector('.ai-panel')
  if (panel && window.getComputedStyle(panel).position !== 'fixed') {
    const panelRect = panel.getBoundingClientRect()
    const panelOffsetX = panelRect.left - rootRect.left
    const panelOffsetY = panelRect.top - rootRect.top
    minX = Math.max(minX, 8 - panelOffsetX)
    maxX = Math.min(maxX, window.innerWidth - panelRect.width - 8 - panelOffsetX)
    minY = Math.max(minY, 8 - panelOffsetY)
    maxY = Math.min(maxY, window.innerHeight - panelRect.height - 8 - panelOffsetY)
  }

  return {
    minX: Math.min(minX, maxX),
    maxX: Math.max(minX, maxX),
    minY: Math.min(minY, maxY),
    maxY: Math.max(minY, maxY),
  }
}

function clampPosition(nextPosition) {
  const bounds = getDragBounds()
  if (!bounds) return nextPosition
  return {
    x: Math.round(Math.min(Math.max(nextPosition.x, bounds.minX), bounds.maxX)),
    y: Math.round(Math.min(Math.max(nextPosition.y, bounds.minY), bounds.maxY)),
  }
}

function savePosition() {
  if (!position.value) return
  localStorage.setItem(positionStorageKey, JSON.stringify(position.value))
}

function constrainPosition() {
  if (!position.value) return
  position.value = clampPosition(position.value)
  savePosition()
}

function startDragging(event) {
  if (event.button !== undefined && event.button !== 0) return
  const root = assistantRef.value
  if (!root) return

  const rootRect = root.getBoundingClientRect()
  dragStart.value = {
    pointerId: event.pointerId,
    clientX: event.clientX,
    clientY: event.clientY,
    x: Math.round(rootRect.left),
    y: Math.round(rootRect.top),
  }
  didDrag.value = false
  isDragging.value = true
  event.currentTarget.setPointerCapture?.(event.pointerId)
}

function dragAssistant(event) {
  const start = dragStart.value
  if (!start || event.pointerId !== start.pointerId) return
  const deltaX = event.clientX - start.clientX
  const deltaY = event.clientY - start.clientY
  if (!didDrag.value && Math.abs(deltaX) <= 4 && Math.abs(deltaY) <= 4) return

  const nextPosition = clampPosition({
    x: start.x + deltaX,
    y: start.y + deltaY,
  })
  didDrag.value = true
  position.value = nextPosition
}

function stopDragging(event) {
  if (!dragStart.value || event.pointerId !== dragStart.value.pointerId) return
  event.currentTarget.releasePointerCapture?.(event.pointerId)
  dragStart.value = null
  isDragging.value = false
  savePosition()
}

function handleLauncherClick() {
  if (didDrag.value) {
    didDrag.value = false
    return
  }
  toggleOpen()
}

function buildHistory() {
  return messages.value
    .filter(item => ['user', 'assistant'].includes(item.role) && item.content && !item.pending)
    .slice(-6)
    .map(item => ({ role: item.role, content: item.content }))
}

async function submitQuestion(question = input.value) {
  const content = String(question || '').trim()
  if (!content || sending.value) return

  const history = buildHistory()
  input.value = ''
  const userMessage = { id: `u_${Date.now()}`, role: 'user', content }
  const assistantMessage = {
    id: `a_${Date.now()}`,
    role: 'assistant',
    content: '',
    pending: true,
    actions: [],
    logId: null,
    feedback: null,
    redacted: false,
  }
  messages.value.push(userMessage, assistantMessage)
  sending.value = true
  streamController.value = new AbortController()
  await scrollToBottom()

  try {
    await streamAiChat({
      message: content,
      currentPath: route.fullPath,
      eventId: currentEventId.value,
      conversationId: conversationId.value,
      history,
    }, {
      onMeta: data => {
        if (data?.conversationId) conversationId.value = data.conversationId
        assistantMessage.redacted = Boolean(data?.sensitiveDataRedacted)
      },
      onDelta: data => {
        assistantMessage.pending = false
        assistantMessage.content += typeof data === 'string' ? data : (data?.content || '')
        scrollToBottom()
      },
      onDone: data => {
        assistantMessage.pending = false
        assistantMessage.actions = Array.isArray(data?.actions) ? data.actions : []
        assistantMessage.logId = data?.logId || null
        assistantMessage.source = data?.source || ''
      },
      onError: data => {
        assistantMessage.pending = false
        assistantMessage.content = data?.message || 'AI助手请求失败，请稍后重试。'
      },
    }, streamController.value.signal)

    if (!assistantMessage.content) {
      assistantMessage.content = '没有收到有效回答，请稍后重试。'
    }
  } catch (error) {
    if (error?.name === 'AbortError') {
      if (!assistantMessage.content) assistantMessage.content = '已停止生成。'
    } else {
      assistantMessage.content = assistantMessage.content || error?.message || 'AI助手暂时不可用，请稍后重试。'
    }
    assistantMessage.pending = false
  } finally {
    sending.value = false
    streamController.value = null
    await scrollToBottom()
  }
}

function stopGenerating() {
  streamController.value?.abort()
}

async function submitFeedback(message, resolved) {
  if (!message.logId || message.feedback !== null) return
  try {
    await aiApi.submitFeedback(message.logId, resolved)
    message.feedback = resolved
  } catch (error) {
    console.error('提交AI回答反馈失败:', error)
  }
}

function openAction(action) {
  if (!action?.route) return
  isOpen.value = false
  router.push({
    path: action.route,
    query: action.query || {},
  })
}

async function scrollToBottom() {
  await nextTick()
  if (messageList.value) {
    messageList.value.scrollTop = messageList.value.scrollHeight
  }
}

function handleInputKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey) {
    event.preventDefault()
    submitQuestion()
  }
}

watch(() => route.fullPath, () => {
  if (isOpen.value) nextTick(() => inputBox.value?.focus())
})

watch(isOpen, open => {
  if (open) nextTick(constrainPosition)
})

watch(canShow, visible => {
  if (!visible) {
    isOpen.value = false
    isHidden.value = false
  }
})

onMounted(() => {
  try {
    const savedPosition = JSON.parse(localStorage.getItem(positionStorageKey))
    if (Number.isFinite(savedPosition?.x) && Number.isFinite(savedPosition?.y)) {
      position.value = savedPosition
      nextTick(constrainPosition)
    }
  } catch {
    localStorage.removeItem(positionStorageKey)
  }
  window.addEventListener('resize', constrainPosition)
})

onBeforeUnmount(() => {
  streamController.value?.abort()
  window.removeEventListener('resize', constrainPosition)
})
</script>

<template>
  <button
    v-if="canShow && isHidden"
    type="button"
    class="ai-reopen-button"
    aria-label="重新打开AI报名助手"
    title="打开报名助手"
    @click="revealAssistant"
  >
    <MessageCircle :size="20" aria-hidden="true" />
    <span>报名助手</span>
  </button>

  <div
    v-if="canShow && !isHidden"
    ref="assistantRef"
    :class="['ai-assistant', { dragging: isDragging }]"
    :style="assistantStyle"
  >
    <transition name="ai-panel">
      <section
        v-if="isOpen"
        class="ai-panel"
        role="dialog"
        aria-modal="false"
        aria-label="AI报名助手"
      >
        <header class="ai-header">
          <button
            type="button"
            class="drag-handle"
            aria-label="拖动报名助手"
            title="按住拖动"
            @pointerdown="startDragging"
            @pointermove="dragAssistant"
            @pointerup="stopDragging"
            @pointercancel="stopDragging"
          >
            <GripVertical :size="18" aria-hidden="true" />
          </button>
          <div class="ai-title">
            <span class="ai-avatar"><Bot :size="20" aria-hidden="true" /></span>
            <div>
              <strong>报名助手</strong>
              <span>系统操作与流程答疑</span>
            </div>
          </div>
          <div class="ai-header-actions">
            <button v-if="messages.length" type="button" class="text-action" @click="resetConversation">新对话</button>
            <button type="button" class="icon-action" aria-label="隐藏助手" title="隐藏到屏幕边缘" @click="hideAssistant">
              <EyeOff :size="18" aria-hidden="true" />
            </button>
            <button type="button" class="icon-action" aria-label="收起助手" title="收起" @click="toggleOpen">
              <X :size="20" aria-hidden="true" />
            </button>
          </div>
        </header>

        <div ref="messageList" class="ai-messages" aria-live="polite">
          <div v-if="!messages.length" class="ai-welcome">
            <span class="welcome-icon"><MessageCircle :size="24" aria-hidden="true" /></span>
            <h2>有什么操作问题？</h2>
            <p>我会结合你的账号、当前页面和赛事状态给出说明。</p>
            <div class="starter-list">
              <button
                v-for="question in starterQuestions"
                :key="question"
                type="button"
                @click="submitQuestion(question)"
              >
                {{ question }}
              </button>
            </div>
          </div>

          <template v-for="message in messages" :key="message.id">
            <div :class="['ai-message-row', message.role]">
              <div v-if="message.role === 'assistant'" class="message-avatar">
                <Bot :size="16" aria-hidden="true" />
              </div>
              <div class="message-stack">
                <div :class="['message-bubble', { pending: message.pending }]">
                  <LoaderCircle v-if="message.pending && !message.content" class="spin" :size="18" aria-label="正在回答" />
                  <span v-else>{{ message.content }}</span>
                </div>
                <p v-if="message.redacted" class="privacy-note">为保护隐私，问题中的敏感信息已隐藏后再处理。</p>
                <div v-if="message.actions?.length" class="message-actions">
                  <button
                    v-for="action in message.actions"
                    :key="`${action.route}-${action.label}`"
                    type="button"
                    @click="openAction(action)"
                  >
                    {{ action.label }}
                    <ExternalLink :size="14" aria-hidden="true" />
                  </button>
                </div>
                <div v-if="message.role === 'assistant' && message.logId" class="message-feedback">
                  <span>{{ message.feedback === null ? '这个回答有帮助吗？' : '感谢反馈' }}</span>
                  <template v-if="message.feedback === null">
                    <button type="button" aria-label="有帮助" @click="submitFeedback(message, true)">
                      <ThumbsUp :size="14" aria-hidden="true" />
                    </button>
                    <button type="button" aria-label="没有帮助" @click="submitFeedback(message, false)">
                      <ThumbsDown :size="14" aria-hidden="true" />
                    </button>
                  </template>
                </div>
              </div>
            </div>
          </template>
        </div>

        <footer class="ai-composer">
          <div class="composer-box">
            <textarea
              ref="inputBox"
              v-model="input"
              rows="1"
              maxlength="800"
              placeholder="例如：报名后还能修改吗？"
              aria-label="输入问题"
              @keydown="handleInputKeydown"
            />
            <button
              v-if="sending"
              type="button"
              class="send-button stop"
              aria-label="停止生成"
              @click="stopGenerating"
            >
              <Square :size="15" aria-hidden="true" />
            </button>
            <button
              v-else
              type="button"
              class="send-button"
              :disabled="!input.trim()"
              aria-label="发送问题"
              @click="submitQuestion()"
            >
              <Send :size="17" aria-hidden="true" />
            </button>
          </div>
          <p>助手仅提供操作指引，实际状态以系统页面为准。</p>
        </footer>
      </section>
    </transition>

    <button
      type="button"
      :class="['ai-launcher', { open: isOpen }]"
      :aria-expanded="isOpen"
      aria-label="打开AI报名助手"
      @pointerdown="startDragging"
      @pointermove="dragAssistant"
      @pointerup="stopDragging"
      @pointercancel="stopDragging"
      @click="handleLauncherClick"
    >
      <X v-if="isOpen" :size="24" aria-hidden="true" />
      <MessageCircle v-else :size="25" aria-hidden="true" />
      <span v-if="!isOpen">报名助手</span>
    </button>
  </div>
</template>

<style scoped>
.ai-assistant {
  --ai-brand: #2256d8;
  --ai-brand-dark: #173f9e;
  --ai-ink: #172033;
  --ai-muted: #6b7280;
  position: fixed;
  right: 22px;
  bottom: 22px;
  z-index: 2500;
  font-family: inherit;
}

.ai-assistant.dragging,
.ai-assistant.dragging * {
  user-select: none;
}

.ai-assistant.dragging .ai-launcher,
.ai-assistant.dragging .drag-handle {
  cursor: grabbing;
}

.ai-reopen-button {
  position: fixed;
  top: 50%;
  right: 0;
  z-index: 2500;
  min-height: 118px;
  border: 0;
  border-radius: 14px 0 0 14px;
  padding: 12px 8px;
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 7px;
  color: #fff;
  background: linear-gradient(135deg, #2d64e4, #173f9e);
  box-shadow: 0 12px 28px rgba(30, 73, 170, .28);
  cursor: pointer;
  font: inherit;
  font-size: 12px;
  font-weight: 700;
  transform: translateY(-50%);
}

.ai-reopen-button span {
  writing-mode: vertical-rl;
  letter-spacing: 2px;
}

.ai-launcher {
  min-width: 58px;
  height: 54px;
  border: 0;
  border-radius: 18px;
  padding: 0 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 9px;
  color: #fff;
  background: linear-gradient(135deg, #2d64e4, #173f9e);
  box-shadow: 0 14px 34px rgba(30, 73, 170, .3);
  cursor: pointer;
  touch-action: none;
  font-weight: 700;
  transition: transform .18s ease, box-shadow .18s ease;
}

.ai-launcher:hover {
  transform: translateY(-2px);
  box-shadow: 0 18px 40px rgba(30, 73, 170, .36);
}

.ai-launcher.open {
  min-width: 54px;
  width: 54px;
  padding: 0;
  border-radius: 50%;
}

.ai-panel {
  position: absolute;
  right: 0;
  bottom: 68px;
  width: min(390px, calc(100vw - 28px));
  height: min(650px, calc(100vh - 110px));
  display: grid;
  grid-template-rows: auto 1fr auto;
  overflow: hidden;
  border: 1px solid rgba(148, 163, 184, .25);
  border-radius: 24px;
  background: rgba(255, 255, 255, .97);
  box-shadow: 0 25px 70px rgba(15, 23, 42, .24);
  backdrop-filter: blur(18px);
}

.ai-header {
  min-height: 72px;
  padding: 13px 15px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  border-bottom: 1px solid #e9edf5;
  background:
    radial-gradient(circle at 85% -20%, rgba(89, 132, 255, .2), transparent 42%),
    #fff;
}

.drag-handle {
  flex: 0 0 24px;
  width: 24px;
  height: 38px;
  border: 0;
  border-radius: 8px;
  padding: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
  background: transparent;
  cursor: grab;
  touch-action: none;
}

.drag-handle:hover {
  color: var(--ai-brand);
  background: #f0f5ff;
}

.ai-title,
.ai-header-actions,
.message-actions,
.message-feedback {
  display: flex;
  align-items: center;
}

.ai-title {
  gap: 10px;
}

.ai-avatar,
.welcome-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: linear-gradient(135deg, #346bea, #183e99);
}

.ai-avatar {
  width: 39px;
  height: 39px;
  border-radius: 13px;
  box-shadow: 0 7px 16px rgba(34, 86, 216, .2);
}

.ai-title div {
  display: grid;
  gap: 2px;
}

.ai-title strong {
  color: var(--ai-ink);
  font-size: 15px;
}

.ai-title span {
  color: var(--ai-muted);
  font-size: 11px;
}

.ai-header-actions {
  gap: 3px;
}

.text-action,
.icon-action {
  border: 0;
  color: #64748b;
  background: transparent;
  cursor: pointer;
}

.text-action {
  padding: 7px;
  font-size: 12px;
}

.icon-action {
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 10px;
}

.icon-action:hover,
.text-action:hover {
  color: var(--ai-brand);
  background: #f0f5ff;
}

.ai-messages {
  overflow-y: auto;
  padding: 18px 15px 12px;
  scroll-behavior: smooth;
}

.ai-welcome {
  padding: 18px 7px 8px;
  text-align: center;
}

.welcome-icon {
  width: 46px;
  height: 46px;
  margin-bottom: 13px;
  border-radius: 16px;
}

.ai-welcome h2 {
  margin: 0;
  color: var(--ai-ink);
  font-size: 18px;
}

.ai-welcome > p {
  margin: 7px auto 16px;
  max-width: 280px;
  color: var(--ai-muted);
  font-size: 13px;
  line-height: 1.55;
}

.starter-list {
  display: grid;
  gap: 8px;
}

.starter-list button {
  min-height: 42px;
  border: 1px solid #dfe7f5;
  border-radius: 13px;
  padding: 9px 12px;
  color: #31415f;
  background: #f8faff;
  text-align: left;
  cursor: pointer;
  transition: border-color .16s ease, background .16s ease;
}

.starter-list button:hover {
  border-color: #a9c1f8;
  background: #f0f5ff;
}

.ai-message-row {
  margin-bottom: 16px;
  display: flex;
  gap: 8px;
}

.ai-message-row.user {
  justify-content: flex-end;
}

.message-avatar {
  flex: 0 0 28px;
  width: 28px;
  height: 28px;
  margin-top: 2px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 10px;
  color: var(--ai-brand);
  background: #eaf0ff;
}

.message-stack {
  max-width: 83%;
}

.message-bubble {
  border-radius: 6px 17px 17px 17px;
  padding: 10px 12px;
  color: #27324a;
  background: #f1f4f9;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13.5px;
  line-height: 1.65;
}

.user .message-bubble {
  border-radius: 17px 17px 6px 17px;
  color: #fff;
  background: linear-gradient(135deg, #2c63e2, #1d4db8);
}

.message-bubble.pending {
  min-width: 42px;
  min-height: 22px;
}

.spin {
  animation: ai-spin 1s linear infinite;
}

.privacy-note {
  margin: 5px 2px 0;
  color: #8a6270;
  font-size: 10.5px;
}

.message-actions {
  margin-top: 7px;
  gap: 6px;
  flex-wrap: wrap;
}

.message-actions button {
  min-height: 31px;
  border: 1px solid #b9caf3;
  border-radius: 9px;
  padding: 5px 9px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--ai-brand-dark);
  background: #f6f8ff;
  cursor: pointer;
  font-size: 11.5px;
  font-weight: 650;
}

.message-feedback {
  min-height: 24px;
  margin-top: 5px;
  gap: 3px;
  color: #8a94a6;
  font-size: 10.5px;
}

.message-feedback button {
  width: 25px;
  height: 25px;
  border: 0;
  border-radius: 7px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #7a869b;
  background: transparent;
  cursor: pointer;
}

.message-feedback button:hover {
  color: var(--ai-brand);
  background: #edf2ff;
}

.ai-composer {
  padding: 10px 13px 11px;
  border-top: 1px solid #e9edf5;
  background: #fff;
}

.composer-box {
  min-height: 46px;
  border: 1px solid #d9e0ec;
  border-radius: 15px;
  padding: 7px 7px 7px 11px;
  display: flex;
  align-items: flex-end;
  gap: 7px;
  background: #fbfcff;
  transition: border-color .16s ease, box-shadow .16s ease;
}

.composer-box:focus-within {
  border-color: #91aff2;
  box-shadow: 0 0 0 3px rgba(55, 103, 220, .1);
}

.composer-box textarea {
  width: 100%;
  max-height: 90px;
  border: 0;
  outline: 0;
  resize: none;
  color: var(--ai-ink);
  background: transparent;
  font: inherit;
  font-size: 13px;
  line-height: 1.5;
}

.send-button {
  flex: 0 0 34px;
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: var(--ai-brand);
  cursor: pointer;
}

.send-button:disabled {
  color: #aab3c2;
  background: #e6e9ef;
  cursor: default;
}

.send-button.stop {
  background: #354055;
}

.ai-composer > p {
  margin: 7px 1px 0;
  color: #99a1af;
  text-align: center;
  font-size: 9.5px;
}

.ai-panel-enter-active,
.ai-panel-leave-active {
  transition: opacity .18s ease, transform .22s cubic-bezier(.22, 1, .36, 1);
  transform-origin: bottom right;
}

.ai-panel-enter-from,
.ai-panel-leave-to {
  opacity: 0;
  transform: translateY(12px) scale(.96);
}

@keyframes ai-spin {
  to { transform: rotate(360deg); }
}

@media (max-width: 640px) {
  .ai-assistant {
    right: 14px;
    bottom: 14px;
  }

  .ai-panel {
    position: fixed;
    inset: 10px 10px 78px;
    width: auto;
    height: auto;
    border-radius: 20px;
  }

  .ai-reopen-button {
    top: auto;
    bottom: 84px;
    min-height: 94px;
    transform: none;
  }

  .ai-launcher {
    height: 50px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .ai-launcher,
  .ai-panel-enter-active,
  .ai-panel-leave-active {
    transition: none;
  }

  .spin {
    animation: none;
  }
}
</style>
