<script setup>
import { ref } from 'vue'
import { useToast } from '../composables/useToast'
import { useEventRegulation } from '../composables/useEventRegulation'

const props = defineProps({
  event: {
    type: Object,
    required: true,
  },
  title: {
    type: String,
    default: '赛事规程',
  },
})

const emit = defineEmits(['updated'])
const { showToast } = useToast()
const {
  formatFileSize,
  formatUploadedAt,
  uploadRegulation,
  previewRegulation,
  regulationDownloading,
  regulationDownloadLabel,
  deleteRegulation,
} = useEventRegulation()

const fileInput = ref(null)
const busy = ref(false)

function chooseFile() {
  fileInput.value?.click()
}

async function handleFileChange(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file || busy.value) return

  busy.value = true
  try {
    const updated = await uploadRegulation(props.event.id, file)
    showToast(props.event.hasRegulation ? '赛事规程已替换' : '赛事规程上传成功', 'success')
    emit('updated', updated)
  } catch (error) {
    showToast(error.message || '赛事规程上传失败', 'error')
  } finally {
    busy.value = false
  }
}

async function preview() {
  if (busy.value) return
  busy.value = true
  try {
    await previewRegulation(props.event.id, props.event.regulationFileName)
  } catch (error) {
    showToast(error.message || '赛事规程打开失败', 'error')
  } finally {
    busy.value = false
  }
}

async function remove() {
  if (busy.value || !confirm('确定要删除该赛事规程吗？')) return
  busy.value = true
  try {
    await deleteRegulation(props.event.id)
    showToast('赛事规程已删除', 'success')
    emit('updated', {
      ...props.event,
      hasRegulation: false,
      regulationFileName: null,
      regulationFileSize: null,
      regulationUploadedAt: null,
    })
  } catch (error) {
    showToast(error.message || '赛事规程删除失败', 'error')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <section class="regulation-panel">
    <div class="regulation-copy">
      <h3>{{ title }}</h3>
      <template v-if="event.hasRegulation">
        <p class="regulation-name">{{ event.regulationFileName }}</p>
        <p class="regulation-meta">
          {{ formatFileSize(event.regulationFileSize) }} · {{ formatUploadedAt(event.regulationUploadedAt) }}
        </p>
      </template>
      <p v-else class="regulation-empty">暂未上传赛事规程</p>
    </div>

    <div class="regulation-actions">
      <input ref="fileInput" type="file" accept=".pdf,.doc,.docx,application/pdf,application/msword,application/vnd.openxmlformats-officedocument.wordprocessingml.document" @change="handleFileChange" />
      <button v-if="event.hasRegulation" type="button" class="regulation-btn secondary" :disabled="busy || regulationDownloading" @click="preview">
        {{ regulationDownloading ? regulationDownloadLabel : '查看文件' }}
      </button>
      <button type="button" class="regulation-btn primary" :disabled="busy" @click="chooseFile">
        {{ busy ? '处理中...' : (event.hasRegulation ? '上传替换' : '上传规程') }}
      </button>
      <button v-if="event.hasRegulation" type="button" class="regulation-btn danger" :disabled="busy" @click="remove">删除</button>
    </div>
  </section>
</template>

<style scoped>
.regulation-panel { display: flex; align-items: center; justify-content: space-between; gap: 1rem; padding: 1rem; border: 1px solid #e2e8f0; background: #f8fafc; }
.regulation-copy { min-width: 0; }
.regulation-copy h3 { margin: 0; color: #0f172a; font-size: 1rem; }
.regulation-name { margin: 0.45rem 0 0; overflow-wrap: anywhere; color: #1f2937; font-weight: 600; }
.regulation-meta, .regulation-empty { margin: 0.3rem 0 0; color: #64748b; font-size: 0.88rem; }
.regulation-actions { display: flex; align-items: center; justify-content: flex-end; gap: 0.55rem; flex-wrap: wrap; }
.regulation-actions input { display: none; }
.regulation-btn { min-height: 36px; border: 1px solid transparent; padding: 0.45rem 0.75rem; cursor: pointer; font: inherit; font-weight: 600; }
.regulation-btn:disabled { cursor: wait; opacity: 0.6; }
.regulation-btn.primary { background: #2563eb; color: #fff; }
.regulation-btn.secondary { border-color: #94a3b8; background: #fff; color: #334155; }
.regulation-btn.danger { border-color: #fecaca; background: #fff; color: #dc2626; }
@media (max-width: 700px) { .regulation-panel { align-items: stretch; flex-direction: column; } .regulation-actions { justify-content: flex-start; } }
</style>
