<template>
  <div class="page">
    <div class="booking-head">
      <h2 class="page-title">抢号</h2>
      <el-button link type="primary" @click="router.push('/schedules')">← 返回号源列表</el-button>
    </div>

    <el-alert
      v-if="errorMessage"
      :title="errorMessage"
      type="warning"
      show-icon
      :closable="false"
      style="margin-bottom: 16px"
    />

    <el-card v-loading="loading" shadow="never" style="margin-bottom: 16px">
      <template #header>
        <div class="card-head">
          <span>号源信息</span>
          <el-tag v-if="stock" :type="stock.availableSlots > 0 ? 'success' : 'info'" size="small">
            实时余量：{{ stock.availableSlots }} / {{ stock.totalSlots }}
          </el-tag>
        </div>
      </template>

      <el-descriptions v-if="schedule" :column="3" border>
        <el-descriptions-item label="医生">{{ schedule.doctorName }}</el-descriptions-item>
        <el-descriptions-item label="科室">{{ schedule.departmentName }}</el-descriptions-item>
        <el-descriptions-item label="号别">{{ regTypeText(schedule.regType) }}</el-descriptions-item>
        <el-descriptions-item label="就诊日期">{{ schedule.workDate }}</el-descriptions-item>
        <el-descriptions-item label="时段">{{ periodText(schedule.period) }}</el-descriptions-item>
        <el-descriptions-item label="价格">
          <span class="price">￥{{ formatPrice(schedule.price) }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="状态">{{ statusText(schedule.status) }}</el-descriptions-item>
        <el-descriptions-item label="号源 ID">{{ schedule.scheduleId }}</el-descriptions-item>
        <el-descriptions-item label="放号时间">{{ schedule.openTime }}</el-descriptions-item>
      </el-descriptions>

      <div class="actions">
        <el-button
          type="primary"
          size="large"
          :loading="preparing || creating"
          :disabled="creating || !stock || stock.availableSlots <= 0 || !!order"
          @click="handleBook"
        >
          {{ preparing ? '校验前置条件中...' : creating ? '提交订单中...' : '立即抢号' }}
        </el-button>
        <el-button :loading="stockLoading" @click="loadStock">刷新余量</el-button>
        <span v-if="token" class="muted">已登录，可直接抢号</span>
        <span v-else class="muted">抢号前需要先登录，点击后会自动弹出登录框</span>
      </div>
    </el-card>

    <el-card v-if="order" shadow="never">
      <template #header>
        <div class="card-head">
          <span>抢号结果</span>
          <el-tag :type="statusTagType(order.status)" size="small">{{ statusText(order.status) }}</el-tag>
        </div>
      </template>

      <el-result
        v-if="order.status === 'PAID'"
        icon="success"
        title="支付成功"
        :sub-title="`就诊序号：${order.queueNo ?? '-'}`"
      />
      <el-result
        v-else-if="order.status === 'REFUNDED' || order.status === 'CANCELLED'"
        icon="info"
        :title="order.status === 'REFUNDED' ? '已退号' : '已取消'"
        sub-title="如为已支付退号，退款金额见我的预约"
      />
      <el-result v-else icon="success" title="抢号成功，请尽快支付" sub-title="超过支付截止时间订单会自动取消" />

      <el-descriptions :column="3" border style="margin-top: 8px">
        <el-descriptions-item label="订单号">{{ order.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ statusText(order.status) }}</el-descriptions-item>
        <el-descriptions-item label="金额">
          <span class="price">￥{{ formatPrice(order.amount) }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="就诊序号">{{ order.queueNo ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="支付截止">{{ order.expireTime || '-' }}</el-descriptions-item>
        <el-descriptions-item label="支付时间">{{ order.payTime || '-' }}</el-descriptions-item>
      </el-descriptions>

      <div class="actions">
        <el-button
          v-if="order.status === 'PENDING_PAY'"
          type="success"
          :loading="paying"
          @click="handlePay"
        >
          立即支付（模拟）
        </el-button>
        <el-button
          v-if="order.status === 'PENDING_PAY' || order.status === 'PAID'"
          type="danger"
          plain
          :loading="canceling"
          @click="handleCancel"
        >
          {{ order.status === 'PAID' ? '退号' : '取消订单' }}
        </el-button>
        <el-button type="primary" plain @click="router.push('/my')">查看我的预约</el-button>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  cancelRegistration,
  createRegistration,
  getSchedule,
  getStock,
  payRegistration,
  prepare
} from '../api'
import { requestLogin, token } from '../utils/auth'

const route = useRoute()
const router = useRouter()
const scheduleId = Number(route.params.scheduleId)

const loading = ref(false)
const stockLoading = ref(false)
const preparing = ref(false)
const creating = ref(false)
const paying = ref(false)
const canceling = ref(false)
const errorMessage = ref('')
const schedule = ref(null)
const stock = ref(null)
const order = ref(null)

let pollTimer = null

function periodText(period) {
  return period === 'AM' ? '上午' : period === 'PM' ? '下午' : period
}
function regTypeText(type) {
  return { NORMAL: '普通号', EXPERT: '专家号', SPECIAL: '特需号' }[type] || type
}
function statusText(status) {
  return (
    {
      PENDING_PAY: '待支付',
      PAID: '已预约',
      CANCELLED: '已取消',
      EXPIRED: '已过期',
      REFUNDED: '已退号',
      COMPLETED: '已完成',
      SUSPENDED: '停诊作废',
      NO_SHOW: '爽约',
      OPEN: '可预约',
      FULL: '已约满'
    }[status] || status
  )
}
function statusTagType(status) {
  return (
    {
      PENDING_PAY: 'warning',
      PAID: 'success',
      CANCELLED: 'info',
      EXPIRED: 'info',
      REFUNDED: 'info',
      COMPLETED: 'success',
      SUSPENDED: 'danger',
      NO_SHOW: 'danger'
    }[status] || 'info'
  )
}
function formatPrice(price) {
  return ((Number(price) || 0) / 100).toFixed(2)
}
function genIdempotentKey() {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return crypto.randomUUID()
  }
  return `idem-${Date.now()}-${Math.random().toString(16).slice(2, 12)}`
}

async function loadSchedule() {
  loading.value = true
  errorMessage.value = ''
  try {
    schedule.value = await getSchedule(scheduleId)
  } catch {
    errorMessage.value = '号源不存在或加载失败'
  } finally {
    loading.value = false
  }
}

async function loadStock() {
  stockLoading.value = true
  try {
    stock.value = await getStock(scheduleId)
  } catch {
    // 错误提示由全局拦截器处理，保留上一次余量
  } finally {
    stockLoading.value = false
  }
}

async function handleBook() {
  if (!token.value) {
    requestLogin()
    return
  }
  if (!stock.value || stock.value.availableSlots <= 0) {
    ElMessage.warning('当前号源已约满')
    return
  }
  preparing.value = true
  errorMessage.value = ''
  try {
    const prep = await prepare(scheduleId)
    preparing.value = false
    creating.value = true
    const created = await createRegistration({
      scheduleId,
      token: prep.token,
      idempotentKey: genIdempotentKey()
    })
    order.value = created
    ElMessage.success(`抢号成功，订单号 ${created.orderNo}`)
    await loadStock()
  } catch (e) {
    const msg = e?.message || ''
    if (msg) errorMessage.value = msg
  } finally {
    preparing.value = false
    creating.value = false
  }
}

async function handlePay() {
  if (!order.value) return
  paying.value = true
  try {
    const res = await payRegistration(order.value.orderNo)
    order.value = {
      ...order.value,
      status: res.status,
      queueNo: res.queueNo,
      payTime: res.payTime
    }
    ElMessage.success(`支付成功，就诊序号 ${res.queueNo}`)
  } catch {
    // 错误提示由拦截器处理
  } finally {
    paying.value = false
  }
}

async function handleCancel() {
  if (!order.value) return
  const isPaid = order.value.status === 'PAID'
  try {
    await ElMessageBox.confirm(isPaid ? '确认退号吗？' : '确认取消订单吗？', '提示', {
      type: 'warning',
      confirmButtonText: '确认',
      cancelButtonText: '再想想'
    })
  } catch {
    return
  }
  canceling.value = true
  try {
    const res = await cancelRegistration(order.value.orderNo, 'OTHER')
    order.value = { ...order.value, status: res.status }
    ElMessage.success(res.status === 'REFUNDED' ? `退号成功，退款 ￥${formatPrice(res.refundAmount)}` : '订单已取消')
    await loadStock()
  } catch {
    // 错误提示由拦截器处理
  } finally {
    canceling.value = false
  }
}

onMounted(() => {
  loadSchedule()
  loadStock()
  pollTimer = setInterval(loadStock, 3000)
})

onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer)
})
</script>

<style scoped>
.booking-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 16px;
}
</style>
