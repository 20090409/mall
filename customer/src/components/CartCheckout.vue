<template>
  <view v-if="!s.auth" class="mall-node mall-view login-empty commerce-login">
    <view class="mall-node mall-view empty-illustration">
      <image class="mall-node mall-image empty-icon" :src="uiIcon('lock')" mode="aspectFit" />
    </view>
    <view class="mall-node mall-view section-title">登录后查看购物车</view>
    <view class="mall-node mall-view muted">为孩子选好的校服，会保存在你的账号中</view>
    <button class="mall-node mall-button primary" @click="needAuth('cart')">登录 / 注册</button>
  </view>
  <view v-else class="mall-node mall-view cart-view commerce-ui">
    <scroll-view class="mall-node mall-scroll-view page-scroll" scroll-y>
      <view v-if="loading" class="mall-node mall-view empty">正在加载…</view>
      <view v-else-if="error" class="mall-node mall-view empty">
        <text class="mall-node mall-text">{{ error }}</text>
        <button class="mall-node mall-button outline" @click="load">重新加载</button>
      </view>
      <template v-else-if="s.route === 'cart'">
        <view v-for="group in groups" :key="group.id" class="mall-node mall-view cart-group">
          <view class="mall-node mall-view school-band">
            <text class="mall-node mall-text section-title grow">{{ group.name }}</text>
            <text v-if="groups.length > 1" class="mall-node mall-text muted">按校结算</text>
          </view>
          <view v-for="item in group.items" :key="item.id" class="mall-node mall-view cart-item">
            <button
              class="mall-node mall-button check-button"
              :class="{ checked: item.selected }"
              :disabled="s.busy || (!item.enabled && !item.selected)"
              :aria-label="(item.selected ? '取消选择' : '选择') + item.productName"
              @click="update(item, { selected: !item.selected })"
            >
              <view class="mall-node mall-view selection-mark">
                <image
                  v-if="item.selected"
                  class="mall-node mall-image selection-icon"
                  :src="uiIcon('selected')"
                  mode="aspectFit"
                />
              </view>
            </button>
            <image v-if="item.imageUrl" class="mall-node mall-image cart-photo" :src="imageURL(item.imageUrl)" mode="aspectFill" />
            <view class="mall-node mall-view cart-item-main">
              <view class="mall-node mall-view item-heading">
                <text class="mall-node mall-text product-name grow">{{ item.productName }}</text>
                <button class="mall-node mall-button delete-link" aria-label="删除" @click="deleteItem(item)">
                  <image class="mall-node mall-image delete-icon" :src="uiIcon('remove')" mode="aspectFit" />
                </button>
              </view>
              <text v-if="item.pairProductName" class="mall-node mall-text muted">搭配 {{ item.pairProductName }}</text>
              <view class="mall-node mall-view spec-line">
                <button class="mall-node mall-button spec-button" aria-label="修改规格" @click="openEdit(item)">
                  {{ item.size }}{{ item.pairSize ? ' / ' + item.pairSize : '' }} 码
                  <image class="mall-node mall-image menu-chevron" :src="uiIcon('down')" mode="aspectFit" />
                </button>
                <text class="mall-node mall-text muted" :class="{ danger: !item.enabled || item.stockStatus === '缺货' }">
                  {{ item.enabled ? item.stockStatus : '当前不可购买，请修改规格或删除' }}
                </text>
              </view>
              <view class="mall-node mall-view item-bottom">
                <text class="mall-node mall-text price">¥{{ money(item.lineTotal) }}</text>
                <view class="mall-node mall-view stepper compact">
                  <button
                    class="mall-node mall-button"
                    :disabled="item.quantity <= 1 || s.busy"
                    @click="update(item, { quantity: item.quantity - 1 })"
                  >
                    −
                  </button>
                  <text class="mall-node mall-text">{{ item.quantity }}</text>
                  <button
                    class="mall-node mall-button"
                    :disabled="item.quantity >= 99 || s.busy"
                    @click="update(item, { quantity: item.quantity + 1 })"
                  >
                    ＋
                  </button>
                </view>
              </view>
            </view>
          </view>
          <view class="mall-node mall-view group-checkout">
            <view class="mall-node mall-view">
              <text class="mall-node mall-text muted">已选 {{ selected(group).length }} 项</text>
              <view class="mall-node mall-view">
                合计
                <text class="mall-node mall-text price">¥{{ money(total(group)) }}</text>
              </view>
            </view>
            <button class="mall-node mall-button primary" :disabled="!selected(group).length || s.busy" @click="checkout(group)">
              结算本校
            </button>
          </view>
        </view>
        <view v-if="!items.length" class="mall-node mall-view empty cart-empty">
          <view class="mall-node mall-view empty-illustration">
            <image class="mall-node mall-image empty-icon" :src="uiIcon('cart')" mode="aspectFit" />
          </view>
          <view class="mall-node mall-view section-title">购物车还是空的</view>
          <text class="mall-node mall-text muted">先选择学校，找到合适的校服</text>
          <button class="mall-node mall-button primary" @click="tab('catalog')">去选校服</button>
        </view>
      </template>
      <view v-else class="mall-node mall-view page-pad checkout-page">
        <view class="mall-node mall-view address-block">
          <view v-if="!addresses.length" class="mall-node mall-view empty small-empty">
            <text class="mall-node mall-text">请先添加收货地址</text>
            <button class="mall-node mall-button outline" @click="navigate('addressEdit')">添加地址</button>
          </view>
          <picker
            class="mall-node mall-picker"
            v-else
            :range="addressLabels"
            :value="addressIndex"
            @change="addressIndex = Number($event.detail.value)"
          >
            <view class="mall-node mall-view address-card checkout-address">
              <image class="mall-node mall-image address-pin" :src="uiIcon('address')" mode="aspectFit" />
              <view class="mall-node mall-view section-title">{{ address?.recipient }} {{ address?.phone }}</view>
              <text class="mall-node mall-text">{{ address?.region }} {{ address?.detail }}</text>
              <text class="mall-node mall-text text-link">更换收货地址 ›</text>
            </view>
          </picker>
          <button class="mall-node mall-button link-button address-manage" @click="navigate('addresses')">管理收货地址</button>
        </view>
        <view class="mall-node mall-view form-field">
          <text class="mall-node mall-text field-label">交付方式</text>
          <view class="mall-node mall-view option-row">
            <button
              class="mall-node mall-button outline"
              :class="{ chosen: deliveryMethod === 'DELIVERY' }"
              @click="deliveryMethod = 'DELIVERY'"
            >
              配送
            </button>
            <button
              class="mall-node mall-button outline"
              :class="{ chosen: deliveryMethod === 'PICKUP' }"
              @click="deliveryMethod = 'PICKUP'"
            >
              自提
            </button>
          </view>
          <text class="mall-node mall-text muted">{{ s.settings.deliveryDescription || '交付安排请与商家确认' }}</text>
        </view>
        <view class="mall-node mall-view section-title school-band">{{ checkoutSchool }}</view>
        <view v-for="item in checkoutItems" :key="item.id" class="mall-node mall-view checkout-row">
          <image v-if="item.imageUrl" class="mall-node mall-image order-photo" :src="imageURL(item.imageUrl)" mode="aspectFill" />
          <view class="mall-node mall-view grow">
            <text class="mall-node mall-text">{{ item.productName }}</text>
            <text class="mall-node mall-text" v-if="item.pairProductName">+ {{ item.pairProductName }}</text>
            <view class="mall-node mall-view muted">
              {{ item.size }}{{ item.pairSize ? ' / ' + item.pairSize : '' }}码 × {{ item.quantity }}
            </view>
          </view>
          <text class="mall-node mall-text price">¥{{ money(item.lineTotal) }}</text>
        </view>
        <view class="mall-node mall-view form-field">
          <text class="mall-node mall-text field-label">订单备注</text>
          <textarea class="mall-node mall-textarea" v-model="remark" maxlength="300" placeholder="如有需要，请在此留言" />
        </view>
        <view class="mall-node mall-view payment-note">
          未付款时商品保留在购物车，付款成功后移除。当前为{{ s.settings.paymentMode === 'MOCK' ? '本地模拟支付，不会真实扣款' : '微信支付'

          }}，提交后以服务端确认金额为准。
        </view>
      </view>
    </scroll-view>
    <view v-if="s.route === 'checkout' && !loading && !error" class="mall-node mall-view purchase-bar">
      <view class="mall-node mall-view grow">
        <text class="mall-node mall-text muted">商品合计</text>
        <view class="mall-node mall-view price">¥{{ money(checkoutTotal) }}</view>
      </view>
      <button class="mall-node mall-button primary" :disabled="!address || !checkoutItems.length || s.busy" @click="submit">
        {{ s.busy ? '正在提交…' : '提交订单' }}
      </button>
    </view>
    <view v-if="editing" class="mall-node mall-view sheet-mask" @click="editing = null">
      <view class="mall-node mall-view sheet" @click.stop>
        <view class="mall-node mall-view sheet-title">
          <text class="mall-node mall-text section-title">修改尺码</text>
          <button class="mall-node mall-button link-button" @click="editing = null">关闭</button>
        </view>
        <scroll-view class="mall-node mall-scroll-view sheet-scroll" scroll-y>
          <view class="mall-node mall-view sheet-item">
            <image
              v-if="editing.imageUrl"
              class="mall-node mall-image order-photo"
              :src="imageURL(editing.imageUrl)"
              mode="aspectFill"
            />
            <view class="mall-node mall-view grow">
              <view class="mall-node mall-view section-title">{{ editProduct?.name }}</view>
              <text class="mall-node mall-text muted">{{ editing.schoolName }}</text>
            </view>
          </view>
          <text class="mall-node mall-text field-label">{{ editPair ? '上装尺码' : '选择尺码' }}</text>
          <view class="mall-node mall-view size-options">
            <button
              v-for="sku in editProduct?.skus"
              :key="sku.id"
              class="mall-node mall-button size-option"
              :class="{ chosen: editSku === sku.id }"
              :disabled="!sku.enabled || sku.stockStatus === '缺货'"
              @click="editSku = sku.id"
            >
              {{ sku.size }}
              <text class="mall-node mall-text size-stock">¥{{ money(sku.price) }} · {{ sku.stockStatus }}</text>
            </button>
          </view>
          <template v-if="editPair">
            <text class="mall-node mall-text field-label spacer">{{ editPair.name }}</text>
            <view class="mall-node mall-view size-options">
              <button
                v-for="sku in editPair.skus"
                :key="sku.id"
                class="mall-node mall-button size-option"
                :class="{ chosen: editPairSku === sku.id }"
                :disabled="!sku.enabled || sku.stockStatus === '缺货'"
                @click="editPairSku = sku.id"
              >
                {{ sku.size }}
                <text class="mall-node mall-text size-stock">¥{{ money(sku.price) }} · {{ sku.stockStatus }}</text>
              </button>
            </view>
          </template>
        </scroll-view>
        <button
          class="mall-node mall-button primary full"
          :disabled="!editSku || editPair && !editPairSku || s.busy"
          @click="saveEdit"
        >
          保存规格
        </button>
      </view>
    </view>
  </view>
