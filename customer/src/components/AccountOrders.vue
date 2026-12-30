<template>
  <scroll-view class="mall-node mall-scroll-view page-scroll account-ui" scroll-y>
    <view v-if="s.route === 'mine'" class="mall-node mall-view mine-page">
      <button class="mall-node mall-button profile-block" @click="openProfile">
        <view class="mall-node mall-view avatar">
          <image
            v-if="s.auth?.user?.avatar"
            class="mall-node mall-image avatar-photo"
            :src="imageURL(s.auth.user.avatar)"
            mode="aspectFill"
          />
          <text v-else-if="s.auth" class="mall-node mall-text">
            {{ s.auth?.user?.name?.slice(0, 1) || s.auth?.user?.nickname?.slice(0, 1) || '家长' }}
          </text>
          <image v-else class="mall-node mall-image profile-icon" :src="uiIcon('user')" mode="aspectFit" />
        </view>
        <view class="mall-node mall-view profile-copy">
          <view class="mall-node mall-view section-title">
            {{ s.auth?.user?.name || s.auth?.user?.nickname || s.auth?.user?.username || '欢迎，家长朋友' }}
          </view>
          <text class="mall-node mall-text muted">{{ s.auth ? '编辑资料' : '登录后保存购物车与订单' }}</text>
        </view>
        <image v-if="s.auth" class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
      </button>
      <button v-if="!s.auth" class="mall-node mall-button primary full account-login" @click="needAuth('mine')">登录 / 注册</button>
      <view class="mall-node mall-view menu-group account-orders-card">
        <button class="mall-node mall-button account-menu-row order-menu-title" @click="openProtected('orders')">
          <text class="mall-node mall-text section-title">我的订单</text>
          <view class="mall-node mall-view menu-trailing">
            <text class="mall-node mall-text muted">全部订单</text>
            <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
          </view>
        </button>
        <view class="mall-node mall-view order-shortcuts">
          <button
            class="mall-node mall-button"
            v-for="status in ['UNPAID','PAID','SHIPPED','COMPLETED']"
            :key="status"
            @click="openProtected('orders', { status })"
          >
            <image
              class="mall-node mall-image shortcut-icon"
              :src="uiIcon(status === 'UNPAID' ? 'receipt' : status === 'PAID' ? 'bag' : status === 'SHIPPED' ? 'truck' : 'complete')"
              mode="aspectFit"
            />
            <text class="mall-node mall-text">{{ statusName(status) }}</text>
          </button>
        </view>
      </view>

      <view class="mall-node mall-view menu-group account-services">
        <button class="mall-node mall-button account-menu-row" @click="openProtected('aftersales')">
          <view class="mall-node mall-view menu-leading">
            <image class="mall-node mall-image menu-icon" :src="uiIcon('exchange')" mode="aspectFit" />
            <text class="mall-node mall-text">退款 / 换码</text>
          </view>
          <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
        </button>
        <button class="mall-node mall-button account-menu-row" @click="openProtected('addresses')">
          <view class="mall-node mall-view menu-leading">
            <image class="mall-node mall-image menu-icon" :src="uiIcon('address')" mode="aspectFit" />
            <text class="mall-node mall-text">收货地址</text>
          </view>
          <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
        </button>
        <button class="mall-node mall-button account-menu-row" @click="navigate('help')">
          <view class="mall-node mall-view menu-leading">
            <image class="mall-node mall-image menu-icon" :src="uiIcon('help')" mode="aspectFit" />
            <text class="mall-node mall-text">购物帮助</text>
          </view>
          <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
        </button>
        <button v-if="s.settings.contactPhone" class="mall-node mall-button account-menu-row" @click="callMerchant">
          <view class="mall-node mall-view menu-leading">
            <image class="mall-node mall-image menu-icon" :src="uiIcon('phone')" mode="aspectFit" />
            联系商家
          </view>
          <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
        </button>
      </view>
      <view class="mall-node mall-view payment-note account-mode-note">
        {{ s.settings.paymentMode === 'MOCK' ? '本地模拟支付模式，不会真实扣款' : '支付以订单页面为准' }}
      </view>
      <button v-if="s.auth" class="mall-node mall-button outline full spacer account-signout" @click="signOut">退出登录</button>
    </view>
    <view v-else-if="s.route === 'help'" class="mall-node mall-view page-pad help-page account-help-card">
      <view class="mall-node mall-view help-row">
        <image class="mall-node mall-image menu-icon" :src="uiIcon('ruler')" mode="aspectFit" />
        <view class="mall-node mall-view grow">
          <view class="mall-node mall-view section-title">尺码指南</view>
          <text class="mall-node mall-text">
            脱鞋站直，测量头顶到地面的距离。可对照合身校服，从肩部量到衣服下摆，从裤腰量到裤脚。
          </text>
          <view class="mall-node mall-view size-table">
            <text class="mall-node mall-text">小码　150 及以下</text>
            <text class="mall-node mall-text">大码　155 及以上</text>
          </view>
          <text class="mall-node mall-text">套装的上衣和裤子可分别选码，具体售价以商品尺码为准。缺货规格无法购买。</text>
        </view>
      </view>
      <view class="mall-node mall-view help-row">
        <image class="mall-node mall-image menu-icon" :src="uiIcon('cart')" mode="aspectFit" />
        <view class="mall-node mall-view grow">
          <view class="mall-node mall-view section-title">怎样购买校服？</view>
          <text class="mall-node mall-text">
            选择学校，确认款式、尺码和数量后加入购物车。不同学校的校服需分别结算，付款后可在“我的订单”查看进度。
          </text>
        </view>
      </view>
      <view class="mall-node mall-view help-row">
        <image class="mall-node mall-image menu-icon" :src="uiIcon('truck')" mode="aspectFit" />
        <view class="mall-node mall-view grow">
          <view class="mall-node mall-view section-title">配送与自提</view>
          <text class="mall-node mall-text">{{ s.settings.deliveryDescription || '交付时间与方式请咨询商家。' }}</text>
        </view>
      </view>
      <view class="mall-node mall-view help-row">
        <image class="mall-node mall-image menu-icon" :src="uiIcon('help')" mode="aspectFit" />
        <view class="mall-node mall-view grow">
          <view class="mall-node mall-view section-title">如何申请售后？</view>
          <text class="mall-node mall-text">
            {{ s.settings.afterSaleDescription || '如需退款或更换尺码，请从订单详情提交售后申请。' }}
          </text>
        </view>
      </view>
      <button v-if="s.settings.contactPhone" class="mall-node mall-button primary full" @click="callMerchant">
        联系商家　{{ s.settings.contactPhone }}
      </button>
      <view class="mall-node mall-view payment-note spacer">
        当前{{ s.settings.paymentMode }}模式。MOCK为本地开发模拟支付，不会扣款；真实微信授权、支付须完成商户配置与联调。
      </view>
    </view>
    <view v-else-if="!s.auth" class="mall-node mall-view empty">
      <view class="mall-node mall-view empty-illustration">
        <image class="mall-node mall-image empty-icon" :src="uiIcon('orders')" mode="aspectFit" />
      </view>
      <view class="mall-node mall-view section-title">订单信息，随时查看</view>
      <text class="mall-node mall-text">请先登录查看订单</text>
      <button class="mall-node mall-button primary" @click="needAuth(s.route, s.args)">去登录</button>
    </view>
    <template v-else>
      <view v-if="loading" class="mall-node mall-view empty">正在加载…</view>
      <view v-else-if="error" class="mall-node mall-view empty">
        <text class="mall-node mall-text">{{ error }}</text>
        <button class="mall-node mall-button outline" @click="load">重新加载</button>
      </view>
      <template v-else-if="s.route === 'orders'">
        <view class="mall-node mall-view order-filters">
          <picker
            class="mall-node mall-picker"
            :range="orderFilters.map(x => x.name)"
            :value="orderFilters.findIndex(x => x.id === filter)"
            @change="filter = orderFilters[Number($event.detail.value)].id; load()"
          >
            <view class="mall-node mall-view select-control">
              {{ orderFilters.find(x => x.id === filter)?.name }}
              <image class="mall-node mall-image menu-chevron" :src="uiIcon('down')" mode="aspectFit" />
            </view>
          </picker>
        </view>
        <button
          v-for="o in orders"
          :key="o.id"
          class="mall-node mall-button order-card"
          @click="navigate('orderDetail', { id: o.id })"
        >
          <view class="mall-node mall-view order-card-head">
            <text class="mall-node mall-text school-name">{{ o.schoolName }}</text>
            <text class="mall-node mall-text order-status" :class="'status-' + o.status">{{ statusName(o.status) }}</text>
          </view>
          <view v-for="item in o.items" :key="item.id" class="mall-node mall-view order-preview">
            <image v-if="item.imageUrl" class="mall-node mall-image order-photo" :src="imageURL(item.imageUrl)" mode="aspectFill" />
            <view class="mall-node mall-view grow">
              <text class="mall-node mall-text">{{ item.productName }}</text>
              <view class="mall-node mall-view muted">{{ item.size }}码 × {{ item.quantity }}</view>
            </view>
            <text class="mall-node mall-text">¥{{ money(item.unitPrice * item.quantity) }}</text>
          </view>
          <view class="mall-node mall-view order-card-foot">
            <text class="mall-node mall-text muted">{{ date(o.createdAt) }}</text>
            <text v-if="o.status === 'UNPAID'" class="mall-node mall-text order-countdown">剩余支付 {{ countdown(o) }}</text>
            <text v-else class="mall-node mall-text">
              实付金额
              <text class="mall-node mall-text price">¥{{ money(o.amount) }}</text>
            </text>
          </view>
        </button>
        <view v-if="!orders.length" class="mall-node mall-view empty">
          <view class="mall-node mall-view empty-illustration">
            <image class="mall-node mall-image empty-icon" :src="uiIcon('orders')" mode="aspectFit" />
          </view>
          <text class="mall-node mall-text">暂无{{ filter ? statusName(filter) : '' }}订单</text>
          <button class="mall-node mall-button outline" @click="tab('catalog')">去选校服</button>
        </view>
      </template>
      <view v-else-if="s.route === 'orderDetail' && order" class="mall-node mall-view page-pad order-detail-page">
        <view class="mall-node mall-view order-state-banner">
          <image
            class="mall-node mall-image order-state-icon"
            :src="uiIcon(order.status === 'SHIPPED' ? 'truck' : order.status === 'COMPLETED' ? 'complete' : order.status === 'UNPAID' ? 'clock' : order.status === 'PAID' ? 'parcel' : 'cancelled')"
            mode="aspectFit"
          />
          <view class="mall-node mall-view section-title">{{ statusName(order.status) }}</view>
          <text class="mall-node mall-text">{{ orderHints[order.status] }}</text>
          <view class="mall-node mall-view muted">{{ order.paymentMode === 'MOCK' ? '模拟订单 · 不会真实扣款' : '' }}</view>
        </view>
        <view v-if="order.status === 'UNPAID'" class="mall-node mall-view countdown-panel">
          <view class="mall-node mall-view countdown-panel-head">
            <text class="mall-node mall-text countdown-panel-title">剩余支付时间</text>
            <text class="mall-node mall-text countdown-panel-clock">{{ countdown(order) }}</text>
          </view>
          <text class="mall-node mall-text countdown-panel-deadline">请于 {{ deadline(order) }} 前完成支付</text>
          <text class="mall-node mall-text countdown-panel-note">超时订单将自动取消，请尽快完成支付</text>
        </view>
        <view class="mall-node mall-view address-card">
          <view class="mall-node mall-view section-title">{{ order.consignee }} {{ order.phone }}</view>
          <text class="mall-node mall-text">{{ order.address }}</text>
        </view>
        <view class="mall-node mall-view school-band section-title">{{ order.schoolName }}</view>
        <view v-for="item in order.items" :key="item.id" class="mall-node mall-view order-line">
          <view class="mall-node mall-view order-preview">
            <image v-if="item.imageUrl" class="mall-node mall-image order-photo" :src="imageURL(item.imageUrl)" mode="aspectFill" />
            <view class="mall-node mall-view grow">
              <text class="mall-node mall-text">{{ item.productName }}</text>
              <view class="mall-node mall-view muted">{{ item.size }}码 × {{ item.quantity }}</view>
            </view>
            <text class="mall-node mall-text">¥{{ money(item.unitPrice * item.quantity) }}</text>
          </view>
          <button
            v-if="['PAID','SHIPPED','COMPLETED'].includes(order.status)"
            class="mall-node mall-button outline small aftersale-link"
            @click="navigate('aftersaleApply', { orderId: order.id, itemId: item.id })"
          >
            申请售后
          </button>
        </view>
        <view class="mall-node mall-view order-total">
          订单金额
          <text class="mall-node mall-text price">¥{{ money(order.amount) }}</text>
        </view>
        <view v-if="order.refundAmount" class="mall-node mall-view info-row">
          已退款
          <text class="mall-node mall-text">¥{{ money(order.refundAmount) }}</text>
        </view>
        <view class="mall-node mall-view order-info">
          <view class="mall-node mall-view info-row">
            订单编号
            <text class="mall-node mall-text" selectable>{{ order.orderNo }}</text>
          </view>
          <view class="mall-node mall-view info-row">
            下单时间
            <text class="mall-node mall-text">{{ date(order.createdAt) }}</text>
          </view>
          <view v-if="order.paidAt" class="mall-node mall-view info-row">
            付款时间
            <text class="mall-node mall-text">{{ date(order.paidAt) }}</text>
          </view>
          <view class="mall-node mall-view info-row">
            交付方式
            <text class="mall-node mall-text">{{ order.deliveryMethod === 'PICKUP' ? '自提' : '配送' }}</text>
          </view>
          <view v-if="order.trackingNo" class="mall-node mall-view info-row">
            配送单号
            <text class="mall-node mall-text" selectable>{{ order.trackingNo }}</text>
          </view>
          <view v-if="order.remark" class="mall-node mall-view info-row">
            订单备注
            <text class="mall-node mall-text">{{ order.remark }}</text>
          </view>
        </view>
        <view class="mall-node mall-view order-actions">
          <button
            v-if="order.status === 'UNPAID'"
            class="mall-node mall-button outline"
            :disabled="s.busy"
            @click="orderAction('cancel')"
          >
            取消订单
          </button>
          <button
            v-if="order.status === 'UNPAID' && order.paymentMode === 'MOCK'"
            class="mall-node mall-button primary"
            :disabled="s.busy"
            @click="orderAction('mock-pay')"
          >
            模拟付款 ¥{{ money(order.amount) }}
          </button>
          <button
            v-if="order.status === 'UNPAID' && order.paymentMode === 'WECHAT'"
            class="mall-node mall-button primary"
            :disabled="s.busy"
            @click="wechatPay"
          >
            微信支付 ¥{{ money(order.amount) }}
          </button>
          <button
            v-if="order.status === 'SHIPPED'"
            class="mall-node mall-button primary"
            :disabled="s.busy"
            @click="orderAction('complete')"
          >
            确认收货
          </button>
        </view>
        <button class="mall-node mall-button link-button full" @click="navigate('orders', {}, true)">查看全部订单</button>
      </view>
      <view v-else-if="s.route === 'aftersales'" class="mall-node mall-view page-pad aftersales-page">
        <view v-for="a in aftersales" :key="a.id" class="mall-node mall-view aftersale-card">
          <view class="mall-node mall-view order-card-head">
            <text class="mall-node mall-text">{{ a.type === 'REFUND' ? '退款申请' : '换码申请' }}</text>
            <text class="mall-node mall-text order-status" :class="'status-' + a.status">{{ statusName(a.status) }}</text>
          </view>
          <view class="mall-node mall-view section-title">{{ a.productName }}</view>
          <text class="mall-node mall-text muted">{{ a.schoolName }} · {{ a.orderNo }}</text>
          <view class="mall-node mall-view spacer">申请原因　{{ a.reason }}</view>
          <view class="mall-node mall-view" v-if="a.targetSize">目标尺码：{{ a.targetSize }}</view>
          <view class="mall-node mall-view" v-if="a.type === 'REFUND'">申请退款：¥{{ money(a.amount) }}</view>
          <view v-if="a.note" class="mall-node mall-view merchant-note">商家回复：{{ a.note }}</view>
          <view class="mall-node mall-view muted">{{ date(a.updatedAt || a.createdAt) }}</view>
          <button class="mall-node mall-button link-button" @click="navigate('orderDetail', { id: a.orderId })">查看订单 ›</button>
        </view>
        <view v-if="!aftersales.length" class="mall-node mall-view empty">暂无售后记录，可在已付款订单中申请</view>
      </view>
      <view v-else-if="s.route === 'aftersaleApply' && order && afterItem" class="mall-node mall-view page-pad aftersale-form-page">
        <view class="mall-node mall-view return-summary">
          <image
            v-if="afterItem.imageUrl"
            class="mall-node mall-image order-photo"
            :src="imageURL(afterItem.imageUrl)"
            mode="aspectFill"
          />
          <view class="mall-node mall-view grow">
            <view class="mall-node mall-view section-title">{{ afterItem.productName }}</view>
            <text class="mall-node mall-text muted">{{ order.schoolName }} · 已购 {{ afterItem.size }}码</text>
            <view class="mall-node mall-view price">¥{{ money(afterItem.unitPrice * afterItem.quantity) }}</view>
          </view>
        </view>
        <view class="mall-node mall-view form-field">
          <text class="mall-node mall-text field-label">售后类型</text>
          <view class="mall-node mall-view option-row">
            <button
              class="mall-node mall-button outline"
              :class="{ chosen: afterType === 'EXCHANGE' }"
              @click="afterType = 'EXCHANGE'"
            >
              更换尺码
            </button>
            <button class="mall-node mall-button outline" :class="{ chosen: afterType === 'REFUND' }" @click="afterType = 'REFUND'">
              申请退款
            </button>
          </view>
        </view>
        <view v-if="afterType === 'EXCHANGE'" class="mall-node mall-view form-field">
          <text class="mall-node mall-text field-label">目标尺码</text>
          <picker
            class="mall-node mall-picker"
            v-if="exchangeSizes.length"
            :range="exchangeSizes"
            :value="exchangeSizes.indexOf(targetSize)"
            @change="targetSize = exchangeSizes[Number($event.detail.value)]"
          >
            <view class="mall-node mall-view select-control">
              {{ targetSize || '请选择目标尺码' }}
              <image class="mall-node mall-image menu-chevron" :src="uiIcon('down')" mode="aspectFit" />
            </view>
          </picker>
          <input class="mall-node mall-input" v-else v-model="targetSize" maxlength="12" placeholder="请输入目标尺码，由商家核实" />
          <text class="mall-node mall-text muted">换码须为同款有效尺码，最终由商家确认。</text>
        </view>
        <view v-else class="mall-node mall-view form-field">
          <text class="mall-node mall-text field-label">申请退款金额（元）</text>
          <input class="mall-node mall-input" v-model="refundAmount" type="digit" placeholder="请输入退款金额" />
          <text class="mall-node mall-text muted">
            订单当前剩余可退总额 ¥{{ money(Number(order.amount) - Number(order.refundAmount || 0)) }}，服务端会校验申请金额。
          </text>
        </view>
        <view class="mall-node mall-view form-field">
          <text class="mall-node mall-text field-label">申请原因</text>
          <textarea class="mall-node mall-textarea" v-model="reason" maxlength="500" placeholder="请说明更换尺码或退款的原因" />
        </view>
        <button class="mall-node mall-button primary full" :disabled="s.busy" @click="applyAftersale">
          {{ s.busy ? '正在提交…' : '提交申请' }}
        </button>
      </view>
      <view v-else-if="s.route === 'profile'" class="mall-node mall-view page-pad profile-page">
        <view class="mall-node mall-view profile-edit-card">
          <view class="mall-node mall-view profile-avatar-row">
            <view class="mall-node mall-view profile-avatar-left">
              <text class="mall-node mall-text field-label">头像</text>
              <text class="mall-node mall-text muted">点击右侧更换头像</text>
            </view>
            <button class="mall-node mall-button profile-avatar-btn" @click="chooseAvatar">
              <image v-if="avatarPreview" class="mall-node mall-image profile-avatar-img" :src="avatarPreview" mode="aspectFill" />
              <image v-else class="mall-node mall-image profile-avatar-img" :src="uiIcon('user')" mode="aspectFit" />
            </button>
          </view>
          <view class="mall-node mall-view form-field">
            <text class="mall-node mall-text field-label">昵称</text>
            <input class="mall-node mall-input" v-model="nickname" maxlength="100" placeholder="请输入昵称" />
          </view>
          <button class="mall-node mall-button primary full" :disabled="s.busy" @click="saveProfile">
            {{ s.busy ? '保存中…' : '保存' }}
          </button>
        </view>
      </view>
    </template>
  </scroll-view>
