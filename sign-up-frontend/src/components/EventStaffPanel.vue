<script setup>
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { Pencil, Plus, Trash2, UploadCloud, UserRound } from '@lucide/vue'
import AppDialog from './ui/AppDialog.vue'
import { eventStaffApi, fileApi } from '../utils/api'
import { getThumbnailUrl } from '../utils/imageUrl'
import { useToast } from '../composables/useToast'

const props = defineProps({
  eventId: { type: Number, required: true },
  open: { type: Boolean, default: false },
})
const emit = defineEmits(['changed', 'close'])
const { showToast } = useToast()

const roster = ref(null)
const loading = ref(false)
const loadError = ref('')
const editor = ref(null)
const formError = ref('')
const saving = ref(false)
const uploading = ref(false)
const photoInput = useTemplateRef('photo-input')
const nameInput = useTemplateRef('name-input')
const cancelButton = useTemplateRef('cancel-button')
const addRoleButton = useTemplateRef('add-role-button')

const roles = computed(() => roster.value?.roles || [])
const count = computed(() => roster.value?.members.length || 0)
const groups = computed(() => {
  const byRole = new Map(roles.value.map(role => [role.id, { ...role, members: [] }]))
  for (const member of roster.value?.members || []) {
    byRole.get(member.roleId)?.members.push(member)
  }
  return [...byRole.values()]
})
const deleting = computed(() => editor.value?.action === 'delete')
const editorTitle = computed(() => {
  if (!editor.value) return ''
  const target = editor.value.kind === 'role' ? '岗位' : '人员'
  const action = deleting.value ? '删除' : editor.value.id ? '编辑' : '新增'
  return `${action}${target}`
})

async function loadRoster() {
  loading.value = true
  loadError.value = ''
  try {
    const { data } = await eventStaffApi.list(props.eventId)
    roster.value = { roles: data?.roles || [], members: data?.members || [] }
  } catch (error) {
    loadError.value = error.message || '加载主办方人员失败'
  } finally {
    loading.value = false
  }
}

async function showEditor(data) {
  formError.value = ''
  editor.value = data
  await nextTick()
  const focusTarget = data.action === 'delete' ? cancelButton.value : nameInput.value
  focusTarget?.focus()
}

function returnToRoster() {
  editor.value = null
  nextTick(() => addRoleButton.value?.focus())
}

function closeDialog() {
  if (editor.value) {
    returnToRoster()
  } else {
    emit('close')
  }
}

function editRole(role) {
  showEditor({ kind: 'role', id: role?.id, name: role?.name || '' })
}

function editMember(member) {
  showEditor({
    kind: 'member',
    id: member?.id,
    name: member?.name || '',
    roleId: member?.roleId ?? (roles.value.length === 1 ? roles.value[0].id : ''),
    photoUrl: member?.photoUrl || '',
  })
}

function requestDelete(kind, item) {
  if (kind === 'role' && item.members.length) {
    showToast('该岗位仍有人员，请先调整人员岗位', 'warning')
    return
  }
  showEditor({ kind, action: 'delete', id: item.id, name: item.name })
}

async function uploadPhoto(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file || !editor.value || uploading.value) return
  const currentEditor = editor.value
  const data = new FormData()
  data.append('file', file)
  data.append('scope', 'event-staff')
  data.append('eventId', String(props.eventId))
  uploading.value = true
  formError.value = ''
  try {
    const response = await fileApi.uploadImage(data)
    if (!response.data?.url) throw new Error('未获取到照片地址，请重新上传')
    currentEditor.photoUrl = response.data.url
  } catch (error) {
    formError.value = error.message || '上传照片失败'
  } finally {
    uploading.value = false
  }
}

async function submit() {
  if (!editor.value || saving.value || uploading.value) return
  const { kind, id, roleId, photoUrl, name: inputName } = editor.value
  const name = inputName.trim()
  const isRole = kind === 'role'
  const isDelete = deleting.value
  formError.value = ''
  if (!isDelete) {
    if (!name) formError.value = isRole ? '请填写岗位名称' : '请填写姓名'
    else if (isRole && [...name].length > 20) formError.value = '岗位名称最长 20 字符'
    else if (!isRole && !roleId) formError.value = '请选择岗位'
    if (formError.value) return
  }

  saving.value = true
  const eventId = props.eventId
  try {
    if (isRole) {
      if (isDelete) await eventStaffApi.deleteRole(eventId, id)
      else if (id) await eventStaffApi.updateRole(eventId, id, { name })
      else await eventStaffApi.createRole(eventId, { name })
    } else {
      const data = { name, roleId, photoUrl: photoUrl || null }
      if (isDelete) await eventStaffApi.deleteMember(eventId, id)
      else if (id) await eventStaffApi.updateMember(eventId, id, data)
      else await eventStaffApi.createMember(eventId, data)
    }
    showToast(isDelete ? '已删除' : '已保存', 'success')
    emit('changed')
    await loadRoster()
    returnToRoster()
  } catch (error) {
    formError.value = error.message || (isDelete ? '删除失败' : '保存失败')
  } finally {
    saving.value = false
  }
}

