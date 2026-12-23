<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowUpRight,
  Bot,
  ExternalLink,
  LoaderCircle,
  Paperclip,
  Send,
  Square,
  ThumbsDown,
  ThumbsUp,
  X,
} from '@lucide/vue'
import { useAuth } from '../composables/useAuth'
import { aiApi } from '../utils/api'
import { streamAiChat } from '../utils/aiStream'
import { useToast } from '../composables/useToast'
import { aiEventBuilderEnabled, queueRegulation } from '../utils/eventBuilder'

defineProps({
  launcherTarget: { type: Object, default: null },
})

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
const launcher = ref(null)
const regulationPicker = ref(null)
const { showToast } = useToast()
const canBuild = computed(() => aiEventBuilderEnabled && ['admin','organizer'].includes(currentUser.value?.role))

async function openBuilder(event) {
  if (!canBuild.value || sending.value) return
  const file = event.target.files?.[0]
  if (!file) return
  event.target.value = ''
  queueRegulation(currentUser.value.id, file, input.value)
  try {
    const failure = await router.push({ name: 'event-builder' })
    if (!failure && router.currentRoute.value.name === 'event-builder') {
      input.value = ''
      return
    }
  } catch {
    showToast('未能打开建赛助手，请稍后重试。', 'error')
  }
  queueRegulation(null)
}

const canShow = computed(() => isAuthenticated.value && !['login', 'event-builder', 'event-builder-v2'].includes(route.name))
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
  await nextTick()
  if (isOpen.value) {
    inputBox.value?.focus()
  } else {
    launcher.value?.focus()
  }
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

watch(canShow, visible => {
  if (!visible) isOpen.value = false
})

onBeforeUnmount(() => streamController.value?.abort())
</script>

<template>
  <Teleport v-if="canShow" :to="launcherTarget || 'body'">
    <button
      ref="launcher"
      type="button"
      class="ai-launcher"
      :class="{ 'ai-launcher-standalone': !launcherTarget }"
      :aria-expanded="isOpen"
      :aria-controls="isOpen ? 'signup-assistant-panel' : undefined"
      aria-haspopup="dialog"
      aria-label="报名助手"
      @click="toggleOpen"
    >
      <span class="assistant-mark" aria-hidden="true"><i></i><i></i><i></i></span>
      <span class="ai-launcher-label">报名助手</span>
    </button>
  </Teleport>

  <Teleport to="body">
    <transition name="ai-panel">
      <section
        v-if="canShow && isOpen"
        id="signup-assistant-panel"
        class="ai-panel"
        @keydown.esc.stop="toggleOpen"
        role="dialog"
        aria-modal="false"
        aria-label="AI报名助手"
      >
        <header class="ai-header">
          <div class="ai-title">
            <span class="assistant-mark" aria-hidden="true"><i></i><i></i><i></i></span>
            <strong>报名助手</strong>
          </div>
          <div class="ai-header-actions">
            <button v-if="messages.length" type="button" class="text-action" @click="resetConversation">新对话</button>
            <button type="button" class="icon-action" aria-label="收起助手" title="收起" @click="toggleOpen">
              <X :size="20" aria-hidden="true" />
            </button>
          </div>
        </header>

        <div ref="messageList" class="ai-messages" aria-live="polite">
          <div v-if="!messages.length" class="ai-welcome">
            <h2>有什么操作问题？</h2>
            <div class="starter-list">
              <button
                v-if="canBuild"
                type="button" @click="router.push({ name: 'event-builder' })"
              >
                <span>上传跆拳道规程，AI 创建赛事</span>
                <ArrowUpRight :size="18" aria-hidden="true" />
              </button>
              <button
                v-for="question in starterQuestions"
                :key="question"
                type="button"
                @click="submitQuestion(question)"
              >
                <span>{{ question }}</span>
                <ArrowUpRight :size="18" aria-hidden="true" />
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
                <p v-if="message.redacted" class="privacy-note">敏感信息已隐藏。</p>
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
            <template v-if="canBuild">
              <input type="file" hidden ref="regulationPicker" accept=".pdf,.doc,.docx" aria-label="从报名助手选择规程" @change="openBuilder" />
              <button class="icon-action" type="button" :disabled="sending" title="上传规程创建赛事"
                aria-label="上传规程创建赛事" @click="regulationPicker.click()"><Paperclip :size="17" /></button>
            </template>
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
          <p>操作结果以系统页面为准。</p>
        </footer>
      </section>
    </transition>
  </Teleport>
</template>

<style scoped>
.ai-launcher,
.ai-panel {
  font-family: inherit;
}

.ai-launcher {
  min-height: 42px;
  padding: 0 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  border: 1px solid var(--line);
  border-radius: var(--radius-control);
  color: var(--ink);
  background: var(--surface);
  cursor: pointer;
  font-size: .875rem;
  font-weight: 700;
  white-space: nowrap;
}

.ai-launcher:hover,
.ai-launcher[aria-expanded="true"] {
  background: var(--surface-blue);
  border-color: var(--brand);
}

.ai-launcher:focus-visible {
  outline: 3px solid var(--focus-ring);
  outline-offset: 2px;
}

.ai-launcher-standalone {
  position: fixed;
  top: max(12px, env(safe-area-inset-top));
  right: max(12px, env(safe-area-inset-right));
  z-index: var(--z-header, 100);
}

