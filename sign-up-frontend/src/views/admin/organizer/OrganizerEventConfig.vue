<script setup>
defineProps({
  groups: {
    type: Array,
    default: () => [],
  },
  levels: {
    type: Array,
    default: () => [],
  },
})
</script>

<template>
  <section class="organizer-module glass-card">
    <div class="module-head">
      <div>
        <h3>赛事配置</h3>
        <p>复用管理端的组别管理与级别管理能力，仅保留赛事规则相关配置。</p>
      </div>
      <button type="button" class="module-action">保存配置</button>
    </div>

    <div class="module-toolbar">
      <span class="toolbar-chip active">组别管理</span>
      <span class="toolbar-chip">级别管理</span>
      <span class="toolbar-chip">规则说明</span>
    </div>

    <div class="module-table">
      <div class="module-table-row module-table-head">
        <span>配置项</span>
        <span>示例内容</span>
        <span>来源</span>
        <span>操作</span>
      </div>
      <div class="module-table-row">
        <span>组别管理</span>
        <span>{{ groups[0]?.groupName || '小学组 / 初中组 / 公开组' }}</span>
        <span>复用管理端</span>
        <span>进入</span>
      </div>
      <div class="module-table-row">
        <span>级别管理</span>
        <span>{{ levels[0]?.levelName || '男35kg / 女43kg / 段位组' }}</span>
        <span>复用管理端</span>
        <span>进入</span>
      </div>
      <div class="module-table-row">
        <span>规则说明</span>
        <span>赛事范围、报名限制与补充说明</span>
        <span>主办方自定义</span>
        <span>编辑</span>
      </div>
    </div>
  </section>
</template>

<style scoped>
.organizer-module {
  padding: 1.2rem;
  display: grid;
  gap: 1rem;
  background: #fff;
  border: 1px solid rgba(148, 163, 184, 0.2);
  border-radius: 18px;
  box-shadow: 0 10px 24px rgba(15, 23, 42, 0.05);
}

.module-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
}

.module-head h3 {
  margin: 0;
  font-size: 1.08rem;
}

.module-head p {
  margin: 0.4rem 0 0;
  color: #64748b;
}

.module-action {
  border: 1px solid rgba(37, 99, 235, 0.18);
  background: #eff6ff;
  color: #1d4ed8;
  border-radius: 12px;
  padding: 0.7rem 1rem;
  cursor: pointer;
  white-space: nowrap;
}

.module-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 0.6rem;
}

.toolbar-chip {
  padding: 0.45rem 0.8rem;
  border-radius: 999px;
  background: #f8fafc;
  color: #475569;
  font-size: 0.88rem;
}

.toolbar-chip.active {
  background: #dbeafe;
  color: #1d4ed8;
}

.module-table {
  border: 1px solid rgba(148, 163, 184, 0.18);
  border-radius: 14px;
  overflow: hidden;
}

.module-table-row {
  display: grid;
  grid-template-columns: 2fr 1fr 1fr 0.7fr;
  gap: 0.8rem;
  padding: 0.85rem 1rem;
  border-bottom: 1px solid rgba(148, 163, 184, 0.14);
  font-size: 0.92rem;
}

.module-table-head {
  background: #f8fafc;
  font-weight: 600;
  color: #334155;
}
</style>