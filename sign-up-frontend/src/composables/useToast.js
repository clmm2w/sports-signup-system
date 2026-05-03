import { readonly, ref } from 'vue'

const visible = ref(false)
const message = ref('')
const type = ref('success')

let timer = null

function showToast(text, toastType = 'success', duration = 1800) {
  message.value = text
  type.value = toastType
  visible.value = true

  if (timer) {
    clearTimeout(timer)
  }

  timer = setTimeout(() => {
    visible.value = false
  }, duration)
}

function hideToast() {
  if (timer) {
    clearTimeout(timer)
    timer = null
  }
  visible.value = false
}

export function useToast() {
  return {
    toastState: {
      get visible() {
        return visible.value
      },
      get message() {
        return message.value
      },
      get type() {
        return type.value
      }
    },
    showToast,
    hideToast,
  }
}
