export function getDownloadPercent(progressEvent) {
  const loaded = Number(progressEvent?.loaded)
  const total = Number(progressEvent?.total)
  if (!Number.isFinite(loaded) || !Number.isFinite(total) || total <= 0) return null
  return Math.min(100, Math.max(0, Math.round((loaded / total) * 100)))
}

export function formatDownloadLabel(percent, pendingLabel = '正在生成…') {
  return percent === null ? pendingLabel : `下载 ${percent}%`
}