</template>
<script>
export default { options: { virtualHost: true, styleIsolation: 'apply-shared' } }
</script>
<script setup>
import { uiIcon } from '../ui'
import { ref, computed, onMounted, watch } from 'vue'
import { get, put, post, remove, imageURL } from '../api'
import { s, navigate, tab, needAuth, action, confirm, money, refreshCount, uid } from '../store'
const items = ref([]), addresses = ref([]), loading = ref(false), error = ref('')
const viewArgs = s.args
const addressIndex = ref(0), remark = ref(viewArgs.remark || ''), deliveryMethod = ref(viewArgs.deliveryMethod || 'DELIVERY')
const idempotencyKey = viewArgs.idempotencyKey || (viewArgs.idempotencyKey = uid())
watch([remark, deliveryMethod], ([remark, deliveryMethod]) => Object.assign(viewArgs, { remark, deliveryMethod }), { flush: 'sync' })
watch(addressIndex, index => { if (addresses.value[index]) viewArgs.addressId = addresses.value[index].id }, { flush: 'sync' })
const editing = ref(null), editProduct = ref(null), editPair = ref(null), editSku = ref(''), editPairSku = ref('')
const groups = computed(() => {
  const map = new Map(); for (const item of items.value) { if (!map.has(item.schoolId)) map.set(item.schoolId, { id: item.schoolId, name: item.schoolName, items: [] }); map.get(item.schoolId).items.push(item) } return [...map.values()]
})
const selected = group => group.items.filter(x => x.selected && x.enabled && x.stockStatus !== '缺货')
const total = group => selected(group).reduce((sum, x) => sum + Number(x.lineTotal), 0)
const checkoutItems = computed(() => items.value.filter(x => (s.args.cartItemIds || []).includes(x.id)))
const checkoutSchool = computed(() => checkoutItems.value[0]?.schoolName || '')
const checkoutTotal = computed(() => checkoutItems.value.reduce((sum, x) => sum + Number(x.lineTotal), 0))
const address = computed(() => addresses.value[addressIndex.value])
const addressLabels = computed(() => addresses.value.map(a => a.recipient + ' ' + a.phone + ' · ' + a.region + a.detail))
async function load() {
  if (!s.auth) return
  loading.value = true; error.value = ''
  try {
    items.value = await get('/user/cart')
    if (s.route === 'checkout') {
      addresses.value = await get('/user/addresses')
      let index = addresses.value.findIndex(x => x.id === viewArgs.addressId)
      if (index < 0) index = addresses.value.findIndex(x => x.isDefault)
      addressIndex.value = index >= 0 ? index : 0
    }
    s.cartCount = items.value.reduce((sum, x) => sum + x.quantity, 0)
  } catch (e) { error.value = e.message } finally { loading.value = false }
}
async function update(item, data) { const result = await action(() => put('/user/cart/' + item.id, data)); if (result) await load() }
async function deleteItem(item) { if (!await confirm('从购物车中删除“' + item.productName + '”？', '删除')) return; await action(async () => { await remove('/user/cart/' + item.id); await load() }, '已删除') }
function checkout(group) { navigate('checkout', { cartItemIds: selected(group).map(x => x.id) }) }
async function submit() {
  if (s.busy) return
  s.busy = true; s.notice = ''
  try {
    const result = await post('/user/orders', { cartItemIds: checkoutItems.value.map(x => x.id), addressId: address.value.id, remark: remark.value, deliveryMethod: deliveryMethod.value, idempotencyKey })
    await refreshCount()
    // Confirmation has become a pending order. Back returns to the cart,
    // without reopening the form and accidentally submitting it again.
    navigate('cart', {}, true)
    navigate('orderDetail', { id: result.id })
  } catch (e) {
    s.notice = e.message
    if (e.message && e.message.includes('未支付的订单')) {
      uni.showModal({ title: '温馨提示', content: e.message, showCancel: false, confirmText: '知道了' })
    } else {
      uni.showToast({ title: e.message, icon: 'none', duration: 3000 })
    }
  } finally {
    s.busy = false
  }
}
async function openEdit(item) {
  await action(async () => {
    const p = await get('/public/products/' + item.productId, { schoolId: item.schoolId })
    let pair = null
    if (item.pairSkuId) {
      const all = await get('/public/products', { schoolId: item.schoolId })
      pair = all.find(x => x.skus.some(sku => sku.id === item.pairSkuId))
      if (!pair) throw new Error('套装下装已不可售，请删除后重新选购')
    }
    editProduct.value = p; editPair.value = pair; editSku.value = item.skuId; editPairSku.value = item.pairSkuId || ''; editing.value = item
  })
}
async function saveEdit() {
  if (!editProduct.value.skus.some(x => x.id === editSku.value && x.enabled && x.stockStatus !== '缺货') || editPair.value && !editPair.value.skus.some(x => x.id === editPairSku.value && x.enabled && x.stockStatus !== '缺货')) { s.notice = '请选择可售尺码'; return }
  const result = await action(() => put('/user/cart/' + editing.value.id, { skuId: editSku.value, ...(editPair.value ? { pairSkuId: editPairSku.value } : {}) }), '规格已保存')
  if (result) { editing.value = null; await load() }
}
onMounted(load)
</script>
