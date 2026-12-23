// The API returns the event's Beijing local time without an offset.
export function signupTimestamp(value) {
  const text = String(value ?? '').trim().replace(' ', 'T')
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(text)) return NaN
  return Date.parse(text + '+08:00')
}

export function signupPeriodText(start, end) {
  if (![start, end].every(value => Number.isFinite(signupTimestamp(value)))) return '时间待定'
  const minute = value => value.slice(0, 16).replace('T', ' ')
  return minute(start) + ' 至 ' + minute(end) + '（北京时间）'
}

// Compare calendar months without converting either boundary to the viewer's time zone.
export function signupOverlapsMonth(event, month) {
  const key = value => /^\d{4}-(0[1-9]|1[0-2])-\d{2}/.test(value) ? value.slice(0, 7) : ''
  const start = key(event.signupStart)
  const end = key(event.signupEnd)
  if (!start || !end) return !(start || end) || (start || end) === month
  return start <= month && month <= end
}
