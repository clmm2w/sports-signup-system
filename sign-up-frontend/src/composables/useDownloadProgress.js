import { computed, ref } from 'vue'
import { getDownloadPercent } from '../utils/downloadProgress'

export function useDownloadProgress(defaultLabel = '正在准备') {
  const active = ref(false)
  const percent = ref(0)
  const stage = ref('idle')
  let simulationTimer = null

  const label = computed(() => {
    if (!active.value) return ''
    if (stage.value === 'downloading') return `正在下载 ${percent.value}%`
    if (stage.value === 'processing') return `正在处理 ${percent.value}%`
    return `${defaultLabel} ${percent.value}%`
  })

  function clearSimulation() {
    if (simulationTimer) window.clearInterval(simulationTimer)
    simulationTimer = null
  }

  function start() {
    clearSimulation()
    active.value = true
    percent.value = 1
    stage.value = 'preparing'
    simulationTimer = window.setInterval(() => {
      if (!active.value || stage.value === 'downloading') return
      const current = percent.value
      const increment = current < 25 ? 4 : current < 60 ? 2 : 1
      percent.value = Math.min(90, current + increment)
    }, 600)
  }

  function onDownloadProgress(event) {
    const realPercent = getDownloadPercent(event)
    if (realPercent === null) {
      stage.value = 'preparing'
      return
    }
    clearSimulation()
    stage.value = 'downloading'
    percent.value = realPercent
  }

  function setProcessing(value) {
    clearSimulation()
    stage.value = 'processing'
    percent.value = Math.min(99, Math.max(0, Math.round(value)))
  }

  function finish() {
    clearSimulation()
    stage.value = stage.value === 'downloading' ? 'downloading' : 'processing'
    percent.value = 100
    active.value = false
  }

  function fail() {
    clearSimulation()
    active.value = false
    percent.value = 0
    stage.value = 'idle'
  }

  return {
    active,
    percent,
    stage,
    label,
    start,
    onDownloadProgress,
    setProcessing,
    finish,
    fail,
  }
}
