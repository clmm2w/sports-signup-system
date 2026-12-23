import api from '../../../utils/api'
import { consumeAiStream } from '../../../utils/aiStream'

export function createBuilderApi(v2 = false) {
  const path = v2 ? '/ai/event-builder-v2' : '/ai/event-builder'
  return {
    run: options => runBuilder(path, options),
    recent: () => api.get(path),
    get: id => api.get(path + '/' + id),
    async source(draft) {
      const { data } = await api.get(path + '/' + draft.id + '/source', { responseType: 'blob' })
      if (data.type.includes('json')) {
        const detail = JSON.parse(await data.text())
        throw new Error(detail.message || '无法读取原始规程')
      }
      const url = URL.createObjectURL(data)
      const link = document.createElement('a')
      link.href = url
      link.download = draft.fileName
      link.click()
      setTimeout(() => URL.revokeObjectURL(url), 10000)
    },
    remove: draft => api.delete(path + '/' + draft.id, { params: { revision: draft.revision } }),
    stop: job => api.post(path + '/stop/' + job)
  }
}

export function jobId() {
  if (crypto.randomUUID) return crypto.randomUUID()
  const random = crypto.getRandomValues(new Uint8Array(16))
  random[6] = (random[6] & 15) | 64
  random[8] = (random[8] & 63) | 128
  return Array.from(random, (b, i) => ([4, 6, 8, 10].includes(i) ? '-' : '') + b.toString(16).padStart(2, '0')).join('')
}

async function runBuilder(path, { endpoint, body, job, signal, onStep }) {
  const base = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '')
  const headers = { Authorization: 'Bearer ' + localStorage.getItem('token'), Accept: 'text/event-stream, application/json' }
  const upload = body instanceof FormData
  if (!upload) headers['Content-Type'] = 'application/json'
  const response = await fetch(base + path + endpoint + (job ? '?job=' + job : ''), {
    method: 'POST', signal, headers, body: upload ? body : JSON.stringify(body)
  })
  if (!response.ok || !response.headers.get('Content-Type')?.includes('text/event-stream')) {
    const detail = await response.json().catch(() => null)
    throw new Error(detail?.message || '无法连接赛事助手，请重新登录后重试。')
  }
  let result
  await consumeAiStream(response, {
    onMeta: onStep,
    onDone: value => { result = value },
    onError: value => { throw new Error(value?.message || value) }
  })
  if (!result) throw new Error('连接已中断，请重新打开草稿核对进度。')
  return result
}
