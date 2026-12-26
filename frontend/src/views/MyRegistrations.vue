<template>
  <div class="page">
    <div class="my-head">
      <h2 class="page-title">我的预约</h2>
      <el-button v-if="token" :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-card v-if="!token" shadow="never">
      <el-empty description="登录后查看我的挂号单">
        <el-button type="primary" @click="requestLogin">立即登录</el-button>
      </el-empty>
    </el-card>

    <template v-else>
      <el-card class="filter-card" shadow="never">
        <el-form :inline="true">
          <el-form-item label="状态">
            <el-select v-model="status" clearable placeholder="全部状态" style="width: 150px" @change="search">
              <el-option label="待支付" value="PENDING_PAY" />
              <el-option label="已预约" value="PAID" />
              <el-option label="已完成" value="COMPLETED" />
              <el-option label="已取消" value="CANCELLED" />
              <el-option label="已过期" value="EXPIRED" />
              <el-option label="已退号" value="REFUNDED" />
              <el-option label="爽约" value="NO_SHOW" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="loading" @click="search">查询</el-button>
          </el-form-item>
        </el-form>
      </el-card>

      <el-card shadow="never">
        <el-table v-loading="loading" :data="rows" stripe empty-text="暂无挂号单">
          <el-table-column prop="orderNo" label="订单号" min-width="180" />
          <el-table-column prop="doctorName" label="医生" min-width="80" />
          <el-table-column prop="departmentName" label="科室" min-width="80" />
          <el-table-column prop="workDate" label="就诊日期" min-width="105" />
          <el-table-column label="时段" width="70">
            <template #default="{ row }">{{ periodText(row.period) }}</template>
          </el-table-column>
          <el-table-column label="号别" width="80">
            <template #default="{ row }">{{ regTypeText(row.regType) }}</template>
          </el-table-column>
          <el-table-column label="金额" width="95">
            <template #default="{ row }">
              <span class="price">￥{{ formatPrice(row.amount) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="就诊序号" width="85">
            <template #default="{ row }">{{ row.queueNo ?? '-' }}</template>
          </el-table-column>
          <el-table-column label="支付截止" min-width="165">
            <template #default="{ row }">{{ row.expireTime || '-' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="150" fixed="right">
            <template #default="{ row }">
              <template v-if="row.status === 'PENDING_PAY'">
                <el-button type="success" link :loading="payingNo === row.orderNo" @click="handlePay(row)">
                  支付
                </el-button>
                <el-button type="danger" link :loading="cancelingNo === row.orderNo" @click="handleCancel(row)">
                  取消
                </el-button>
              </template>
              <el-button
                v-else-if="row.status === 'PAID'"
                type="danger"
                link
                :loading="cancelingNo === row.orderNo"
                @click="handleCancel(row)"
              >
                退号
              </el-button>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
        </el-table>

        <div class="pagination-wrap">
          <el-pagination
            v-model:current-page="pageNum"
            v-model:page-size="pageSize"
            background
            layout="total, prev, pager, next"
            :total="total"
            @current-change="load"
          />
        </div>
      </el-card>
    </template>
  </div>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cancelRegistration, getRegistrations, payRegistration } from '../api'
import { requestLogin, token } from '../utils/auth'

const rows = ref([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)
const status = ref('')
const loading = ref(false)
const payingNo = ref('')
const cancelingNo = ref('')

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
      NO_SHOW: '爽约'
    }[status] || status
  )
}
function statusTagType(status) {
  return (
    {
      PENDING_PAY: 'warning',
      PAID: 'success',
      COMPLETED: 'success',
      CANCELLED: 'info',
      EXPIRED: 'info',
      REFUNDED: 'info',
      SUSPENDED: 'danger',
      NO_SHOW: 'danger'
    }[status] || 'info'
  )
}
function formatPrice(price) {
  return ((Number(price) || 0) / 100).toFixed(2)
}

async function load() {
  if (!token.value) {
    rows.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const params = { pageNum: pageNum.value, pageSize: pageSize.value }
    if (status.value) params.status = status.value
    const data = await getRegistrations(params)
    rows.value = data.list || []
    total.value = data.total || 0
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function search() {
  pageNum.value = 1
  load()
}

async function handlePay(row) {
  payingNo.value = row.orderNo
  try {
    const res = await payRegistration(row.orderNo)
    ElMessage.success(`支付成功，就诊序号 ${res.queueNo}`)
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    payingNo.value = ''
  }
}

async function handleCancel(row) {
  const isPaid = row.status === 'PAID'
  try {
    await ElMessageBox.confirm(isPaid ? '确认退号吗？' : '确认取消这笔待支付订单吗？', '提示', {
      type: 'warning',
      confirmButtonText: '确认',
      cancelButtonText: '再想想'
    })
  } catch {
    return
  }
  cancelingNo.value = row.orderNo
  try {
    const res = await cancelRegistration(row.orderNo, 'OTHER')
    ElMessage.success(
      res.status === 'REFUNDED' ? `退号成功，退款 ￥${formatPrice(res.refundAmount)}` : '订单已取消'
    )
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    cancelingNo.value = ''
  }
}

watch(token, (val) => {
  if (val) {
    pageNum.value = 1
    load()
  } else {
    rows.value = []
    total.value = 0
  }
})

onMounted(load)
</script>

<style scoped>
.my-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}
.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
