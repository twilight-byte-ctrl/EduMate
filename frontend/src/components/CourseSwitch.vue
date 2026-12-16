<template>
  <div v-if="courses.length" class="course-switch">
    <span class="course-switch__label">课程</span>
    <el-select
      v-if="multi"
      :model-value="courseId"
      size="default"
      class="course-switch__select"
      :teleported="true"
      @update:model-value="onChange"
    >
      <el-option
        v-for="item in courses"
        :key="item.courseId"
        :value="item.courseId"
        :label="item.courseName"
      >
        <span>{{ item.courseName }}</span>
        <span class="course-switch__meta">{{ item.className }}</span>
        <el-tag v-if="item.primary" size="small" type="success" effect="plain" class="course-switch__tag">
          主修
        </el-tag>
      </el-option>
    </el-select>
    <span v-else class="course-switch__single">{{ courses[0].courseName }}</span>
  </div>
</template>

<script setup>
import { useCourse } from '@/composables/useCourse'

/**
 * 学生端课程切换器：只在选修了多门课程时出现。
 * 切换后写入 localStorage，页面通过 watch(courseId) 重新加载数据。
 */
const { courses, courseId, multi, switchCourse } = useCourse()

function onChange(value) {
  switchCourse(value)
}
</script>

<style scoped>
.course-switch {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
.course-switch__label {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.course-switch__select {
  width: 192px;
}
.course-switch__single {
  font-size: 13px;
  color: var(--el-text-color-primary);
  font-weight: 600;
}
.course-switch__meta {
  margin-left: 8px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.course-switch__tag {
  margin-left: 6px;
}
@media (max-width: 680px) {
  .course-switch__label { display: none; }
  .course-switch__select { width: clamp(112px, 36vw, 185px); }
  .course-switch__single { max-width: 32vw; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
}
</style>
