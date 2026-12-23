import axios from 'axios'

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 30000
})

let unauthorizedRedirecting = false

function getRequestPath(config = {}) {
  const rawUrl = config.url || ''
  try {
    return new URL(rawUrl, window.location.origin).pathname
  } catch {
    return rawUrl.split('?')[0] || ''
  }
}

function shouldRedirectOnUnauthorized(config = {}) {
  const path = getRequestPath(config)
  return ![
    '/user/login',
    '/user/register',
    '/user/register-unit-applicant',
    '/user/sms/send-code',
    '/user/reset-password-by-sms'
  ].includes(path)
}

function redirectToLoginAfterUnauthorized(message) {
  if (unauthorizedRedirecting) return
  unauthorizedRedirecting = true

  localStorage.removeItem('token')
  localStorage.removeItem('user')
  localStorage.removeItem('boyue_auth_user')

  window.alert(message)

  if (window.location.pathname !== '/login') {
    const redirect = `${window.location.pathname}${window.location.search}${window.location.hash}`
    window.location.href = `/login?redirect=${encodeURIComponent(redirect)}`
  } else {
    unauthorizedRedirecting = false
  }
}

api.interceptors.request.use(
  config => {
    const token = localStorage.getItem('token')
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  error => {
    return Promise.reject(error)
  }
)

api.interceptors.response.use(
  response => {
    const res = response.data
    if (res instanceof Blob) {
      return response
    }
    if (res.code !== 200) {
      console.error('API错误:', res.message)
      if (res.code === 401 && shouldRedirectOnUnauthorized(response.config)) {
        redirectToLoginAfterUnauthorized('未授权，请重新登录')
        return new Promise(() => {})
      }
      return Promise.reject(res)
    }
    return res
  },
  error => {
    console.error('网络错误:', error)
    let errorMessage = '网络连接失败，请检查网络设置'
    if (error.response) {
      const status = error.response.status
      switch (status) {
        case 401:
          errorMessage = '未授权，请重新登录'
          if (shouldRedirectOnUnauthorized(error.config)) {
            redirectToLoginAfterUnauthorized(errorMessage)
            return new Promise(() => {})
          }
          break
        case 403:
          errorMessage = '权限不足，无法访问'
          break
        case 404:
          errorMessage = '请求的资源不存在'
          break
        case 500:
          errorMessage = '服务器内部错误'
          break
        default:
          errorMessage = `请求失败 (${status})`
      }
    } else if (error.request) {
      errorMessage = '服务器无响应，请稍后再试'
    }
    return Promise.reject({ message: errorMessage, original: error })
  }
)

export const userApi = {
  login: (data) => api.post('/user/login', data),
  me: () => api.get('/user/me'),
  register: (data) => api.post('/user/register', data),
  registerUnitApplicant: (data) => api.post('/user/register-unit-applicant', data),
  sendSmsCode: (data) => api.post('/user/sms/send-code', data),
  resetPasswordBySms: (data) => api.post('/user/reset-password-by-sms', data),
  getList: () => api.get('/user/list'),
  getListWithPage: (params = {}) => api.get('/user/list/page', { params }),
  getDetail: (id) => api.get(`/user/detail/${id}`),
  create: (data) => api.post('/user/create', data),
  update: (data) => api.put('/user/update', data),
  updateInfo: (data) => api.put('/user/update-info', data),
  updateProfile: (data) => api.put('/user/profile', data),
  changePassword: (data) => api.put('/user/change-password', data),
  delete: (id) => api.delete(`/user/delete/${id}`),
  deleteBatch: (ids) => api.delete('/user/delete-batch', { data: ids }),
  resetPassword: (id, password) => api.put(`/user/reset-password/${id}`, { password }),
  updateUserType: (id, userType) => api.put(`/user/update-user-type/${id}`, { userType })
}

export const eventApi = {
  getList: () => api.get('/event/list'),
  getAllList: () => api.get('/event/list/all'),
  getMyEvents: () => api.get('/event/my-events'),
  getDetail: (id) => api.get(`/event/detail/${id}`),
  getDelegationRules: (id) => api.get(`/event/${id}/delegation-rules`),
  updateDelegationRules: (id, rules, policy) => api.put(`/event/${id}/delegation-rules`, { rules, policy }),
  getListWithPage: (params) => api.get('/event/list/page', { params }),
  getOrganizers: () => api.get('/event/organizers'),
  create: (data) => api.post('/event/create', data),
  update: (data) => api.put('/event/update', data),
  updateStatus: (id, status) => api.put(`/event/update-status/${id}`, { status }),
  audit: (id, auditStatus, reason = '') => api.put(`/event/audit/${id}`, { auditStatus, reason }),
  delete: (id) => api.delete(`/event/delete/${id}`),
  deleteBatch: (ids) => api.delete('/event/delete-batch', { data: ids }),
  uploadRegulation: (id, formData) => api.post(`/event/${id}/regulation`, formData),
  previewRegulation: (id, onDownloadProgress) => api.get(`/event/${id}/regulation`, {
    responseType: 'blob',
    onDownloadProgress
  }),
  deleteRegulation: (id) => api.delete(`/event/${id}/regulation`),
  uploadOrderBook: (id, formData) => api.post(`/event/${id}/order-book`, formData),
  downloadOrderBook: (id, onDownloadProgress) => api.get(`/event/${id}/order-book`, {
    responseType: 'blob',
    onDownloadProgress
  }),
  exportGeneratedOrderBook: (id, format = 'docx', onDownloadProgress) => api.get(`/event/${id}/order-book/export`, {
    params: { format },
    responseType: 'blob',
    onDownloadProgress
  }),
  exportWeighInSheet: (id, onDownloadProgress) => api.get(`/event/${id}/weigh-in-sheet`, {
    responseType: 'blob',
    onDownloadProgress
  }),
  deleteOrderBook: (id) => api.delete(`/event/${id}/order-book`)
}

export const dashboardApi = {
  getOverview: () => api.get('/dashboard/overview')
}

export const fileApi = {
  uploadImage: (formData) => api.post('/file/image', formData)
}

export const eventStaffApi = {
  list: (eventId) => api.get(`/event/${eventId}/staff`),
  createRole: (eventId, data) => api.post(`/event/${eventId}/staff/roles`, data),
  updateRole: (eventId, roleId, data) => api.put(`/event/${eventId}/staff/roles/${roleId}`, data),
  deleteRole: (eventId, roleId) => api.delete(`/event/${eventId}/staff/roles/${roleId}`),
  createMember: (eventId, data) => api.post(`/event/${eventId}/staff/members`, data),
  updateMember: (eventId, memberId, data) => api.put(`/event/${eventId}/staff/members/${memberId}`, data),
  deleteMember: (eventId, memberId) => api.delete(`/event/${eventId}/staff/members/${memberId}`)
}

function signupAuditBatch(rows) {
  const ids = rows.map(row => Number(row.id))
  const revisions = rows.filter(row => row.revision != null)
  return revisions.length
    ? { ids, expectedRevisions: Object.fromEntries(revisions.map(row => [row.id, row.revision])) }
    : { ids }
}

export const signupApi = {
  getList: () => api.get('/signup/list'),
  getMySignups: () => api.get('/signup/my-signups'),
  saveFull: (data) => api.post('/signup/save-full', data),
  saveDraft: (data) => api.post('/signup/draft', data),
  getDraft: (eventId, unitId) => api.get('/signup/draft', { params: { eventId, unitId } }),
  deleteDraft: (eventId, unitId) => api.delete('/signup/draft', { params: { eventId, unitId } }),
  startEdit: (id) => api.put(`/signup/start-edit/${id}`),
  getDetail: (id) => api.get(`/signup/detail/${id}`),
  getByEventId: (eventId) => api.get(`/signup/event/${eventId}`),
  getByUnitId: (unitId) => api.get(`/signup/unit/${unitId}`),
  getByUserId: (userId) => api.get(`/signup/user/${userId}`),
  withdraw: (id) => api.put(`/signup/withdraw/${id}`),
  delete: (id) => api.delete(`/signup/delete/${id}`),
  deleteBatch: (ids) => api.delete('/signup/delete-batch', { data: ids }),
  approveBatch: (rows) => {
    const body = signupAuditBatch(rows)
    return body.expectedRevisions
      ? api.put('/signup/approve-batch-versioned', body)
      : api.put('/signup/approve-batch', body.ids)
  },
  rejectBatch: (rows, reason = '') => api.put('/signup/reject-batch', { ...signupAuditBatch(rows), reason }),
  audit: (id, status, reason = '', expectedRevision) => api.put(`/signup/audit/${id}`, { status, reason, expectedRevision }),
  getFullInfoBySignupId: (signupId) => api.get(`/signup/full-info/signup/${signupId}`),
  getFullInfoByEventId: (eventId, onDownloadProgress) => api.get(`/signup/full-info/${eventId}`, {
    onDownloadProgress
  }),
  exportRoster: (signupId, onDownloadProgress) => api.get(`/signup/${signupId}/roster/export`, {
    responseType: 'blob',
    onDownloadProgress
  })
}

export const badgeApi = {
  exportBadges: (data) => api.post('/badges/export', data, {
    responseType: 'blob'
  }),
  createExport: (data) => api.post('/badges/exports', data),
  getExport: (taskId) => api.get(`/badges/exports/${taskId}`),
  getExports: (eventId) => api.get('/badges/exports', { params: { eventId } }),
  getDownloadUrl: (taskId) => api.get(`/badges/exports/${taskId}/download-url`),
  downloadTemplateKit: (onDownloadProgress) => api.get('/badges/template-kit', {
    responseType: 'blob',
    onDownloadProgress
  }),
  getTemplates: (eventId) => api.get(`/event/${eventId}/badge-templates`),
  applyDefaultTemplates: (eventId) => api.post(`/event/${eventId}/badge-templates/defaults`),
  uploadTemplate: (eventId, role, formData) => api.post(`/event/${eventId}/badge-templates/${role}`, formData),
  getPreviewCandidates: (eventId, role, params = {}) => api.get(
    `/event/${eventId}/badge-templates/${role}/candidates`,
    { params }
  ),
  previewTemplate: (eventId, role, personKey) => api.get(
    `/event/${eventId}/badge-templates/${role}/preview`,
    {
      params: personKey ? { personKey } : {},
      responseType: 'blob'
    }
  ),
  verify: (token) => api.get('/badges/verify', { params: { token } })
}

export const signupDetailApi = {
  getList: () => api.get('/signup-detail/list'),
  getFullList: () => api.get('/signup-detail/full-list'),
  getPage: (params) => api.get('/signup-detail/page', { params }),
  getGroupedList: (params) => api.get('/signup-detail/grouped-list', { params }),
  getDetail: (id) => api.get(`/signup-detail/detail/${id}`),
  getBySignupId: (signupId) => api.get('/signup-detail/list', { params: { signupId } }),
  update: (data) => api.put('/signup-detail/update', data),
  delete: (id) => api.delete(`/signup-detail/delete/${id}`),
  deleteBatch: (ids) => api.delete('/signup-detail/delete-batch', { data: ids })
}

export const signupCoachApi = {
  getList: () => api.get('/signup-coach/list'),
  getBySignupId: (signupId) => api.get('/signup-coach/list', { params: { signupId } })
}

export const unitApi = {
  getList: () => api.get('/unit/list'),
  getListWithPage: (params = {}) => api.get('/unit/list/page', { params }),
  search: (keyword) => api.get('/unit/search', { params: { keyword } }),
  getDetail: (id) => api.get(`/unit/detail/${id}`),
  create: (data) => api.post('/unit/create', data),
  update: (data) => api.put('/unit/update', data),
  delete: (id) => api.delete(`/unit/delete/${id}`)
}

export const unitBindingApi = {
  getMy: () => api.get('/unit-binding/my'),
  select: (id) => api.put(`/unit-binding/${id}/select`),
  unbind: (id, data = {}) => api.put(`/unit-binding/${id}/unbind`, data)
}

export const unitJoinRequestApi = {
  create: (data) => api.post('/unit-join-request/create', data),
  getMy: () => api.get('/unit-join-request/my'),
  getByUnit: (unitId, params = {}) => api.get(`/unit-join-request/unit/${unitId}`, { params }),
  audit: (id, data) => api.put(`/unit-join-request/${id}/audit`, data)
}

export const unitCreateRequestApi = {
  create: (data) => api.post('/unit-create-request/create', data),
  getMy: () => api.get('/unit-create-request/my'),
  getList: (params = {}) => api.get('/unit-create-request/list', { params }),
  audit: (id, data) => api.put(`/unit-create-request/${id}/audit`, data)
}

export const signupIntentionApi = {
  create: (data) => api.post('/signup-intention/create', data),
  getMy: () => api.get('/signup-intention/my'),
  getByUnit: (unitId, params = {}) => api.get(`/signup-intention/unit/${unitId}`, { params }),
  getEligibleAthletes: (params = {}) => api.get('/signup-intention/eligible-athletes', { params }),
  audit: (id, data) => api.put(`/signup-intention/${id}/audit`, data)
}

export const eventUnitParticipationApi = {
  confirm: (data) => api.post('/event-unit-participation/confirm', data),
  cancel: (id, reason = '') => api.put(`/event-unit-participation/${id}/cancel`, { reason }),
  getMyUnit: () => api.get('/event-unit-participation/my-unit'),
  getByEvent: (eventId) => api.get(`/event-unit-participation/event/${eventId}`),
  exportIncompleteSignupUnits: (eventId, onDownloadProgress) => api.get(
    `/event-unit-participation/event/${eventId}/incomplete-signup/export`,
    { responseType: 'blob', onDownloadProgress }
  )
}

export const athleteApi = {
  getList: (params = {}) => api.get('/athlete/list', { params }),
  getListWithPage: (params = {}) => api.get('/athlete/list/page', { params }),
  getDetail: (id) => api.get(`/athlete/detail/${id}`),
  create: (data) => api.post('/athlete/create', data),
  update: (data) => api.put('/athlete/update', data),
  delete: (id) => api.delete(`/athlete/delete/${id}`),
  deleteBatch: (ids) => api.delete('/athlete/delete-batch', { data: ids }),
  batchCreate: (data) => api.post('/athlete/batch-create', data)
}

export const coachApi = {
  getList: (params = {}) => api.get('/coach/list', { params }),
  create: (data) => api.post('/coach/create', data),
  update: (data) => api.put('/coach/update', data),
  delete: (id) => api.delete(`/coach/delete/${id}`)
}

export const leaderApi = {
  getList: (params = {}) => api.get('/leader/list', { params }),
  create: (data) => api.post('/leader/create', data),
  update: (data) => api.put('/leader/update', data),
  delete: (id) => api.delete(`/leader/delete/${id}`)
}

let configReadSequence = 0

function freshConfigParams(params = {}) {
  return { ...params, _refresh: `${Date.now()}-${++configReadSequence}` }
}

export const contestApi = {
  scoring: id => api.get('/contest/scoring/' + id),
  saveScoring: (id, rules) => api.put('/contest/scoring/' + id, rules),
  getProjectCatalog: () => api.get('/contest/project-catalog', { params: freshConfigParams() }),
  getList: (eventId, { fresh = false } = {}) => {
    const params = { eventId }
    return api.get('/contest/list', { params: fresh ? freshConfigParams(params) : params })
  },
  getDetail: (id) => api.get(`/contest/detail/${id}`),
  create: (data) => api.post('/contest/create', data),
  createBatch: (data) => api.post('/contest/create-batch', data),
  update: (data) => api.put('/contest/update', data),
  delete: (id) => api.delete(`/contest/delete/${id}`),
  deleteBatch: (ids) => api.delete('/contest/delete-batch', { data: ids })
}

export const projectCatalogApi = {
  getList: () => api.get('/project-catalog/list'),
  create: (data) => api.post('/project-catalog/create', data),
  update: (data) => api.put('/project-catalog/update', data)
}

export const contestGroupApi = {
  getList: (params = {}) => api.get('/contest-group/list', { params }),
  getDetail: (id) => api.get(`/contest-group/detail/${id}`),
  create: (data) => api.post('/contest-group/create', data),
  createBatch: (data) => api.post('/contest-group/create-batch', data),
  update: (data) => api.put('/contest-group/update', data),
  delete: (id) => api.delete(`/contest-group/delete/${id}`),
  deleteBatch: (ids) => api.delete('/contest-group/delete-batch', { data: ids })
}

export const contestGroupItemApi = {
  saveGroupConfig: (group, items) => api.post('/contest-group-item/save-group-config', { group, items }),
  getList: (params = {}) => api.get('/contest-group-item/list', { params }),
  createBatch: (data) => api.post('/contest-group-item/create-batch', data),
  replace: (contestGroupId, data) => api.put(`/contest-group-item/replace/${contestGroupId}`, data)
}

// Administrative configuration must reflect writes immediately. Public pages can keep cached reads.
export function loadEventContestConfig(eventId) {
  const params = freshConfigParams({ eventId })
  return Promise.all([
    contestApi.getList(eventId, { fresh: true }),
    contestGroupApi.getList(params),
    contestGroupItemApi.getList(params)
  ])
}

export const schedulerApi = {
  getList: () => api.get('/schedulers/list'),
  getNames: () => api.get('/schedulers/names')
}

export const aiApi = {
  getStatus: () => api.get('/ai/status'),
  submitFeedback: (id, resolved) => api.put(`/ai/logs/${id}/feedback`, { resolved }),
  getKnowledge: () => api.get('/ai/admin/knowledge'),
  createKnowledge: (data) => api.post('/ai/admin/knowledge', data),
  updateKnowledge: (id, data) => api.put(`/ai/admin/knowledge/${id}`, data),
  deleteKnowledge: (id) => api.delete(`/ai/admin/knowledge/${id}`),
  getStats: () => api.get('/ai/admin/stats')
}

export default api
