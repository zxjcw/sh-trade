import assert from 'node:assert/strict'
import { after, test } from 'node:test'
import { createServer } from 'vite'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'

// 复用项目的 Vue 编译器和路径别名，不启动 HTTP 服务。
const vite = await createServer({
  server: { middlewareMode: true, hmr: false, watch: null },
  appType: 'custom',
  optimizeDeps: { noDiscovery: true }
})
after(() => vite.close())

const { default: DeliveryActions } = await vite.ssrLoadModule('/src/views/trade/DeliveryActions.vue')
const { handleMockRequest } = await vite.ssrLoadModule('/src/mock/handlers.ts')
const { resetDb } = await vite.ssrLoadModule('/src/mock/db.ts')

function request(url, token, data, method = 'POST') {
  const result = handleMockRequest({ method, url, token, data, params: {} })
  if (result.code !== 0) throw new Error(result.message)
  return result.data
}

function paidOrder(itemId, deliveryMethod, sellerName) {
  resetDb()
  const login = username => request('/auth/login', null, { username, password: '123456' }).token
  const buyer = login('student')
  const seller = login(sellerName)
  const order = request('/orders', buyer, { itemId, deliveryMethod, pickupPointId: 1 })
  const path = `/orders/${order.id}`
  request(path + '/pay', buyer)
  return {
    buy: (action, data) => request(path + action, buyer, data),
    sell: (action, data) => request(path + action, seller, data),
    read: isBuyer => request(path, isBuyer ? buyer : seller, undefined, 'GET')
  }
}

async function checkActions(order, isBuyer, visible, hidden) {
  const app = createSSRApp(DeliveryActions, { order, isBuyer })
  app.use(ElementPlus)
  app.provide(ID_INJECTION_KEY, { prefix: 1, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
  const html = await renderToString(app)
  assert.ok(html.includes(visible), `缺少「${visible}」`)
  assert.ok(!html.includes(hidden), `多出「${hidden}」`)
}

test('面交由卖家约定、买家验货，最后由买家确认收货', async () => {
  const { buy, sell, read } = paidOrder(1, 'meetup', 'seller')
  await checkActions(read(false), false, '约定面交', '确认已面交')
  await checkActions(read(true), true, '等待卖家填写', '确认已面交')
  assert.throws(() => buy('/delivery/verify'), /等待卖家/)
  sell('/delivery/meetup', { time: '2026-12-18 14:30', place: '图书馆南门' })
  await checkActions(read(false), false, '修改面交安排', '确认已面交')
  await checkActions(read(true), true, '确认已面交', '修改面交安排')
  assert.throws(() => sell('/delivery/verify'), /无权/)
  assert.equal(buy('/delivery/verify').tradeStatus, 'pending_confirm')
  assert.equal(buy('/confirm').tradeStatus, 'completed')
})

test('自提完成入库后才允许取件，重复入库保留原码', async () => {
  const { buy, sell, read } = paidOrder(6, 'pickup', 'suli')
  await checkActions(read(false), false, '确认送达自提点', '确认已取件')
  await checkActions(read(true), true, '等待卖家送达', '确认已取件')
  assert.throws(() => buy('/delivery/outbound'), /尚未到达/)
  sell('/delivery/inbound')
  assert.equal(read(false).delivery.pickupCode, undefined)
  const code = read(true).delivery.pickupCode
  assert.match(code, /^\d{6}$/)
  sell('/delivery/inbound')
  assert.equal(read(true).delivery.pickupCode, code)
  await checkActions(read(false), false, '等待买家取件', '确认送达自提点')
  await checkActions(read(true), true, '确认已取件', '确认送达自提点')
  assert.equal(buy('/delivery/outbound').tradeStatus, 'pending_confirm')
  assert.equal(read(true).delivery.pickupCode, undefined)
  assert.equal(buy('/confirm').tradeStatus, 'completed')
})

test('售后处理中不能确认收货', () => {
  const { buy, sell, read } = paidOrder(1, 'pickup', 'seller')
  sell('/delivery/inbound')
  buy('/delivery/outbound')
  buy('/aftersale', { reason: '与描述不符' })
  assert.throws(() => buy('/confirm'), /不可确认/)
  assert.equal(read(true).tradeStatus, 'pending_confirm')
})
