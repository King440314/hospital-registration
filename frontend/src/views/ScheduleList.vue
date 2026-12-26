<template>
  <div class="page">
    <h2 class="page-title">号源列表</h2>

    <el-card class="filter-card" shadow="never">
      <el-form :inline="true" :model="filters" class="filter-form">
        <el-form-item label="科室">
          <el-select v-model="filters.departmentId" clearable placeholder="全部科室" style="width: 140px">
            <el-option v-for="d in departments" :key="d.departmentId" :label="d.name" :value="d.departmentId" />
          </el-select>
        </el-form-item>
        <el-form-item label="就诊日期">
          <el-date-picker
            v-model="filters.workDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="全部日期"
            style="width: 150px"
          />
        </el-form-item>
        <el-form-item label="号别">
          <el-select v-model="filters.regType" clearable placeholder="全部号别" style="width: 130px">
            <el-option label="普通号" value="NORMAL" />
            <el-option label="专家号" value="EXPERT" />
            <el-option label="特需号" value="SPECIAL" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-checkbox v-model="filters.onlyAvailable">仅看有号</el-checkbox>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="loading" @click="search">查询</el-button>
          <el-button @click="reset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never">
      <el-table v-loading="loading" :data="schedules" stripe empty-text="暂无可预约号源">
        <el-table-column prop="doctorName" label="医生" min-width="90" />
        <el-table-column prop="departmentName" label="科室" min-width="90" />
        <el-table-column prop="workDate" label="就诊日期" min-width="110" />
        <el-table-column label="时段" width="80">
          <template #default="{ row }">{{ periodText(row.period) }}</template>
        </el-table-column>
        <el-table-column label="号别" width="90">
          <template #default="{ row }">{{ regTypeText(row.regType) }}</template>
        </el-table-column>
        <el-table-column label="价格" width="100">
          <template #default="{ row }">
            <span class="price">￥{{ formatPrice(row.price) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="余量" width="110">
          <template #default="{ row }">
            <el-tag :type="row.availableSlots > 0 ? 'success' : 'info'" size="small">
              {{ row.availableSlots }} / {{ row.totalSlots }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="row.status === 'OPEN' ? 'success' : 'info'" size="small">
              {{ statusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" size="small" @click="goBooking(row)">抢号</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="filters.pageNum"
          v-model:page-size="filters.pageSize"
          background
          layout="total, prev, pager, next, sizes"
          :page-sizes="[10, 20, 50]"
          :total="total"
          @current-change="loadSchedules"
          @size-change="onSizeChange"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getDepartments, getSchedules } from '../api'

const router = useRouter()
const departments = ref([])
const schedules = ref([])
const total = ref(0)
const loading = ref(false)

const filters = reactive({
  departmentId: null,
  workDate: '',
  regType: '',
  onlyAvailable: true,
  pageNum: 1,
  pageSize: 10
})

function periodText(period) {
  return period === 'AM' ? '上午' : period === 'PM' ? '下午' : period
}
function regTypeText(type) {
  return { NORMAL: '普通号', EXPERT: '专家号', SPECIAL: '特需号' }[type] || type
}
function statusText(status) {
  return { OPEN: '可预约', FULL: '已约满', CLOSED: '已截止', SUSPENDED: '停诊', DRAFT: '待放号' }[status] || status
}
function formatPrice(price) {
  return ((Number(price) || 0) / 100).toFixed(2)
}

async function loadDepartments() {
  try {
    departments.value = await getDepartments()
  } catch {
    departments.value = []
  }
}

async function loadSchedules() {
  loading.value = true
  try {
    const params = {
      pageNum: filters.pageNum,
      pageSize: filters.pageSize,
      onlyAvailable: filters.onlyAvailable
    }
    if (filters.departmentId) params.departmentId = filters.departmentId
    if (filters.workDate) params.workDate = filters.workDate
    if (filters.regType) params.regType = filters.regType
    const data = await getSchedules(params)
    schedules.value = data.list || []
    total.value = data.total || 0
  } catch {
    schedules.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function search() {
  filters.pageNum = 1
  loadSchedules()
}
function reset() {
  filters.departmentId = null
  filters.workDate = ''
  filters.regType = ''
  filters.onlyAvailable = true
  filters.pageNum = 1
  filters.pageSize = 10
  loadSchedules()
}
function onSizeChange() {
  filters.pageNum = 1
  loadSchedules()
}
function goBooking(row) {
  router.push(`/booking/${row.scheduleId}`)
}

onMounted(() => {
  loadDepartments()
  loadSchedules()
})
</script>

<style scoped>
.filter-form {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
}
.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
