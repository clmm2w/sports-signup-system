const DEFAULT_AVATAR_SIZE = 160

function clampDimension(value, fallback) {
  const numeric = Number(value)
  if (!Number.isFinite(numeric)) return fallback
  return Math.min(Math.max(Math.round(numeric), 32), 2400)
}

/**
 * Returns an OSS on-the-fly thumbnail URL while keeping the stored original URL intact.
 * Non-HTTP and already transformed URLs are returned unchanged.
 */
export function getThumbnailUrl(
  value,
  { width = DEFAULT_AVATAR_SIZE, height = width, quality = 82, mode = 'fill' } = {}
) {
  if (!value || typeof value !== 'string') return value || ''
  if (!/^https?:\/\//i.test(value) || value.includes('x-oss-process=')) return value

  try {
    const url = new URL(value)
    const normalizedWidth = clampDimension(width, DEFAULT_AVATAR_SIZE)
    const normalizedHeight = clampDimension(height, normalizedWidth)
    const normalizedQuality = Math.min(Math.max(Math.round(Number(quality) || 82), 50), 95)
    const resizeMode = mode === 'fit' ? 'm_lfit' : 'm_fill'
    const process = [
      `image/resize,${resizeMode},w_${normalizedWidth},h_${normalizedHeight},limit_1`,
      `quality,q_${normalizedQuality}`,
      'format,webp'
    ].join('/')
    url.searchParams.set('x-oss-process', process)
    return url.toString()
  } catch {
    return value
  }
}