.assistant-mark {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 3px;
  padding-inline: 3px;
  transform: skewX(-17deg);
}

.assistant-mark i {
  width: 4px;
  height: 22px;
  border-radius: 3px;
  background: var(--brand);
}

.assistant-mark i:nth-child(2) { height: 17px; }
.assistant-mark i:nth-child(3) { height: 12px; }

.ai-panel {
  position: fixed;
  top: max(12px, env(safe-area-inset-top));
  right: max(12px, env(safe-area-inset-right));
  bottom: max(12px, env(safe-area-inset-bottom));
  z-index: 2500;
  width: min(480px, calc(100% - 24px));
  display: grid;
  grid-template-rows: auto minmax(0, 1fr) auto;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: var(--radius-panel);
  background: var(--surface);
  box-shadow: var(--shadow-material);
}

.ai-header {
  min-height: 72px;
  padding: 14px 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  border-bottom: 1px solid var(--line-soft);
  background: var(--surface);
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

.ai-title strong {
  color: var(--ink);
  font-size: 1.2rem;
}

.ai-header-actions {
  gap: 3px;
}

.text-action,
.icon-action {
  border: 0;
  color: var(--text-muted);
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
  color: var(--brand);
  background: var(--surface-blue);
}

.ai-messages {
  overflow-y: auto;
  padding: 18px 15px 12px;
  scroll-behavior: smooth;
}

.ai-welcome {
  padding: 18px 5px 8px;
}

.ai-welcome h2 {
  margin: 0 0 19px;
  color: var(--ink);
  font-size: clamp(1.45rem, 3vw, 1.85rem);
  line-height: 1.25;
}

.starter-list {
  display: grid;
  gap: 8px;
}

.starter-list button {
  min-height: 49px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  border: 1px solid var(--line);
  border-radius: 13px;
  padding: 9px 12px;
  color: var(--text-secondary);
  background: var(--surface);
  text-align: left;
  cursor: pointer;
  transition: border-color .16s ease, background .16s ease;
}

.starter-list svg { color: var(--brand); flex-shrink: 0; }

.starter-list button:hover {
  border-color: var(--brand);
  background: var(--surface-blue);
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
  color: var(--brand);
  background: var(--brand-soft);
}

.message-stack {
  max-width: 83%;
}

.message-bubble {
  border-radius: 6px 17px 17px 17px;
  padding: 10px 12px;
  color: var(--ink);
  background: var(--surface-soft);
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13.5px;
  line-height: 1.65;
}

.user .message-bubble {
  border-radius: 17px 17px 6px 17px;
  color: var(--surface);
  background: var(--brand-strong);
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
  color: var(--text-muted);
  font-size: 10.5px;
}

.message-actions {
  margin-top: 7px;
  gap: 6px;
  flex-wrap: wrap;
}

.message-actions button {
  min-height: 31px;
  border: 1px solid var(--line);
  border-radius: 9px;
  padding: 5px 9px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--brand-strong);
  background: var(--surface-blue);
  cursor: pointer;
  font-size: 11.5px;
  font-weight: 650;
}

.message-feedback {
  min-height: 24px;
  margin-top: 5px;
  gap: 3px;
  color: var(--text-muted);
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
  color: var(--text-muted);
  background: transparent;
  cursor: pointer;
}

.message-feedback button:hover {
  color: var(--brand);
  background: var(--surface-blue);
}

.ai-composer {
  padding: 10px 13px 11px;
  border-top: 1px solid var(--line-soft);
  background: var(--surface);
}

.composer-box {
  min-height: 46px;
  border: 1px solid var(--line);
  border-radius: 15px;
  padding: 7px 7px 7px 11px;
  display: flex;
  align-items: flex-end;
  gap: 7px;
  background: var(--canvas);
  transition: border-color .16s ease, box-shadow .16s ease;
}

.composer-box:focus-within {
  border-color: var(--brand);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.composer-box textarea {
  min-width: 0;
  width: 100%;
  max-height: 90px;
  border: 0;
  outline: 0;
  resize: none;
  color: var(--ink);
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
  color: var(--surface);
  background: var(--brand);
  cursor: pointer;
}

.send-button:disabled {
  color: var(--text-muted);
  background: var(--surface-soft);
  cursor: default;
}

.send-button.stop {
  background: var(--text-secondary);
}

.ai-composer > p {
  margin: 7px 1px 0;
  color: var(--text-muted);
  text-align: center;
  font-size: 9.5px;
}

.ai-panel-enter-active,
.ai-panel-leave-active {
  transition: opacity .18s ease, transform .22s cubic-bezier(.22, 1, .36, 1);
}

.ai-panel-enter-from,
.ai-panel-leave-to {
  opacity: 0;
  transform: translateX(10px);
}

@keyframes ai-spin {
  to { transform: rotate(360deg); }
}

@media (max-width: 560px) {
  .ai-launcher {
    width: 42px;
    padding: 0;
  }

  .ai-launcher-label {
    display: none;
  }

  .ai-panel {
    left: max(8px, env(safe-area-inset-left));
    right: max(8px, env(safe-area-inset-right));
    width: auto;
    border-radius: var(--radius-card);
  }

  .ai-panel-enter-from,
  .ai-panel-leave-to {
    transform: translateY(8px);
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