watch(() => props.eventId, loadRoster, { immediate: true })
watch(() => props.open, open => {
  if (!open) editor.value = null
})
</script>

<template>
  <AppDialog
    :open="open"
    :title="editorTitle || '主办方人员'"
    :dismissible="!saving && !uploading"
    @close="closeDialog"
  >
    <template v-if="!editor">
      <div class="staff-toolbar">
        <span v-if="roster" class="staff-count">{{ count }} 人</span>
        <div class="staff-actions">
          <button ref="add-role-button" type="button" class="staff-button" :disabled="loading || Boolean(loadError)" @click="editRole()">
            新增岗位
          </button>
          <button
            type="button"
            class="staff-button staff-primary"
            :disabled="!roles.length || loading || Boolean(loadError)"
            @click="editMember()"
          >
            <Plus :size="17" aria-hidden="true" /> 添加人员
          </button>
        </div>
      </div>

      <div v-if="loadError" class="staff-status" role="alert">
        {{ loadError }}
        <button type="button" class="staff-button" @click="loadRoster">重试</button>
      </div>
      <p v-else-if="loading && !roster" class="staff-status" role="status">正在加载人员…</p>
      <p v-else-if="!groups.length" class="staff-status">新增岗位后即可添加人员。</p>

      <div v-else class="staff-groups" :aria-busy="loading || saving">
        <section v-for="group in groups" :key="group.id" class="staff-group">
          <header class="staff-group-head">
            <div class="staff-group-title">
              <h3>{{ group.name }}</h3>
              <span>{{ group.members.length }} 人</span>
            </div>
            <div class="staff-actions staff-row-actions">
              <button
                type="button"
                class="staff-icon-button"
                :aria-label="`编辑岗位 ${group.name}`"
                title="编辑岗位"
                :disabled="loading || saving"
                @click="editRole(group)"
              ><Pencil :size="17" aria-hidden="true" /></button>
              <button
                type="button"
                class="staff-icon-button staff-remove"
                :aria-label="`删除岗位 ${group.name}`"
                title="删除岗位"
                :disabled="loading || saving"
                @click="requestDelete('role', group)"
              ><Trash2 :size="17" aria-hidden="true" /></button>
            </div>
          </header>
          <ul v-if="group.members.length" class="staff-members">
            <li v-for="member in group.members" :key="member.id">
              <span class="staff-person">
                <img
                  v-if="member.photoUrl"
                  :src="getThumbnailUrl(member.photoUrl, { width: 96, height: 96 })"
                  width="34"
                  height="34"
                  alt=""
                  decoding="async"
                  loading="lazy"
                />
                <span v-else class="staff-avatar" aria-hidden="true"><UserRound :size="17" /></span>
                <span>{{ member.name }}</span>
              </span>
              <span class="staff-actions staff-row-actions">
                <button
                  type="button"
                  class="staff-icon-button"
                  :aria-label="`编辑人员 ${member.name}`"
                  title="编辑人员"
                  :disabled="loading || saving"
                  @click="editMember(member)"
                ><Pencil :size="17" aria-hidden="true" /></button>
                <button
                  type="button"
                  class="staff-icon-button staff-remove"
                  :aria-label="`删除人员 ${member.name}`"
                  title="删除人员"
                  :disabled="loading || saving"
                  @click="requestDelete('member', member)"
                ><Trash2 :size="17" aria-hidden="true" /></button>
              </span>
            </li>
          </ul>
          <p v-else class="staff-group-empty">暂无人员</p>
        </section>
      </div>
    </template>

    <form v-else id="event-staff-form" class="staff-form" @submit.prevent="submit">
      <p v-if="deleting" class="staff-delete-confirm">
        确认删除「{{ editor.name }}」？<template v-if="editor.kind === 'member'">已制作的名牌二维码将失效。</template>
      </p>
      <template v-else>
        <label>
          {{ editor.kind === 'role' ? '岗位名称' : '姓名' }}
          <input
            ref="name-input"
            v-model="editor.name"
            type="text"
            :placeholder="editor.kind === 'role' ? '例如裁判长' : undefined"
            :disabled="saving"
            required
          />
        </label>
        <template v-if="editor.kind === 'member'">
          <label>
            岗位
            <select v-model="editor.roleId" :disabled="saving" required>
              <option value="" disabled>请选择岗位</option>
              <option v-for="role in roles" :key="role.id" :value="role.id">{{ role.name }}</option>
            </select>
          </label>
          <div class="staff-photo">
            <span>照片（选填）</span>
            <div class="staff-actions">
              <img v-if="editor.photoUrl" :src="getThumbnailUrl(editor.photoUrl, { width: 144, height: 180 })" alt="名牌照片" />
              <input ref="photo-input" type="file" accept=".jpg,.jpeg,.png,.webp" hidden @change="uploadPhoto" />
              <button type="button" class="staff-button" :disabled="saving || uploading" @click="photoInput?.click()">
                <UploadCloud :size="17" aria-hidden="true" />
                {{ uploading ? '正在上传' : editor.photoUrl ? '更换照片' : '上传照片' }}
              </button>
              <button
                v-if="editor.photoUrl"
                type="button"
                class="staff-button"
                :disabled="saving || uploading"
                @click="editor.photoUrl = ''"
              >移除照片</button>
            </div>
          </div>
        </template>
      </template>
      <p v-if="formError" class="staff-error" role="alert">{{ formError }}</p>
    </form>
    <template v-if="editor" #footer>
      <button ref="cancel-button" type="button" class="staff-button" :disabled="saving || uploading" @click="returnToRoster">取消</button>
      <button
        type="submit"
        form="event-staff-form"
        class="staff-button staff-primary"
        :class="{ 'staff-danger': deleting }"
        :disabled="saving || uploading"
      >{{ deleting ? '删除' : '保存' }}</button>
    </template>
  </AppDialog>
