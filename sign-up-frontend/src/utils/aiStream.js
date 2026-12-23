function getAiStreamUrl() {
  const baseUrl = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '')
  return `${baseUrl}/ai/chat/stream`
}

function parseEventBlock(block) {
  let event = 'message'
  const dataLines = []
  for (const rawLine of block.split(/\r?\n/)) {
    if (rawLine.startsWith('event:')) {
      event = rawLine.slice(6).trim()
    } else if (rawLine.startsWith('data:')) {
      dataLines.push(rawLine.slice(5).trimStart())
    }
  }
  if (!dataLines.length) return null
  const rawData = dataLines.join('\n')
  try {
    return { event, data: JSON.parse(rawData) }
  } catch {
    return { event, data: rawData }
  }
}

function dispatchEvent(parsed, handlers) {
  if (!parsed) return
  if (parsed.event === 'meta') handlers.onMeta?.(parsed.data)
  else if (parsed.event === 'delta') handlers.onDelta?.(parsed.data)
  else if (parsed.event === 'done') handlers.onDone?.(parsed.data)
  else if (parsed.event === 'error') handlers.onError?.(parsed.data)
}

export async function streamAiChat(payload, handlers = {}, signal) {
  const token = localStorage.getItem('token')
  const response = await fetch(getAiStreamUrl(), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    body: JSON.stringify(payload),
    signal
  })

  if (!response.ok) {
    let message = `AI助手请求失败（${response.status}）`
    try {
      const errorBody = await response.json()
      message = errorBody.message || message
    } catch {
      // Keep the HTTP status fallback when the response body is not JSON.
    }
    throw new Error(message)
  }
  await consumeAiStream(response, handlers)
}

export async function consumeAiStream(response, handlers = {}) {
  if (!response.body) {
    throw new Error('当前浏览器不支持流式回答')
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  while (true) {
    const { value, done } = await reader.read()
    buffer += decoder.decode(value || new Uint8Array(), { stream: !done })
    const blocks = buffer.split(/\r?\n\r?\n/)
    buffer = blocks.pop() || ''
    blocks.forEach(block => dispatchEvent(parseEventBlock(block), handlers))
    if (done) break
  }
  if (buffer.trim()) {
    dispatchEvent(parseEventBlock(buffer), handlers)
  }
}
