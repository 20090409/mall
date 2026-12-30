<template>
  <view id="xiaofu-customer" class="mall-node mall-view mall-app">
    <view
      class="mall-node mall-view topbar"
      :class="{ 'sky-header': ['schools', 'catalog', 'mine', 'addresses', 'addressEdit'].includes(s.route) }"
      :style="topbarStyle"
    >
      <button v-if="canBack" class="mall-node mall-button back-button" aria-label="返回上一页" @click="back">
        <image class="mall-node mall-image header-icon" :src="uiIcon('back')" mode="aspectFit" />
      </button>
      <view class="mall-node mall-view page-title">
        {{ s.route === 'home' ? s.settings.storeName || title : s.route === 'addressEdit' && !s.args.id ? '新增收货地址' : title }}
      </view>
    </view>
    <view v-if="s.notice" class="mall-node mall-view error-banner" role="alert">{{ s.notice }}</view>
    <view class="mall-node mall-view view-content">
      <block v-for="viewKey in [s.route + (s.args.id || '')]" :key="viewKey">
        <HomeCatalog v-if="['home', 'schools', 'catalog', 'detail', 'bundle'].includes(s.route)" />
        <CartCheckout v-else-if="['cart', 'checkout'].includes(s.route)" />
        <Addresses v-else-if="['addresses', 'addressEdit'].includes(s.route)" />
        <Auth v-else-if="s.route === 'auth'" />
        <AccountOrders v-else />
      </block>
    </view>
    <view v-if="showTabs" class="mall-node mall-view bottom-nav">
      <button
        v-for="item in tabs"
        :key="item.id"
        class="mall-node mall-button tab-button"
        :class="{ active: currentTab === item.id }"
        :aria-label="item.name"
        :aria-current="currentTab === item.id ? 'page' : undefined"
        @click="tab(item.id)"
      >
        <view class="mall-node mall-view nav-icon-wrap">
          <image
            class="mall-node mall-image nav-icon"
            :src="uiIcon(item.id + (currentTab === item.id ? '-active' : '-muted'))"
            mode="aspectFit"
          />
          <text v-if="item.id === 'cart' && s.cartCount" class="mall-node mall-text cart-badge">
            {{ s.cartCount > 99 ? '99+' : s.cartCount }}
          </text>
        </view>
        <text class="mall-node mall-text">{{ item.name }}</text>
      </button>
    </view>
  </view>
</template>
<script setup>
import { computed, onMounted } from 'vue'
import { onBackPress } from '@dcloudio/uni-app'
import { s, tab, navigate, back, initialize } from '../../store'
import { uiIcon } from '../../ui'
import HomeCatalog from '../../components/HomeCatalog.vue'
import CartCheckout from '../../components/CartCheckout.vue'
import Addresses from '../../components/Addresses.vue'
import Auth from '../../components/Auth.vue'
import AccountOrders from '../../components/AccountOrders.vue'
const tabs = [{ id: 'home', name: '首页' }, { id: 'catalog', name: '校服' }, { id: 'cart', name: '购物车' }, { id: 'mine', name: '我的' }]
let topbarStyle = {}
// #ifdef MP-WEIXIN
const windowInfo = uni.getWindowInfo ? uni.getWindowInfo() : uni.getSystemInfoSync()
const statusBarHeight = windowInfo.statusBarHeight || 20
topbarStyle = { height: statusBarHeight + 54 + 'px', paddingTop: statusBarHeight + 6 + 'px', paddingRight: '100px' }
// #endif
const titles = { home: '首页', schools: '选择学校', catalog: '校服分类', detail: '校服详情', bundle: '套装选购', cart: '购物车', checkout: '确认订单', mine: '我的', auth: '账号登录', addresses: '收货地址', addressEdit: '编辑地址', orders: '我的订单', orderDetail: '订单详情', aftersales: '售后记录', aftersaleApply: '申请售后', profile: '编辑资料', help: '购物帮助' }
const title = computed(() => titles[s.route] || '校服商城')
const showTabs = computed(() => ['home', 'schools', 'catalog', 'cart', 'mine'].includes(s.route))
const canBack = computed(() => !showTabs.value || s.route === 'schools')
const currentTab = computed(() => ['schools', 'catalog'].includes(s.route) ? 'catalog' : s.route)
onMounted(initialize)
onBackPress(() => { if (s.history.length) { back(); return true } return false })
</script>