</template>
<script>
export default { options: { virtualHost: true, styleIsolation: 'apply-shared' } }
</script>
<script setup>
import { uiIcon } from '../ui'
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { get, post, put, imageURL, upload, saveSession } from '../api'
import { s, navigate, tab, needAuth, logout, action, confirm, money, statusName, uid, refreshCount } from '../store'
const loading = ref(false), error = ref(''), orders = ref([]), order = ref(null), aftersales = ref([])
const filter = ref(s.args.status || ''), afterType = ref('EXCHANGE'), targetSize = ref(''), reason = ref(''), refundAmount = ref(''), exchangeSizes = ref([])
const nickname = ref(''), avatarPreview = ref(''), avatarTempPath = ref('')
const orderFilters = [{ id: '', name: '全部订单' }, ...['UNPAID','PAID','SHIPPED','COMPLETED','CANCELLED'].map(id => ({ id, name: statusName(id) }))]
const orderHints = { UNPAID: '未付款商品保留在购物车，请核对金额后付款', PAID: '商家正在准备校服', SHIPPED: '校服已发出，收到后请确认收货', COMPLETED: '感谢选购，售后可从商品明细申请', CANCELLED: '订单已取消，可返回购物车继续选购' }
const afterItem = computed(() => order.value?.items.find(x => x.id === s.args.itemId))
const date = value => value ? String(value).replace('T', ' ').slice(0, 19) : '—'
const UNPAID_TTL_MS = 15 * 60 * 1000
const now = ref(Date.now())
let clockTimer = null
let reloadedExpiredOrderId = ''
function orderCreatedMs(o) { return o && o.createdAt ? new Date(String(o.createdAt).replace(' ', 'T')).getTime() : 0 }
function countdown(o) {
  if (!o || o.status !== 'UNPAID' || !o.createdAt) return ''
  const remaining = orderCreatedMs(o) + UNPAID_TTL_MS - now.value
  if (remaining <= 0) return '00:00'
  const total = Math.ceil(remaining / 1000)
  const m = Math.floor(total / 60), s = total % 60
  return String(m).padStart(2, '0') + ':' + String(s).padStart(2, '0')
}
function deadline(o) {
  if (!o || !o.createdAt) return ''
  const d = new Date(orderCreatedMs(o) + UNPAID_TTL_MS)
  const p = n => String(n).padStart(2, '0')
  return (d.getMonth() + 1) + '月' + d.getDate() + '日 ' + p(d.getHours()) + ':' + p(d.getMinutes()) + ':' + p(d.getSeconds())
}
function tick() {
  now.value = Date.now()
  const o = order.value
  if (o && o.status === 'UNPAID' && orderCreatedMs(o) + UNPAID_TTL_MS <= now.value && reloadedExpiredOrderId !== o.id) {
    reloadedExpiredOrderId = o.id
    load()
  }
}
function openProtected(route, args = {}) { if (needAuth(route, args)) navigate(route, args) }
function openProfile() {
  if (!needAuth('profile')) return
  nickname.value = s.auth?.user?.nickname || ''
  avatarPreview.value = s.auth?.user?.avatar ? imageURL(s.auth.user.avatar) : ''
  avatarTempPath.value = ''
  navigate('profile')
}
function chooseAvatar() { uni.chooseImage({ count: 1, sizeType: ['compressed'], success(res) { const p = res.tempFilePaths && res.tempFilePaths[0]; if (p) { avatarTempPath.value = p; avatarPreview.value = p } }, fail() { s.notice = '选择图片失败' } }) }
async function saveProfile() {
  if (s.busy) return
  const name = nickname.value.trim()
  if (!name) { s.notice = '请填写昵称'; return }
  s.busy = true
  try {
    let avatarUrl = s.auth?.user?.avatar || ''
    if (avatarTempPath.value) { const up = await upload(avatarTempPath.value); avatarUrl = up.url }
    const result = await put('/user/profile', { nickname: name, avatarUrl })
    saveSession(result); s.auth = result
    uni.showToast({ title: '已保存', icon: 'none' })
    navigate('mine', {}, true)
  } catch (e) { s.notice = e.message; uni.showToast({ title: e.message, icon: 'none', duration: 3000 }) }
  finally { s.busy = false }
}
async function signOut() { if (await confirm('退出当前账号？', '退出')) logout() }
function callMerchant() { uni.makePhoneCall({ phoneNumber: s.settings.contactPhone }) }
async function load() {
  if (!s.auth || ['mine', 'help'].includes(s.route)) return
  loading.value = true; error.value = ''
  try {
    if (s.route === 'orders') orders.value = await get('/user/orders', { status: filter.value })
    else if (s.route === 'orderDetail') order.value = await get('/user/orders/' + s.args.id)
    else if (s.route === 'aftersales') aftersales.value = await get('/user/aftersales')
    else if (s.route === 'aftersaleApply') {
      order.value = await get('/user/orders/' + s.args.orderId)
      if (!afterItem.value) throw new Error('订单明细不存在')
      refundAmount.value = String(Math.min(Number(afterItem.value.unitPrice) * afterItem.value.quantity, Number(order.value.amount) - Number(order.value.refundAmount || 0)))
      try { const p = await get('/public/products/' + afterItem.value.productId, { schoolId: order.value.schoolId }); exchangeSizes.value = p.skus.filter(x => x.enabled && x.stockStatus !== '缺货').map(x => x.size) } catch (_) {}
    }
  } catch (e) { error.value = e.message } finally { loading.value = false }
}
async function orderAction(name) {
  const prompts = { cancel: '确定取消这个未付款订单？', 'mock-pay': '这是本地模拟付款，将记录支付事件，不会真实扣款。确认继续？', complete: '确认已经收到全部校服？' }
  if (!await confirm(prompts[name], name === 'mock-pay' ? '模拟付款' : '确定')) return
  const result = await action(() => post('/user/orders/' + order.value.id + '/' + name, name === 'mock-pay' ? { idempotencyKey: 'pay-' + order.value.id } : {}), name === 'mock-pay' ? '模拟付款成功' : '操作成功')
  if (result) { order.value = result; if (name === 'mock-pay') await refreshCount() }
}
async function wechatPay() {
  if (s.busy) return
  if (!await confirm('确认使用微信支付 ¥' + money(order.value.amount) + '？', '微信支付')) return
  s.busy = true
  try {
    const params = await post('/user/orders/' + order.value.id + '/wechat-pay')
    await new Promise((resolve, reject) => {
      uni.requestPayment({ provider: 'wxpay', timeStamp: params.timeStamp, nonceStr: params.nonceStr, package: params.package, signType: params.signType, paySign: params.paySign, success: resolve, fail: reject })
    })
    uni.showToast({ title: '支付成功', icon: 'none' })
    await load(); await refreshCount()
  } catch (e) {
    const msg = e.errMsg || e.message || '支付失败'
    if (!msg.includes('cancel')) { s.notice = msg; uni.showToast({ title: msg, icon: 'none', duration: 3000 }) }
  } finally { s.busy = false }
}
async function applyAftersale() {
  if (!reason.value.trim() || afterType.value === 'EXCHANGE' && !targetSize.value.trim() || afterType.value === 'REFUND' && (!Number.isFinite(Number(refundAmount.value)) || Number(refundAmount.value) <= 0)) { s.notice = '请填写申请原因和有效的目标尺码或退款金额'; return }
  const result = await action(() => post('/user/aftersales', { orderId: order.value.id, orderItemId: afterItem.value.id, type: afterType.value, reason: reason.value.trim(), ...(afterType.value === 'EXCHANGE' ? { targetSize: targetSize.value.trim() } : { amount: Number(refundAmount.value) }) }), '售后申请已提交')
  if (result) navigate('aftersales', {}, true)
}
onMounted(() => { load(); clockTimer = setInterval(tick, 1000) })
onUnmounted(() => { if (clockTimer) clearInterval(clockTimer) })
</script>
