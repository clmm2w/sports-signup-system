<script setup>
defineProps({
  events: {
    type: Array,
    default: () => [],
  },
})
</script>

<template>
  <section class="organizer-module glass-card">
    <div class="module-head">
      <div>
        <h3>通知公告</h3>
        <p>向报名单位和参赛人员发布赛事通知、补充说明和赛前提醒。</p>
      </div>
      <button type="button" class="module-action">新建通知</button>
    </div>

    <div class="notice-list">
      <article class="notice-card" v-for="event in events.slice(0, 3)" :key="`notice-${event.id}`">
        <div>
          <strong>{{ event.name }}</strong>
          <p>报名截止前提醒参赛单位补齐资料并关注赛程变化。</p>
        </div>
        <span>立即发布</span>
      </article>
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

.notice-list {
  display: grid;
  gap: 0.8rem;
}

.notice-card {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.9rem 1rem;
  border-radius: 14px;
  border: 1px solid rgba(148, 163, 184, 0.16);
  background: #f8fafc;
}

.notice-card p {
  margin: 0.35rem 0 0;
  color: #64748b;
}

@media (max-width: 980px) {
  .module-head,
  .notice-card {
    flex-direction: column;
  }
}
</style>