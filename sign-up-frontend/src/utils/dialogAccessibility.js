const layerSelector = [
  '.modal-mask',
  '.modal-overlay',
  '.admin-modal-overlay',
  '.draft-confirm-overlay',
  '.signup-detail-mask',
  '.config-editor-overlay',
].join(',')

const panelSelector = [
  '[role="dialog"]',
  '[class*="-modal"]',
  '.signup-list-drawer',
].join(',')

const closeSelector = [
  '[aria-label*="关闭"]',
  '.modal-close',
  '.admin-close-btn',
  '.draft-confirm-close',
  '.close-btn',
  '[data-dialog-close]',
].join(',')

const focusableSelector = [
  'button:not([disabled])',
  '[href]',
  'input:not([disabled])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]:not([tabindex="-1"])',
].join(',')

function visibleLayers() {
  return [...document.querySelectorAll(layerSelector)]
    .map((layer, index) => ({
      layer,
      index,
      style: window.getComputedStyle(layer),
    }))
    .filter(({ layer, style }) => (
      style.display !== 'none'
      && style.visibility !== 'hidden'
      && layer.getClientRects().length > 0
    ))
    .sort((a, b) => {
      const aZIndex = Number.parseInt(a.style.zIndex, 10) || 0
      const bZIndex = Number.parseInt(b.style.zIndex, 10) || 0
      return aZIndex - bZIndex || a.index - b.index
    })
    .map(({ layer }) => layer)
}

export function installDialogAccessibility() {
  if (typeof window === 'undefined' || typeof MutationObserver === 'undefined') return () => {}

  let activeLayer = null
  let activePanel = null
  let syncQueued = false
  let generatedTitleId = 0
  const restoreTargets = new WeakMap()

  function preparePanel(panel) {
    panel.setAttribute('role', panel.getAttribute('role') || 'dialog')
    panel.setAttribute('aria-modal', 'true')
    if (!panel.hasAttribute('tabindex')) panel.setAttribute('tabindex', '-1')

    if (!panel.hasAttribute('aria-label') && !panel.hasAttribute('aria-labelledby')) {
      const title = panel.querySelector('h1, h2, h3')
      if (title) {
        if (!title.id) title.id = `app-dialog-title-${++generatedTitleId}`
        panel.setAttribute('aria-labelledby', title.id)
      }
    }
  }

  function sync() {
    syncQueued = false
    const layers = visibleLayers()
    const nextLayer = layers.at(-1) || null
    if (nextLayer === activeLayer) return

    const previousLayer = activeLayer
    const previousRestoreTarget = previousLayer ? restoreTargets.get(previousLayer) : null
    const previousLayerStillVisible = previousLayer ? layers.includes(previousLayer) : false

    if (!nextLayer) {
      activeLayer = null
      activePanel = null
      document.body.classList.remove('has-app-modal')
      previousRestoreTarget?.focus?.({ preventScroll: true })
      return
    }

    if (!restoreTargets.has(nextLayer)) restoreTargets.set(nextLayer, document.activeElement)
    activeLayer = nextLayer
    activePanel = nextLayer.querySelector(panelSelector) || nextLayer.firstElementChild
    if (!activePanel) return

    preparePanel(activePanel)
    document.body.classList.add('has-app-modal')

    queueMicrotask(() => {
      if (previousLayer && !previousLayerStillVisible && activePanel?.contains(previousRestoreTarget)) {
        previousRestoreTarget.focus({ preventScroll: true })
        return
      }
      const first = activePanel?.querySelector(focusableSelector)
      ;(first || activePanel)?.focus?.({ preventScroll: true })
    })
  }

  function queueSync() {
    if (syncQueued) return
    syncQueued = true
    queueMicrotask(sync)
  }

  function onKeydown(event) {
    if (!activeLayer || !activePanel) return

    if (event.key === 'Escape') {
      const close = activePanel.querySelector(closeSelector) || activeLayer.querySelector(closeSelector)
      if (close) {
        event.preventDefault()
        close.click()
      }
      return
    }

    if (event.key !== 'Tab') return
    const focusable = [...activePanel.querySelectorAll(focusableSelector)]
    if (!focusable.length) {
      event.preventDefault()
      activePanel.focus()
      return
    }

    const first = focusable[0]
    const last = focusable[focusable.length - 1]
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault()
      last.focus()
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault()
      first.focus()
    }
  }

  const observer = new MutationObserver(queueSync)
  observer.observe(document.body, { childList: true, subtree: true })
  document.addEventListener('keydown', onKeydown, true)
  queueSync()

  return () => {
    observer.disconnect()
    document.removeEventListener('keydown', onKeydown, true)
    document.body.classList.remove('has-app-modal')
  }
}