</template>

<style scoped>
.staff-toolbar { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: .65rem; margin-bottom: .85rem; }
.staff-toolbar .staff-actions { margin-inline-start: auto; }
.staff-group-title { display: flex; align-items: baseline; flex-wrap: wrap; gap: .3rem .65rem; min-width: 0; }
.staff-count, .staff-group-title span { color: #52627a; font-size: .85rem; white-space: nowrap; }
.staff-actions { display: flex; align-items: center; flex-wrap: wrap; gap: .5rem; }
.staff-button, .staff-icon-button {
  min-height: 40px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: .35rem;
  border: 1px solid #b7c6da;
  border-radius: 8px;
  padding: 0 .75rem;
  background: #fff;
  color: #2457a7;
  font: inherit;
  font-size: .85rem;
  font-weight: 650;
  cursor: pointer;
}
.staff-button:hover:not(:disabled), .staff-icon-button:hover:not(:disabled) { background: #eef7ff; }
.staff-button:disabled, .staff-icon-button:disabled { opacity: .52; cursor: not-allowed; }
.staff-primary, .staff-primary:hover:not(:disabled) { border-color: #2457a7; background: #2457a7; color: #fff; }
.staff-primary:hover:not(:disabled) { background: #194685; }
.staff-status { margin: 0; display: flex; align-items: center; gap: .75rem; padding: 1rem; border: 1px solid #dce5f0; border-radius: 10px; background: #f9fbff; color: #52627a; }
.staff-groups { display: grid; gap: .7rem; }
.staff-group { min-width: 0; overflow: hidden; border: 1px solid #cfdae9; border-radius: 10px; background: #fff; }
.staff-group-head { min-height: 52px; display: flex; align-items: center; justify-content: space-between; gap: .5rem; padding: .3rem .7rem .3rem .85rem; border-bottom: 1px solid #dce5f0; background: #f9fbff; }
.staff-group-title h3 { margin: 0; font-size: .98rem; overflow-wrap: anywhere; }
.staff-row-actions { flex-wrap: nowrap; gap: .2rem; }
.staff-icon-button { width: 36px; min-height: 36px; padding: 0; border-color: transparent; background: transparent; }
.staff-remove { color: #a33a36; }
.staff-remove:hover:not(:disabled) { background: #fff1f0; }
.staff-members { margin: 0; padding: 0; list-style: none; }
.staff-members li { display: flex; align-items: center; justify-content: space-between; gap: .5rem; padding: .35rem .7rem .35rem .85rem; }
.staff-members li + li { border-top: 1px solid #edf1f6; }
.staff-person { min-width: 0; display: flex; align-items: center; gap: .65rem; overflow-wrap: anywhere; }
.staff-person img, .staff-avatar { flex: 0 0 34px; width: 34px; height: 34px; border-radius: 7px; object-fit: cover; }
.staff-avatar { display: grid; place-items: center; background: #eef3fa; color: #52627a; }
.staff-group-empty { margin: 0; padding: .65rem .85rem; color: #52627a; font-size: .85rem; }
.staff-form { display: grid; gap: .9rem; color: #14213d; }
.staff-form label, .staff-photo { display: grid; gap: .38rem; font-size: .9rem; font-weight: 650; }
.staff-form input:not([type="file"]), .staff-form select { width: 100%; min-height: 42px; border: 1px solid #b7c6da; border-radius: 8px; padding: 0 .65rem; background: #fff; color: #14213d; font: inherit; }
.staff-photo img { width: 56px; height: 70px; border-radius: 7px; object-fit: cover; }
.staff-form p { margin: 0; overflow-wrap: anywhere; }
.staff-error { color: #a33a36; font-size: .85rem; }
.staff-delete-confirm { line-height: 1.5; }
.staff-danger, .staff-danger:hover:not(:disabled) { border-color: #a33a36; background: #a33a36; }
.staff-danger:hover:not(:disabled) { background: #872c29; }
button:focus-visible, input:focus-visible, select:focus-visible { outline: 3px solid #55c7d9; outline-offset: 2px; }
@media (max-width: 620px) {
  .staff-icon-button { width: 44px; min-height: 44px; }
}
</style>
