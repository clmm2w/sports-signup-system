<script setup>
import { computed, ref, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { eventApi, signupApi, contestGroupApi, contestApi, coachApi, athleteApi, signupDetailApi, signupCoachApi } from '../../utils/api'
import { useAuth } from '../../composables/useAuth'

const route = useRoute()
const router = useRouter()
const { currentUser, isAuthenticated } = useAuth()

const selectedId = ref(route.params.eventId || 1)
const eventData = ref(null)
const contestGroups = ref([])
const loading = ref(false)
const events = ref([])

async function loadEventData(eventId) {
  loading.value = true
  try {
    const response = await eventApi.getDetail(eventId)
    eventData.value = {
      ...response.data,
      signupPeriod: response.data.signupStart ? `${response.data.signupStart.split('T')[0]} 至 ${response.data.signupEnd.split('T')[0]}` : '未知',
      gamePeriod: response.data.gameStart ? `${response.data.gameStart.split('T')[0]} 至 ${response.data.gameEnd.split('T')[0]}` : '未知',
    }

    const [groupRes, contestRes] = await Promise.all([
      contestGroupApi.getList({ eventId: eventId }),
      contestApi.getList(eventId)
    ])

    const contestMap = new Map();
    (contestRes.data || []).forEach(c => {
      contestMap.set(String(c.id), c.name);
    });

    const contestGroupMap = new Map();
    (groupRes.data || []).forEach(group => {
      const contestName = contestMap.get(String(group.contestId)) || '未知项目';
      if (!contestGroupMap.has(contestName)) {
        contestGroupMap.set(contestName, []);
      }
      contestGroupMap.get(contestName).push(group);
    });

    contestGroups.value = Array.from(contestGroupMap.entries()).map(([title, groups]) => {
      const rowMap = new Map();
      groups.forEach(group => {
        const key = `${group.name}-${group.years}`;
        if (!rowMap.has(key)) {
          rowMap.set(key, {
            name: group.name,
            years: group.years || '未知',
            male: [],
            female: []
          });
        }
        const row = rowMap.get(key);
        if (group.maleItems) {
          group.maleItems.split(',').forEach(item => {
            const trimmed = item.trim();
            if (trimmed && !row.male.includes(trimmed)) {
              row.male.push(trimmed);
            }
          });
        }
        if (group.femaleItems) {
          group.femaleItems.split(',').forEach(item => {
            const trimmed = item.trim();
            if (trimmed && !row.female.includes(trimmed)) {
              row.female.push(trimmed);
            }
          });
        }
      });

      return {
        key: title.replace(/\s+/g, '-'),
        title,
        rows: Array.from(rowMap.values()).map(row => ({
          ...row,
          male: row.male.join('、'),
          female: row.female.join('、')
        }))
      };
    });

    openKeys.value = new Set(contestGroups.value.map((g) => g.key));
  } catch (error) {
    console.error('获取赛事详情失败:', error)
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  try {
    const listResponse = await eventApi.getList()
    events.value = listResponse.data
    await loadEventData(selectedId.value)
  } catch (error) {
    console.error('初始化失败:', error)
  }
})

watch(selectedId, async (newId) => {
  await loadEventData(newId)
});

const isInSignupPeriod = computed(() => {
  if (!eventData.value || !eventData.value.signupStart || !eventData.value.signupEnd) {
    return false
  }

  const now = new Date();
  const signupStart = new Date(eventData.value.signupStart);
  const signupEnd = new Date(eventData.value.signupEnd);

  return now >= signupStart && now <= signupEnd;
});

const canSignup = computed(() => {
  return isAuthenticated.value && isInSignupPeriod.value;
});


const openKeys = ref(new Set());

function isOpen(key) {
  return openKeys.value.has(key);
}

function goBack() {
  if (window.history.length > 1) {
    router.back();
    return;
  }
  router.push('/');
}

function toggleGroup(key) {
  const next = new Set(openKeys.value);
  if (next.has(key)) {
    next.delete(key);
  } else {
    next.add(key);
  }
  openKeys.value = next;
}

const showSignupModal = ref(false)
const currentStep = ref(1)
const showSelectAthleteModal = ref(false)
const selectedAthletes = ref([])

const signupUnits = ref([])
const selectedUnit = ref(null)
const headCoaches = ref([])
const assistantCoaches = ref([])
const leaders = ref([])
const staff = ref([])
const athletes = ref([])
const registeredAthletes = ref([])
const athleteTypes = ['个人', '团体', '混双']
const selectedAthleteType = ref('个人')
const signupContestGroups = ref([])
const signupContests = ref([])
const athleteSelections = ref({})

function getAthleteSelection(athleteId) {
  return athleteSelections.value[athleteId] || { contestId: '', groupId: '', levelName: '' }
}

function setAthleteSelection(athleteId, key, value) {
  if (!athleteSelections.value[athleteId]) {
    athleteSelections.value[athleteId] = { contestId: '', groupId: '', levelName: '' }
  }
  athleteSelections.value[athleteId][key] = value

  if (key === 'contestId') {
    athleteSelections.value[athleteId].groupId = ''
    athleteSelections.value[athleteId].levelName = ''
  } else if (key === 'groupId') {
    athleteSelections.value[athleteId].levelName = ''
  }
}

function getContestsForAthlete() {
  return signupContests.value
}

function getGroupsForAthlete(athlete) {
  const selection = getAthleteSelection(athlete.id)
  if (!selection.contestId) return signupContestGroups.value
  return signupContestGroups.value.filter(g => g.contestId === parseInt(selection.contestId))
}

function getLevelsForAthlete(athlete) {
  const selection = getAthleteSelection(athlete.id)
  if (!selection.groupId) return []

  const group = signupContestGroups.value.find(g => g.id === parseInt(selection.groupId))
  if (!group) return []

  const items = athlete.gender === '男' ? group.maleItems : group.femaleItems
  return items ? items.split(',').map(item => item.trim()).filter(item => item) : []
}

async function loadTeamMembersForUnit(unitId) {
  try {
    const res = await coachApi.getList({ unitId })
    const members = res.data || []
    headCoaches.value = members.filter(m => m.role === '主教练').map(m => ({ ...m, checked: false }))
    assistantCoaches.value = members.filter(m => m.role === '副教练').map(m => ({ ...m, checked: false }))
    leaders.value = members.filter(m => m.role === '领队').map(m => ({ ...m, checked: false }))
    staff.value = members.filter(m => m.role === '工作人员').map(m => ({ ...m, checked: false }))
  } catch (error) {
    console.error('加载带队成员失败:', error)
  }
}

async function loadAthletesForUnit(unitId) {
  try {
    const res = await athleteApi.getList({ unitId })
    athletes.value = res.data || []
  } catch (error) {
    console.error('加载运动员失败:', error)
  }
}

async function openSignup() {
  if (!isAuthenticated.value) {
    router.push('/login')
    return
  }

  if (!isInSignupPeriod.value) {
    alert('当前不在报名时间范围内，无法报名')
    return
  }

  if (!currentUser.value?.unit) {
    alert('您还没有绑定单位，请先绑定单位后再报名')
    return
  }

  signupUnits.value = [currentUser.value.unit]
  selectedUnit.value = currentUser.value.unit

  if (selectedId.value) {
    try {
      const [groupRes, contestRes] = await Promise.all([
        contestGroupApi.getList({ eventId: selectedId.value }),
        contestApi.getList(selectedId.value)
      ])
      signupContestGroups.value = groupRes.data || []
      signupContests.value = contestRes.data || []
    } catch (error) {
      console.error('加载数据失败:', error)
      signupContestGroups.value = []
      signupContests.value = []
    }
  }

  await loadTeamMembersForUnit(currentUser.value.unit.id)
  await loadAthletesForUnit(currentUser.value.unit.id)

  showSignupModal.value = true
  currentStep.value = 1
}

function closeSignup() {
  showSignupModal.value = false
  currentStep.value = 1
  selectedUnit.value = null
  headCoaches.value = []
  assistantCoaches.value = []
  leaders.value = []
  staff.value = []
  athletes.value = []
  registeredAthletes.value = []
  athleteSelections.value = {}
}

function selectUnit(unit) {
  selectedUnit.value = unit
}

function toggleHeadCoach(coach) {
  coach.checked = !coach.checked
}

function toggleAssistantCoach(coach) {
  coach.checked = !coach.checked
}

function toggleLeader(leader) {
  leader.checked = !leader.checked
}

function toggleStaff(staffMember) {
  staffMember.checked = !staffMember.checked
}

function openSelectAthleteModal() {
  selectedAthletes.value = registeredAthletes.value.map(a => a.id)
  showSelectAthleteModal.value = true
}

function closeSelectAthleteModal() {
  showSelectAthleteModal.value = false
}

function toggleSelectAthlete(athleteId) {
  const index = selectedAthletes.value.indexOf(athleteId)
  if (index > -1) {
    selectedAthletes.value.splice(index, 1)
  } else {
    selectedAthletes.value.push(athleteId)
  }
}

function toggleSelectAllAthletes() {
  if (selectedAthletes.value.length === athletes.value.length) {
    selectedAthletes.value = []
  } else {
    selectedAthletes.value = athletes.value.map(a => a.id)
  }
}

function confirmSelectAthletes() {
  registeredAthletes.value = athletes.value.filter(a => selectedAthletes.value.includes(a.id))
  closeSelectAthleteModal()
}

function deleteRegisteredAthlete(id) {
  registeredAthletes.value = registeredAthletes.value.filter(a => a.id !== id)
  delete athleteSelections.value[id]
}

function nextStep() {
  // 步骤1：选择单位
  if (currentStep.value === 1) {
    if (!selectedUnit.value) {
      alert('请选择单位')
      return
    }
  }

  // 步骤2：录入领队及教练（可选，但建议至少选择一个）
  if (currentStep.value === 2) {
    const hasSelectedCoach = headCoaches.value.some(c => c.checked) ||
      assistantCoaches.value.some(c => c.checked) ||
      leaders.value.some(l => l.checked) ||
      staff.value.some(s => s.checked)
    if (!hasSelectedCoach) {
      const confirmed = confirm('您还没有选择任何带队成员，确定要继续吗？')
      if (!confirmed) return
    }
  }

  // 步骤3：选手报名 - 必须选择至少一个运动员且选择项目
  if (currentStep.value === 3) {
    if (registeredAthletes.value.length === 0) {
      alert('请至少选择一个运动员')
      return
    }

    // 检查每个运动员是否都选择了项目
    const allAthletesHaveSelection = registeredAthletes.value.every(athlete => {
      const selection = getAthleteSelection(athlete.id)
      return selection.contestId && selection.groupId && selection.levelName
    })

    if (!allAthletesHaveSelection) {
      alert('请为每个选择的运动员选择项目、组别和级别')
      return
    }
  }

  if (currentStep.value < 5) {
    currentStep.value++
  }
}

function prevStep() {
  if (currentStep.value > 1) {
    currentStep.value--
  }
}

async function submitSignup() {
  if (!selectedId.value || !selectedUnit.value) {
    alert('请先选择赛事和单位')
    return
  }

  if (!currentUser.value || !currentUser.value.id) {
    alert('请先登录')
    return
  }

  loading.value = true
  try {
    const existingSignups = await signupApi.getByEventId(selectedId.value)
    const hasValidSignup = existingSignups.data?.some(s =>
      s.unitId === selectedUnit.value.id && s.status !== 'rejected'
    )

    if (hasValidSignup) {
      alert('该单位已报名此赛事，无法重复报名')
      loading.value = false
      return
    }

    if (registeredAthletes.value.length === 0) {
      alert('请至少选择一个运动员')
      loading.value = false
      return
    }

    const signupData = {
      eventId: selectedId.value,
      unitId: selectedUnit.value.id,
      userId: currentUser.value.id,
      status: 'pending'
    }

    const signupRes = await signupApi.create(signupData)
    const signupId = signupRes.data.id

    const selectedCoaches = [
      ...headCoaches.value.filter(c => c.checked),
      ...assistantCoaches.value.filter(c => c.checked),
      ...leaders.value.filter(l => l.checked),
      ...staff.value.filter(s => s.checked)
    ]

    for (const coach of selectedCoaches) {
      await signupCoachApi.create({
        signupId: signupId,
        coachId: coach.id
      })
    }

    for (const athlete of registeredAthletes.value) {
      const selection = getAthleteSelection(athlete.id)
      if (selection.groupId) {
        await signupDetailApi.create({
          signupId: signupId,
          athleteId: athlete.id,
          contestGroupId: parseInt(selection.groupId),
          item: selection.levelName || ''
        })
      }
    }

    alert('报名成功')
    currentStep.value = 5
  } catch (error) {
    console.error('提交报名失败:', error)
    alert('报名失败，请重试')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <main class="detail-page">
    <button type="button" class="back-up" @click="goBack" aria-label="返回上级">←</button>
    <div class="backdrop backdrop-left" aria-hidden="true"></div>
    <div class="backdrop backdrop-right" aria-hidden="true"></div>

    <section class="layout">
      <header class="top-card glass">
        <h1>赛事主页</h1>
        <div class="event-picker">
          <label for="eventId">赛事名称</label>
          <select id="eventId" v-model="selectedId">
            <option v-for="item in events" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </div>
      </header>

      <section class="hero-card glass">
        <div class="hero-logo" aria-hidden="true">赛事图</div>
        <h2>{{ eventData?.name }}</h2>
        <div class="hero-meta">
          <span>◴ 开赛时间：{{ eventData?.date }}</span>
          <span>⌖ 赛事地址：{{ eventData?.location }}</span>
        </div>

        <div class="hero-actions">
          <button 
            type="button" 
            class="signup-btn" 
            :class="{ 'disabled': eventData?.status !== 'open' }"
            :disabled="eventData?.status !== 'open'"
            @click="openSignup"
          >
            {{ eventData?.status === 'upcoming' ? '报名未开始' : (eventData?.status === 'open' ? '点击报名' : '报名已结束') }}
          </button>
        </div>
      </section>

      <section class="info-grid">
        <article class="panel glass">
          <h3>组织机构</h3>
          <div class="field-grid">
            <p class="label">主办单位</p>
            <p class="value">{{ eventData?.host }}</p>
            <p class="label">承办单位</p>
            <p class="value">{{ eventData?.organizerNickname }}</p>
          </div>
        </article>

        <article class="panel glass">
          <h3>报名时间</h3>
          <div class="field-grid">
            <p class="label">报名时间</p>
            <p class="value">{{ eventData?.signupPeriod }}</p>
            <p class="label">比赛时间</p>
            <p class="value">{{ eventData?.gamePeriod }}</p>
            <p class="label">联系方式</p>
            <p class="value">{{ eventData?.contact }}</p>
          </div>
        </article>
      </section>

      <section class="contest-section">
        <h3 class="section-title">竞技项目</h3>

        <article v-for="group in contestGroups" :key="group.key" class="contest-card glass">
          <button type="button" class="contest-head" @click="toggleGroup(group.key)">
            <span class="triangle" :class="{ closed: !isOpen(group.key) }">▼</span>
            <span>{{ group.title }}</span>
          </button>

          <div class="contest-table" v-show="isOpen(group.key)">
            <div v-for="row in group.rows" :key="`${group.key}-${row.name}`" class="contest-row">
              <div class="cell age">
                <p class="group-name">{{ row.name }}</p>
                <p class="group-years">({{ row.years }})</p>
              </div>

              <div class="cell types">
                <p class="type-title">男子组</p>
                <p class="type-value">{{ row.male }}</p>
              </div>

              <div class="cell types">
                <p class="type-title">女子组</p>
                <p class="type-value">{{ row.female }}</p>
              </div>
            </div>
          </div>
        </article>
      </section>
    </section>

    <div v-if="showSignupModal" class="modal-overlay" @click.self="closeSignup">
      <div class="signup-modal glass">
        <div class="modal-header">
          <h2>报名流程</h2>
          <button type="button" class="close-btn" @click="closeSignup">×</button>
        </div>

        <div class="progress-steps">
          <div class="step" :class="{ active: currentStep >= 1, completed: currentStep > 1 }">
            <div class="step-circle">1</div>
            <div class="step-label">选择单位</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 1 }"></div>
          <div class="step" :class="{ active: currentStep >= 2, completed: currentStep > 2 }">
            <div class="step-circle">2</div>
            <div class="step-label">录入领队及教练</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 2 }"></div>
          <div class="step" :class="{ active: currentStep >= 3, completed: currentStep > 3 }">
            <div class="step-circle">3</div>
            <div class="step-label">选手报名</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 3 }"></div>
          <div class="step" :class="{ active: currentStep >= 4, completed: currentStep > 4 }">
            <div class="step-circle">4</div>
            <div class="step-label">参赛选手</div>
          </div>
          <div class="step-line" :class="{ active: currentStep > 4 }"></div>
          <div class="step" :class="{ active: currentStep >= 5 }">
            <div class="step-circle">5</div>
            <div class="step-label">报名完成</div>
          </div>
        </div>

        <div class="modal-content">
          <div v-if="currentStep === 1" class="step-content">
            <h3>选择单位</h3>
            <div v-if="signupUnits.length === 0" class="empty-state">
              <p>您还没有绑定单位，无法报名</p>
            </div>
            <div v-else class="unit-list">
              <div
                v-for="unit in signupUnits"
                :key="unit.id"
                class="unit-item"
                :class="{ selected: selectedUnit?.id === unit.id }"
                @click="selectUnit(unit)"
              >
                <div class="unit-info">
                  <div class="field">
                    <span class="field-label">名称</span>
                    <span class="field-value">{{ unit.name }}</span>
                  </div>
                  <div class="field">
                    <span class="field-label">地区</span>
                    <span class="field-value">{{ unit.area || '-' }}</span>
                  </div>
                  <div class="field">
                    <span class="field-label">类型</span>
                    <span class="field-value">{{ unit.type }}</span>
                  </div>
                </div>
                <div class="unit-check" v-if="selectedUnit?.id === unit.id">✓</div>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 2" class="step-content">
            <h3>选择带队成员</h3>
            <div class="member-section">
              <div class="section-header">
                <span class="section-title">主教练</span>
              </div>
              <div class="member-list">
                <div v-for="coach in headCoaches" :key="coach.id" class="member-item">
                  <div class="member-name">{{ coach.name }}</div>
                  <input type="checkbox" :checked="coach.checked" @change="toggleHeadCoach(coach)" />
                </div>
                <div v-if="headCoaches.length === 0" class="empty-tip">暂无主教练</div>
              </div>
            </div>

            <div class="member-section">
              <div class="section-header">
                <span class="section-title">副教练</span>
              </div>
              <div class="member-list">
                <div v-for="coach in assistantCoaches" :key="coach.id" class="member-item">
                  <div class="member-name">{{ coach.name }}</div>
                  <input type="checkbox" :checked="coach.checked" @change="toggleAssistantCoach(coach)" />
                </div>
                <div v-if="assistantCoaches.length === 0" class="empty-tip">暂无副教练</div>
              </div>
            </div>

            <div class="member-section">
              <div class="section-header">
                <span class="section-title">领队</span>
              </div>
              <div class="member-list">
                <div v-for="leader in leaders" :key="leader.id" class="member-item">
                  <div class="member-name">{{ leader.name }}</div>
                  <input type="checkbox" :checked="leader.checked" @change="toggleLeader(leader)" />
                </div>
                <div v-if="leaders.length === 0" class="empty-tip">暂无领队</div>
              </div>
            </div>

            <div class="member-section">
              <div class="section-header">
                <span class="section-title">工作人员</span>
              </div>
              <div class="member-list">
                <div v-for="staffMember in staff" :key="staffMember.id" class="member-item">
                  <div class="member-name">{{ staffMember.name }}</div>
                  <input type="checkbox" :checked="staffMember.checked" @change="toggleStaff(staffMember)" />
                </div>
                <div v-if="staff.length === 0" class="empty-tip">暂无工作人员</div>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 3" class="step-content">
            <div class="athlete-type-tabs">
              <button
                class="type-tab active"
                @click="selectedAthleteType = '个人'"
              >
                个人
              </button>
              <button
                class="type-tab disabled"
                disabled
              >
                团体（未开放）
              </button>
              <button
                class="type-tab disabled"
                disabled
              >
                混双（未开放）
              </button>
            </div>

            <div class="select-athlete-section">
              <button type="button" class="action-btn blue" @click="openSelectAthleteModal">选择运动员</button>
            </div>

            <h3>已选择的参赛人员</h3>
            <div v-if="registeredAthletes.length === 0" class="empty-state">
              <p>暂无已选择的运动员，请点击上方按钮选择</p>
            </div>
            <div v-else class="registered-athlete-list">
              <div v-for="athlete in registeredAthletes" :key="athlete.id" class="registered-athlete-item">
                <div class="athlete-info">
                  <div class="athlete-name">{{ athlete.name }}</div>
                  <div class="athlete-idcard">{{ athlete.idCard }}</div>
                  <div class="athlete-gender">性别：{{ athlete.gender === '男' ? '男' : (athlete.gender === '女' ? '女' : '未知') }}</div>
                </div>
                <div class="athlete-actions">
                  <select
                    class="athlete-select"
                    :value="getAthleteSelection(athlete.id).contestId"
                    @change="setAthleteSelection(athlete.id, 'contestId', $event.target.value)"
                  >
                    <option value="">选择项目名称</option>
                    <option v-for="contest in getContestsForAthlete()" :key="contest.id" :value="contest.id">
                      {{ contest.name }}
                    </option>
                  </select>
                  <select
                    class="athlete-select"
                    :value="getAthleteSelection(athlete.id).groupId"
                    @change="setAthleteSelection(athlete.id, 'groupId', $event.target.value)"
                  >
                    <option value="">选择项目级别</option>
                    <option v-for="group in getGroupsForAthlete(athlete)" :key="group.id" :value="group.id">
                      {{ group.name }}
                    </option>
                  </select>
                  <select
                    class="athlete-select"
                    :value="getAthleteSelection(athlete.id).levelName"
                    @change="setAthleteSelection(athlete.id, 'levelName', $event.target.value)"
                    :disabled="!getAthleteSelection(athlete.id).groupId"
                  >
                    <option value="">选择级别名称</option>
                    <option v-for="level in getLevelsForAthlete(athlete)" :key="level" :value="level">
                      {{ level }}
                    </option>
                  </select>
                  <button type="button" class="action-btn red" @click="deleteRegisteredAthlete(athlete.id)">删除</button>
                </div>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 4" class="step-content">
            <h3>带队成员</h3>
            <div class="selected-members">
              <div v-for="coach in headCoaches.filter(c => c.checked)" :key="coach.id" class="selected-member">
                {{ coach.name }}
                <span class="member-role">主教练</span>
              </div>
              <div v-for="coach in assistantCoaches.filter(c => c.checked)" :key="coach.id" class="selected-member">
                {{ coach.name }}
                <span class="member-role">副教练</span>
              </div>
              <div v-for="leader in leaders.filter(l => l.checked)" :key="leader.id" class="selected-member">
                {{ leader.name }}
                <span class="member-role">领队</span>
              </div>
              <div v-for="staffMember in staff.filter(s => s.checked)" :key="staffMember.id" class="selected-member">
                {{ staffMember.name }}
                <span class="member-role">工作人员</span>
              </div>
              <div v-if="!headCoaches.filter(c => c.checked).length && !assistantCoaches.filter(c => c.checked).length && !leaders.filter(l => l.checked).length && !staff.filter(s => s.checked).length" class="empty-tip">
                未选择任何带队成员
              </div>
            </div>

            <h3 style="margin-top: 2rem;">运动员参赛信息</h3>
            <div class="registered-list">
              <div v-for="athlete in registeredAthletes" :key="athlete.id" class="registered-item">
                <div class="athlete-avatar">👤</div>
                <div class="athlete-info">
                  <div class="athlete-name">{{ athlete.name }}</div>
                </div>
                <button type="button" class="delete-btn" @click="deleteRegisteredAthlete(athlete.id)">🗑 删除</button>
              </div>
              <div v-if="registeredAthletes.length === 0" class="empty-state">
                <p>暂无运动员信息</p>
              </div>
            </div>
          </div>

          <div v-if="currentStep === 5" class="step-content complete-step">
            <div class="complete-icon">✓</div>
            <h3>报名完成</h3>
            <p>您的报名信息已成功提交</p>
            <button type="button" class="complete-btn" @click="closeSignup">完成</button>
          </div>
        </div>

        <div v-if="currentStep < 5" class="modal-footer">
          <button v-if="currentStep > 1" type="button" class="nav-btn prev-btn" @click="prevStep">上一步</button>
          <div class="spacer"></div>
          <button
            v-if="currentStep < 4"
            type="button"
            class="nav-btn next-btn"
            @click="nextStep"
          >
            下一步
          </button>
          <button
            v-if="currentStep === 4"
            type="button"
            class="nav-btn next-btn"
            @click="submitSignup"
          >
            提交报名
          </button>
        </div>
      </div>
    </div>

    <div v-if="showSelectAthleteModal" class="modal-overlay" @click.self="closeSelectAthleteModal">
      <div class="signup-modal">
        <div class="modal-header">
          <h2>选择运动员</h2>
          <button type="button" class="close-btn" @click="closeSelectAthleteModal">×</button>
        </div>

        <div class="modal-content">
          <div class="athlete-select-header-row">
            <label class="select-all-label">
              <input
                type="checkbox"
                :checked="athletes.length > 0 && selectedAthletes.length === athletes.length"
                @change="toggleSelectAllAthletes"
                :disabled="athletes.length === 0"
              />
              <span>全选</span>
            </label>
            <span class="select-count">已选择 {{ selectedAthletes.length }} 人</span>
          </div>

          <div class="athlete-select-list">
            <div class="athlete-select-header">
              <div class="select-col-name">姓名</div>
              <div class="select-col-idcard">身份证号</div>
              <div class="select-col-gender">性别</div>
              <div class="select-col-action">选择</div>
            </div>
            <div v-for="athlete in athletes" :key="athlete.id" class="athlete-select-row">
              <div class="select-col-name">{{ athlete.name }}</div>
              <div class="select-col-idcard">{{ athlete.idCard }}</div>
              <div class="select-col-gender">{{ athlete.gender === '男' ? '男' : (athlete.gender === '女' ? '女' : '未知') }}</div>
              <div class="select-col-action">
                <input type="checkbox" :checked="selectedAthletes.includes(athlete.id)" @change="toggleSelectAthlete(athlete.id)" />
              </div>
            </div>
            <div v-if="athletes.length === 0" class="empty-state">
              <p>该单位暂无运动员</p>
            </div>
          </div>
        </div>

        <div class="modal-footer">
          <button type="button" class="nav-btn prev-btn" @click="closeSelectAthleteModal">取消</button>
          <div class="spacer"></div>
          <button type="button" class="nav-btn next-btn" @click="confirmSelectAthletes">确认选择</button>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.detail-page {
  --accent-red: #ff3b30;
  --accent-orange: #ff6a00;
  min-height: 100vh;
  background:
    radial-gradient(circle at 6% 8%, rgba(255, 106, 0, 0.17) 0%, transparent 34%),
    radial-gradient(circle at 92% 12%, rgba(255, 59, 48, 0.13) 0%, transparent 31%),
    linear-gradient(180deg, #f8f8f9 0%, #eeeff2 100%);
  padding: 1rem;
  position: relative;
}

.backdrop {
  position: absolute;
  border-radius: 999px;
  filter: blur(52px);
  z-index: 0;
}

.backdrop-left {
  width: 260px;
  height: 260px;
  top: -90px;
  left: -80px;
  background: rgba(255, 106, 0, 0.28);
}

.backdrop-right {
  width: 330px;
  height: 330px;
  bottom: -150px;
  right: -120px;
  background: rgba(255, 59, 48, 0.2);
}

.layout {
  width: min(1360px, 100%);
  margin: 0 auto;
  position: relative;
  z-index: 1;
  display: grid;
  gap: 1rem;
}

.glass {
  background: rgba(255, 255, 255, 0.78);
  border: 1px solid rgba(255, 106, 0, 0.16);
  border-radius: 22px;
  box-shadow: 0 14px 30px rgba(15, 23, 42, 0.07);
}

.top-card { padding: 1.2rem 1.35rem; }
.top-card h1 { font-size: 1.45rem; font-weight: 700; }

.event-picker {
  margin-top: 0.9rem;
  display: grid;
  grid-template-columns: 104px minmax(0, 500px);
  align-items: center;
  gap: 0.8rem;
}

.event-picker label { font-weight: 560; color: #334155; }
.event-picker select {
  height: 44px;
  border-radius: 12px;
  border: 1px solid rgba(255, 106, 0, 0.28);
  padding: 0 0.75rem;
  background: rgba(255, 255, 255, 0.95);
  color: #1e293b;
}

.hero-card {
  padding: 2.2rem 1rem;
  display: grid;
  justify-items: center;
  text-align: center;
}

.hero-logo {
  width: 94px;
  height: 72px;
  border-radius: 14px;
  background: linear-gradient(145deg, #fff2e8, #fff8f3);
  border: 1px solid rgba(255, 106, 0, 0.25);
  color: #c2410c;
  display: grid;
  place-items: center;
}

.hero-card h2 {
  margin-top: 1.15rem;
  font-size: clamp(1.6rem, 3.2vw, 2.2rem);
  font-weight: 720;
}

.hero-meta {
  margin-top: 0.65rem;
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 1.1rem;
  color: #475569;
}

.hero-actions {
  margin-top: 1rem;
  display: flex;
  flex-wrap: wrap;
  gap: 0.8rem;
}



.download-btn {
  border: 1px solid rgba(255, 106, 0, 0.35);
  border-radius: 12px;
  padding: 0.6rem 1rem;
  background: rgba(255, 255, 255, 0.95);
  color: #9a3412;
  font-weight: 600;
}

.info-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1rem;
}

.panel { padding: 1.2rem; }
.panel h3 { font-size: 1.65rem; font-weight: 720; margin-bottom: 1rem; }

.field-grid {
  display: grid;
  grid-template-columns: 120px 1fr;
  gap: 0.9rem 1rem;
}

.label { color: #374151; font-weight: 560; }
.value {
  padding: 0.65rem 0.75rem;
  border: 1px solid rgba(255, 106, 0, 0.22);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.94);
  color: #475569;
}

.contest-section { padding-bottom: 2rem; }
.section-title {
  font-size: 1.85rem;
  font-weight: 720;
  margin: 0.1rem 0 0.8rem;
  color: #111827;
}

.contest-card { overflow: hidden; margin-bottom: 0.9rem; }
.contest-head {
  width: 100%;
  padding: 0.9rem 1rem;
  font-size: 1.5rem;
  font-weight: 700;
  color: #7c2d12;
  background: linear-gradient(90deg, rgba(255, 243, 237, 0.95), rgba(255, 255, 255, 0.9));
  border: none;
  border-bottom: 1px solid rgba(255, 106, 0, 0.18);
  display: flex;
  align-items: center;
  gap: 0.6rem;
  text-align: left;
  cursor: pointer;
}

.triangle {
  font-size: 1rem;
  transition: transform 0.2s ease;
}

.triangle.closed {
  transform: rotate(-90deg);
}

.contest-row {
  display: grid;
  grid-template-columns: 320px 1fr 1fr;
  border-top: 1px solid rgba(255, 106, 0, 0.14);
}

.contest-row:first-child { border-top: none; }
.cell { padding: 1rem 1.1rem; }
.cell + .cell { border-left: 1px solid rgba(255, 106, 0, 0.14); }

.group-name {
  font-size: 1.7rem;
  font-weight: 700;
  color: #111827;
}

.group-years {
  margin-top: 0.5rem;
  color: #6b7280;
  font-size: 1.2rem;
}

.type-title {
  color: #374151;
  font-weight: 600;
  margin-bottom: 0.6rem;
  border-bottom: 1px dashed rgba(255, 106, 0, 0.24);
  padding-bottom: 0.45rem;
}

.type-value {
  color: #4b5563;
  line-height: 1.65;
  font-size: 1.08rem;
}

@media (max-width: 1200px) {
  .contest-row { grid-template-columns: 260px 1fr 1fr; }
  .group-name { font-size: 1.35rem; }
  .group-years { font-size: 1rem; }
}

@media (max-width: 960px) {
  .info-grid { grid-template-columns: 1fr; }
  .contest-row { grid-template-columns: 1fr; }
  .cell + .cell { border-left: none; border-top: 1px solid rgba(255, 106, 0, 0.14); }
  .event-picker { grid-template-columns: 1fr; }
}
.back-up {
  position: fixed;
  top: 1.05rem;
  left: 1.05rem;
  z-index: 30;
  border: 1px solid rgba(255, 106, 0, 0.38);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.92);
  color: #9a3412;
  font-weight: 600;
  padding: 0.45rem 0.95rem;
  cursor: pointer;
}

.back-up:hover {
  background: rgba(255, 106, 0, 0.12);
}

.signup-btn {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  border: none;
  border-radius: 12px;
  padding: 0.6rem 1.2rem;
  font-weight: 600;
  cursor: pointer;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.signup-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 20px rgba(255, 59, 48, 0.3);
}

.signup-btn.disabled {
  background: linear-gradient(145deg, #9ca3af, #6b7280);
  cursor: not-allowed;
  transform: none;
  box-shadow: none;
}

.signup-btn.disabled:hover {
  transform: none;
  box-shadow: none;
}

.modal-overlay {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 1000;
  padding: 1rem;
}

.signup-modal {
  width: min(900px, 100%);
  max-height: 90vh;
  border-radius: 24px;
  background: rgba(255, 255, 255, 0.95);
  backdrop-filter: blur(10px);
  border: 1px solid rgba(255, 106, 0, 0.16);
  box-shadow: 0 14px 30px rgba(15, 23, 42, 0.1);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.modal-header {
  padding: 1.2rem 1.5rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.modal-header h2 {
  font-size: 1.4rem;
  font-weight: 700;
  color: #111827;
}

.close-btn {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.9);
  font-size: 1.5rem;
  color: #7c2d12;
  cursor: pointer;
  display: grid;
  place-items: center;
  line-height: 1;
}

.close-btn:hover {
  background: rgba(255, 106, 0, 0.1);
}

.progress-steps {
  display: flex;
  align-items: center;
  padding: 1.2rem 1.5rem;
  gap: 0.5rem;
}

.step {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.4rem;
  flex: 1;
}

.step-circle {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-weight: 700;
  font-size: 1.1rem;
  background: #e5e7eb;
  color: #6b7280;
  border: 2px solid #d1d5db;
  transition: all 0.3s ease;
}

.step.active .step-circle,
.step.completed .step-circle {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  border-color: transparent;
}

.step-label {
  font-size: 0.85rem;
  color: #6b7280;
  text-align: center;
  font-weight: 500;
}

.step.active .step-label,
.step.completed .step-label {
  color: #111827;
}

.step-line {
  height: 3px;
  flex: 1;
  background: #e5e7eb;
  border-radius: 2px;
  transition: background 0.3s ease;
}

.step-line.active {
  background: linear-gradient(90deg, #ff3b30, #ff6a00);
}

.modal-content {
  flex: 1;
  overflow-y: auto;
  padding: 1.5rem;
}

.step-content h3 {
  font-size: 1.25rem;
  font-weight: 700;
  margin-bottom: 1.2rem;
  color: #111827;
}

.unit-list {
  display: grid;
  gap: 0.8rem;
}

.unit-item {
  padding: 1rem;
  border: 2px solid rgba(255, 106, 0, 0.2);
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.9);
  cursor: pointer;
  display: flex;
  justify-content: space-between;
  align-items: center;
  transition: all 0.2s ease;
}

.unit-item:hover {
  border-color: rgba(255, 106, 0, 0.4);
  background: rgba(255, 106, 0, 0.05);
}

.unit-item.selected {
  border-color: #ff6a00;
  background: rgba(255, 106, 0, 0.1);
}

.unit-info {
  display: grid;
  grid-template-columns: 120px 1fr;
  gap: 0.6rem 1rem;
}

.field {
  display: flex;
  gap: 0.5rem;
  align-items: center;
}

.field-label {
  font-weight: 600;
  color: #374151;
  min-width: 60px;
}

.field-value {
  color: #111827;
  font-weight: 600;
  font-size: 1.1rem;
}

.unit-check {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  display: grid;
  place-items: center;
  font-size: 1.3rem;
  font-weight: 700;
}

.member-section {
  margin-bottom: 1.5rem;
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 0.8rem;
  padding-bottom: 0.6rem;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.section-title {
  font-size: 1rem;
  font-weight: 600;
  color: #374151;
}

.add-btn {
  padding: 0.4rem 0.9rem;
  border-radius: 8px;
  border: none;
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.member-list {
  display: flex;
  gap: 1rem;
  flex-wrap: wrap;
}

.member-item {
  padding: 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  min-width: 140px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.5rem;
}

.member-name {
  font-weight: 600;
  color: #111827;
  font-size: 1rem;
}

.athlete-type-tabs {
  display: flex;
  gap: 0.5rem;
  margin-bottom: 1.5rem;
}

.type-tab {
  padding: 0.6rem 1.2rem;
  border-radius: 10px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.9);
  color: #7c2d12;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s ease;
}

.type-tab.active {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  border-color: transparent;
}

.athlete-form {
  display: grid;
  gap: 1rem;
}

.form-field {
  display: flex;
  align-items: center;
  gap: 1rem;
  padding: 0.8rem 0;
  border-bottom: 1px solid rgba(255, 106, 0, 0.15);
}

.form-label {
  font-weight: 600;
  color: #374151;
  min-width: 100px;
  font-size: 1rem;
}

.form-value {
  color: #111827;
  font-size: 1.1rem;
  flex: 1;
}

.form-buttons {
  display: flex;
  gap: 0.6rem;
  flex-wrap: wrap;
}

.action-btn {
  padding: 0.5rem 0.9rem;
  border-radius: 8px;
  border: none;
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.action-btn.blue {
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
}

.action-btn.orange {
  background: linear-gradient(145deg, #f97316, #ea580c);
}

.action-btn.green {
  background: linear-gradient(145deg, #22c55e, #16a34a);
}

.selected-members {
  display: flex;
  gap: 1rem;
  flex-wrap: wrap;
  margin-bottom: 1rem;
}

.selected-member {
  padding: 0.8rem 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.3rem;
}

.member-role {
  font-size: 0.85rem;
  color: #6b7280;
}

.contest-selector {
  display: flex;
  gap: 1rem;
  align-items: center;
  margin-bottom: 1rem;
  flex-wrap: wrap;
}

.contest-select {
  flex: 1;
  min-width: 200px;
  padding: 0.7rem 1rem;
  border-radius: 10px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.95);
  font-size: 1rem;
  color: #111827;
}

.query-btn {
  padding: 0.7rem 1.2rem;
  border-radius: 10px;
  border: none;
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.note {
  color: #dc2626;
  font-size: 0.95rem;
  margin-bottom: 1rem;
}

.registered-list {
  display: grid;
  gap: 0.8rem;
}

.registered-item {
  padding: 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  align-items: center;
  gap: 1rem;
}

.athlete-avatar {
  width: 50px;
  height: 50px;
  border-radius: 10px;
  background: linear-gradient(145deg, #fff2e8, #fff8f2);
  display: grid;
  place-items: center;
  font-size: 1.8rem;
}

.athlete-name {
  font-weight: 700;
  color: #111827;
  font-size: 1.1rem;
}

.athlete-info {
  flex: 1;
}

.delete-btn {
  padding: 0.5rem 0.9rem;
  border-radius: 8px;
  border: none;
  background: linear-gradient(145deg, #ef4444, #dc2626);
  color: #fff;
  font-weight: 600;
  cursor: pointer;
}

.complete-step {
  text-align: center;
  padding: 2rem;
}

.complete-icon {
  width: 100px;
  height: 100px;
  border-radius: 50%;
  background: linear-gradient(145deg, #22c55e, #16a34a);
  color: #fff;
  font-size: 3rem;
  display: grid;
  place-items: center;
  margin: 0 auto 1.5rem;
}

.complete-step h3 {
  font-size: 1.6rem;
  margin-bottom: 0.5rem;
}

.complete-step p {
  color: #6b7280;
  margin-bottom: 1.5rem;
}

.complete-btn {
  padding: 0.8rem 2rem;
  border-radius: 12px;
  border: none;
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
  font-size: 1.1rem;
  font-weight: 700;
  cursor: pointer;
}

.modal-footer {
  padding: 1rem 1.5rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-top: 1px solid rgba(255, 106, 0, 0.15);
}

.nav-btn {
  padding: 0.7rem 1.5rem;
  border-radius: 10px;
  border: none;
  font-weight: 600;
  font-size: 1rem;
  cursor: pointer;
  transition: all 0.2s ease;
}

.prev-btn {
  background: linear-gradient(145deg, #2563eb, #1d4ed8);
  color: #fff;
}

.next-btn {
  background: linear-gradient(145deg, #ff3b30, #ff6a00);
  color: #fff;
}

.nav-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 16px rgba(0, 0, 0, 0.15);
}

.spacer {
  flex: 1;
}

@media (max-width: 768px) {
  .progress-steps {
    overflow-x: auto;
  }

  .step-label {
    font-size: 0.75rem;
  }

  .unit-info {
    grid-template-columns: 1fr;
  }

  .contest-selector {
    flex-direction: column;
  }

  .contest-select {
    width: 100%;
  }

  .registered-athlete-item {
    flex-direction: column;
    align-items: flex-start;
    gap: 1rem;
  }

  .athlete-select-header,
  .athlete-select-row {
    grid-template-columns: 1fr 1fr 60px 50px;
    font-size: 0.8rem;
  }

  .select-col-idcard {
    display: none;
  }
}

.empty-state {
  padding: 2rem;
  text-align: center;
  background: rgba(255, 255, 255, 0.8);
  border: 1px dashed rgba(255, 106, 0, 0.2);
  border-radius: 12px;
  color: #6b7280;
}

.empty-tip {
  color: #9ca3af;
  font-size: 0.95rem;
  padding: 0.5rem;
}

.select-athlete-section {
  margin-bottom: 1.5rem;
}

.registered-athlete-list {
  display: grid;
  gap: 0.8rem;
}

.registered-athlete-item {
  padding: 1rem;
  border: 1px solid rgba(255, 106, 0, 0.2);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.9);
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.athlete-idcard {
  color: #6b7280;
  font-size: 0.95rem;
  margin-top: 0.25rem;
}

.athlete-gender {
  color: #9ca3af;
  font-size: 0.85rem;
  margin-top: 0.25rem;
}

.athlete-actions {
  display: flex;
  gap: 0.5rem;
}

.action-btn.red {
  background: linear-gradient(145deg, #ef4444, #dc2626);
}

.athlete-select {
  padding: 0.5rem 0.7rem;
  border-radius: 8px;
  border: 1px solid rgba(255, 106, 0, 0.3);
  background: rgba(255, 255, 255, 0.95);
  font-size: 0.9rem;
  color: #111827;
  min-width: 140px;
  cursor: pointer;
}

.athlete-select:disabled {
  background: #f3f4f6;
  color: #9ca3af;
  cursor: not-allowed;
}

.type-tab.disabled {
  background: #e5e7eb;
  color: #9ca3af;
  cursor: not-allowed;
}

.athlete-select-header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 0.8rem 1rem;
  background: rgba(255, 106, 0, 0.05);
  border-radius: 8px;
  margin-bottom: 0.5rem;
}

.select-all-label {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  font-weight: 600;
  color: #374151;
  cursor: pointer;
}

.select-all-label input[type="checkbox"] {
  width: 18px;
  height: 18px;
  cursor: pointer;
}

.select-all-label input[type="checkbox"]:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.select-count {
  color: #6b7280;
  font-size: 0.9rem;
}

.athlete-select-list {
  max-height: 380px;
  overflow-y: auto;
}

.athlete-select-header {
  display: grid;
  grid-template-columns: 1fr 1.5fr 80px 60px;
  padding: 0.8rem 1rem;
  background: rgba(255, 106, 0, 0.05);
  border-radius: 8px;
  font-weight: 600;
  color: #374151;
  font-size: 0.95rem;
}

.athlete-select-row {
  display: grid;
  grid-template-columns: 1fr 1.5fr 80px 60px;
  padding: 0.8rem 1rem;
  border-bottom: 1px solid rgba(255, 106, 0, 0.1);
  align-items: center;
}

.athlete-select-row:hover {
  background: rgba(255, 106, 0, 0.03);
}

.select-col-name {
  font-weight: 600;
  color: #111827;
}

.select-col-idcard {
  color: #6b7280;
  font-size: 0.9rem;
}

.select-col-gender {
  color: #9ca3af;
  font-size: 0.9rem;
}

.select-col-action {
  text-align: center;
}
</style>



