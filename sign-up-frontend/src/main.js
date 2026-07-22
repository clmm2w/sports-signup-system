import './assets/main.css'

import { createApp } from 'vue'
import { ArrowLeft, Check, Trash2, X } from '@lucide/vue'
import App from './App.vue'
import router from './router'
import { installDialogAccessibility } from './utils/dialogAccessibility'

const app = createApp(App)

app.component('IconArrowLeft', ArrowLeft)
app.component('IconCheck', Check)
app.component('IconTrash', Trash2)
app.component('IconX', X)
app.use(router).mount('#app')
installDialogAccessibility()
