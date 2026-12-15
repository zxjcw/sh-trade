<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { tradeApi } from '@/api/trade'
import type { Order } from '@/types'
import { formatTime } from '@/utils/format'

const props = defineProps<{ order: Order; isBuyer: boolean }>()
const emit = defineEmits<{ refresh: [] }>()
const busy = ref(false)
const editing = ref(false)
const form = reactive({ time: '', place: '' })

const isMeetup = computed(() => props.order.deliveryMethod === 'meetup')
const arranged = computed(() => Boolean(props.order.delivery?.agreeTime && props.order.delivery.meetupPlace))
const arrived = computed(() => Boolean(props.order.delivery?.inboundTime))

function openAppointment() {
  const delivery = props.order.delivery
  form.time = delivery?.agreeTime ? formatTime(delivery.agreeTime) : ''
  form.place = delivery?.meetupPlace ?? ''
  editing.value = true
}

async function saveAppointment() {
  if (busy.value) return
  if (!form.time || !form.place.trim()) {
    ElMessage.warning('请填写面交时间和地点')
    return
  }
  busy.value = true
  try {
    await tradeApi.meetup(props.order.id, { time: form.time, place: form.place.trim() })
    editing.value = false
    ElMessage.success('已通知买家面交时间和地点')
    emit('refresh')
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    busy.value = false
  }
}

const actions = {
  verify: { label: '确认已面交', message: '请在见面验货后操作。确认后将开始自动收货倒计时。' },
  inbound: { label: '确认送达自提点', message: '物品已交给自提点保管？确认后买家将收到取件码。' },
  outbound: { label: '确认已取件', message: '请在实际拿到物品后操作。确认后将开始自动收货倒计时。' }
}

async function confirmAction(action: keyof typeof actions) {
  if (busy.value) return
  const { label, message } = actions[action]
  busy.value = true
  try {
    await ElMessageBox.confirm(message, label, { confirmButtonText: label, cancelButtonText: '取消' })
    await tradeApi[action](props.order.id)
    ElMessage.success(action === 'inbound' ? '已通知买家取件' : '交付已记录，请检查物品后确认收货')
    emit('refresh')
  } catch (error) {
    if (error instanceof Error) {
      ElMessage.error(error.message)
      emit('refresh')
    }
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="delivery-actions">
    <template v-if="isMeetup">
      <template v-if="!isBuyer">
        <p>{{ arranged ? '面交后请买家在订单页确认交付。' : '请先和买家商量好面交时间和地点。' }}</p>
        <el-button type="primary" @click="openAppointment">{{ arranged ? '修改面交安排' : '约定面交' }}</el-button>
      </template>
      <template v-else-if="arranged">
        <p>请到约定地点验货，拿到物品后再确认。</p>
        <el-button type="primary" :loading="busy" @click="confirmAction('verify')">确认已面交</el-button>
      </template>
      <p v-else>等待卖家填写面交时间和地点。</p>
    </template>
    <template v-else-if="!isBuyer">
      <p v-if="arrived">物品已入库，等待买家取件。</p>
      <template v-else>
        <p>请把物品送至「{{ order.pickupPointName }}」，交给工作人员后再确认。</p>
        <el-button type="primary" :loading="busy" @click="confirmAction('inbound')">确认送达自提点</el-button>
      </template>
    </template>
    <template v-else-if="arrived">
      <p>请到「{{ order.pickupPointName }}」出示取件码，取到物品后再确认。</p>
      <el-button type="primary" :loading="busy" @click="confirmAction('outbound')">确认已取件</el-button>
    </template>
    <p v-else>等待卖家送达自提点，入库后这里会显示取件码。</p>
    <el-button link :disabled="busy" @click="emit('refresh')">刷新进度</el-button>
  </div>

  <el-dialog v-model="editing" title="面交安排" width="min(420px, 92vw)" append-to-body>
    <el-form label-position="top" @submit.prevent="saveAppointment">
      <el-form-item label="约定时间" required>
        <el-date-picker
          v-model="form.time"
          type="datetime"
          placeholder="选择日期和时间"
          format="YYYY-MM-DD HH:mm"
          value-format="YYYY-MM-DD HH:mm"
          style="width: 100%"
        />
      </el-form-item>
      <el-form-item label="面交地点" required>
        <el-input v-model="form.place" maxlength="128" placeholder="例如，图书馆南门" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="editing = false">取消</el-button>
      <el-button type="primary" :loading="busy" @click="saveAppointment">保存并通知买家</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.delivery-actions p {
  color: var(--sgj-muted);
  line-height: 1.6;
  margin: 12px 0;
  font-size: 13px;
}
</style>
