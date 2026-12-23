export function normalizedProjectMapping(mapping) {
  return Object.entries(mapping || {}).filter(([, value]) => value)
    .map(([key, value]) => [key, Number(value)])
    .sort(([a], [b]) => a.localeCompare(b))
}

export function canConfirmMeetSync(result, currentMapping, approvedRevision) {
  const preview = result?.preview
  return !!result?.previewId && result.revision === approvedRevision
    && result.mappingKey === JSON.stringify(normalizedProjectMapping(currentMapping))
    && !preview?.errors?.length && !Object.keys(preview?.resetCounts || {}).length
}
