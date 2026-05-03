<script setup>
import { reactive } from 'vue'
import { useToast } from '../../../composables/useToast'

const { showToast } = useToast()

const systemConfig = reactive({
  unitSignupSheet: '',
  eventSignupSheet: '',
})

function uploadConfigSheet(type) {
  if (type === 'unit') {
    systemConfig.unitSignupSheet = '单位报名信息表.xlsx'
    showToast('单位报名信息表上传成功（模拟）', 'success')
    return
  }
  systemConfig.eventSignupSheet = '赛事报名信息表.xlsx'
  showToast('赛事报名信息表上传成功（模拟）', 'success')
}

function submitConfigSheet(type) {
  if (type === 'unit') {
    if (!systemConfig.unitSignupSheet) {
      showToast('请先上传单位报名信息表', 'error')
      return
    }
    showToast('单位报名信息表提交成功', 'success')
    return
  }

  if (!systemConfig.eventSignupSheet) {
    showToast('请先上传赛事报名信息表', 'error')
    return
  }
  showToast('赛事报名信息表提交成功', 'success')
}

function previewConfigSheet(type) {
  const fileName = type === 'unit' ? systemConfig.unitSignupSheet : systemConfig.eventSignupSheet
  if (!fileName) {
    showToast('暂无可预览文件', 'error')
    return
  }
  showToast(`预览：${fileName}（模拟）`, 'success')
}

function downloadConfigSheet(type) {
  const fileName = type === 'unit' ? systemConfig.unitSignupSheet : systemConfig.eventSignupSheet
  if (!fileName) {
    showToast('暂无可下载文件', 'error')
    return
  }
  showToast(`下载：${fileName}（模拟）`, 'success')
}

function deleteConfigSheet(type) {
  if (type === 'unit') {
    if (!systemConfig.unitSignupSheet) {
      showToast('暂无可删除文件', 'error')
      return
    }
    systemConfig.unitSignupSheet = ''
    showToast('已删除单位报名信息表', 'success')
    return
  }

  if (!systemConfig.eventSignupSheet) {
    showToast('暂无可删除文件', 'error')
    return
  }
  systemConfig.eventSignupSheet = ''
  showToast('已删除赛事报名信息表', 'success')
}
</script>

<template>
  <div class="panel-card">
    <p class="panel-kicker">系统管理</p>
    <h1>系统配置</h1>

    <section class="system-config-block">
      <div class="system-config-row">
        <h3>单位报名信息表上传</h3>
        <button class="btn btn-primary" type="button" @click="submitConfigSheet('unit')">提交</button>
      </div>
      <div class="system-config-actions">
        <button class="btn btn-primary" type="button" @click="uploadConfigSheet('unit')">上传</button>
        <button class="btn btn-muted" type="button" @click="previewConfigSheet('unit')">预览</button>
        <button class="btn btn-muted" type="button" @click="downloadConfigSheet('unit')">下载</button>
        <button class="btn btn-muted" type="button" @click="deleteConfigSheet('unit')">删除</button>
      </div>
      <div class="system-config-preview">
        <span v-if="systemConfig.unitSignupSheet">{{ systemConfig.unitSignupSheet }}</span>
      </div>
    </section>

    <section class="system-config-block">
      <div class="system-config-row">
        <h3>赛事报名信息表上传</h3>
        <button class="btn btn-primary" type="button" @click="submitConfigSheet('event')">提交</button>
      </div>
      <div class="system-config-actions">
        <button class="btn btn-primary" type="button" @click="uploadConfigSheet('event')">上传</button>
        <button class="btn btn-muted" type="button" @click="previewConfigSheet('event')">预览</button>
        <button class="btn btn-muted" type="button" @click="downloadConfigSheet('event')">下载</button>
        <button class="btn btn-muted" type="button" @click="deleteConfigSheet('event')">删除</button>
      </div>
      <div class="system-config-preview">
        <span v-if="systemConfig.eventSignupSheet">{{ systemConfig.eventSignupSheet }}</span>
      </div>
    </section>
  </div>
</template>

<style scoped>
.panel-card { min-height: calc(100vh - 62px - 2rem); border: 1px solid rgba(148, 163, 184, 0.24); background: rgba(255, 255, 255, 0.82); border-radius: 16px; box-shadow: 0 10px 26px rgba(15, 23, 42, 0.07); padding: 1.25rem; }
.panel-kicker { font-size: 0.82rem; color: #64748b; margin-bottom: 0.45rem; text-transform: uppercase; letter-spacing: 0.08em; }
.panel-card h1 { font-size: 1.6rem; color: #0f172a; }
.system-config-block { margin-top: 1rem; border: 1px solid rgba(148, 163, 184, 0.24); border-radius: 12px; background: #fff; padding: 1rem; }
.system-config-row { display: flex; align-items: center; justify-content: space-between; gap: 0.8rem; }
.system-config-row h3 { margin: 0; color: #0f172a; font-size: 1.02rem; }
.system-config-actions { margin-top: 0.75rem; display: inline-flex; gap: 0.5rem; flex-wrap: wrap; }
.system-config-preview { margin-top: 0.75rem; width: 190px; min-height: 88px; border: 1px solid #e5e7eb; border-radius: 8px; background: #f8fafc; padding: 0.55rem; color: #475569; display: flex; align-items: flex-start; }
.btn { border: none; border-radius: 10px; padding: 0.56rem 0.92rem; color: #fff; cursor: pointer; font-weight: 600; white-space: nowrap; }
.btn-primary { background: #2563eb; }
.btn-muted { background: #64748b; }
</style>
