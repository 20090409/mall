<template>
  <scroll-view v-if="s.route === 'home'" class="mall-node mall-scroll-view page-scroll" scroll-y>
    <view class="mall-node mall-view home-showcase">
      <button class="mall-node mall-button home-promo" aria-label="选择学校查看校服" @click="navigate('schools')">
        <view class="mall-node mall-view promo-photos">
          <image class="mall-node mall-image" src="/static/uniform-hero.jpg" mode="aspectFill" aria-hidden="true" />
        </view>
        <view class="mall-node mall-view promo-title">
          选择学校
          <image class="mall-node mall-image promo-arrow" :src="uiIcon('forward')" mode="aspectFit" />
        </view>
      </button>
      <view class="mall-node mall-view home-services">
        <button class="mall-node mall-button home-service" @click="navigate('help')">
          <image class="mall-node mall-image menu-icon" :src="uiIcon('ruler')" mode="aspectFit" />
          <text class="mall-node mall-text grow">尺码指南</text>
          <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
        </button>
        <button class="mall-node mall-button home-service" @click="needAuth('orders') && navigate('orders')">
          <image class="mall-node mall-image menu-icon" :src="uiIcon('orders')" mode="aspectFit" />
          <text class="mall-node mall-text grow">我的订单</text>
          <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
        </button>
        <button class="mall-node mall-button home-service" @click="navigate('help')">
          <image class="mall-node mall-image menu-icon" :src="uiIcon('phone')" mode="aspectFit" />
          <text class="mall-node mall-text grow">{{ s.settings.contactPhone ? '购物帮助与联系商家' : '购物帮助' }}</text>
          <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
        </button>
        <button
          v-if="s.settings.homeBanners?.length"
          class="mall-node mall-button home-service"
          @click="previewBanner(s.settings.homeBanners[0])"
        >
          <image class="mall-node mall-image menu-icon" :src="uiIcon('shop')" mode="aspectFit" />
          <text class="mall-node mall-text grow">店铺信息</text>
          <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
        </button>
      </view>
      <view v-if="s.settings.notice" class="mall-node mall-view home-store-notice">
        <text class="mall-node mall-text home-notice-label">公告</text>
        <text class="mall-node mall-text grow">{{ s.settings.notice }}</text>
      </view>
      <swiper
        v-if="(s.settings.homeBanners || []).length"
        class="mall-node mall-swiper home-banner"
        :style="{ height: bannerHeight + 'px' }"
        :autoplay="true"
        :interval="5000"
        :duration="450"
        circular
        indicator-dots
        indicator-color="rgba(255,255,255,.45)"
        indicator-active-color="#ffffff"
      >
        <swiper-item v-for="b in s.settings.homeBanners" :key="b">
          <image class="mall-node mall-image banner-img" :src="imageURL(b)" mode="aspectFill" @click="previewBanner(b)" />
        </swiper-item>
      </swiper>
    </view>
  </scroll-view>
  <scroll-view v-else-if="s.route === 'schools'" class="mall-node mall-scroll-view page-scroll" scroll-y>
    <view class="mall-node mall-view page-pad schools-page">
      <view class="mall-node mall-view search-panel school-search">
        <view class="mall-node mall-view search-row">
          <image class="mall-node mall-image search-icon" :src="uiIcon('search')" mode="aspectFit" aria-hidden="true" />
          <input
            class="mall-node mall-input"
            v-model="keyword"
            placeholder="搜索学校名称或地区"
            aria-label="学校名称"
            confirm-type="search"
            @confirm="loadSchools"
          />
          <button class="mall-node mall-button primary small" :disabled="loading" @click="loadSchools">搜索</button>
        </view>
      </view>
      <view v-if="loading" class="mall-node mall-view empty">正在加载学校…</view>
      <view v-else-if="error" class="mall-node mall-view empty">
        <text class="mall-node mall-text">{{ error }}</text>
        <button class="mall-node mall-button outline" @click="loadSchools">重新加载</button>
      </view>
      <view class="mall-node mall-view school-list">
        <block v-for="(school, index) in schools" :key="school.id">
          <view
            v-if="index === 0 || schools[index - 1].region !== school.region"
            class="mall-node mall-view school-list-heading"
            :class="{ other: !school.region }"
          >
            {{ school.region || '其他' }}
          </view>
          <button
            class="mall-node mall-button school-card"
            :class="{ current: s.school?.id === school.id }"
            @click="selectSchool(school)"
          >
            <view class="mall-node mall-view grow">
              <view class="mall-node mall-view section-title">{{ school.name }}</view>
              <text v-if="school.region || school.demo" class="mall-node mall-text muted">
                {{ school.region }}{{ school.demo ? ' · 演示学校' : '' }}
              </text>
            </view>
            <image
              class="mall-node mall-image school-arrow"
              :src="uiIcon(s.school?.id === school.id ? 'check' : 'next')"
              mode="aspectFit"
            />
          </button>
        </block>
      </view>
      <view v-if="!loading && !error && !schools.length" class="mall-node mall-view empty">
        <image class="mall-node mall-image empty-icon" :src="uiIcon('search')" mode="aspectFit" />
        <view class="mall-node mall-view section-title">未找到相关学校</view>
        <text class="mall-node mall-text muted">请核对校名，或尝试搜索地区</text>
      </view>
    </view>
  </scroll-view>
  <view v-else-if="s.route === 'catalog'" class="mall-node mall-view catalog-view">
    <view class="mall-node mall-view school-heading">
      <view class="mall-node mall-view school-heading-copy">
        <view class="mall-node mall-view school-name">{{ s.school?.name }}</view>
        <text v-if="s.school?.region" class="mall-node mall-text muted">{{ s.school.region }}</text>
      </view>
      <button class="mall-node mall-button link-button school-switch" @click="navigate('schools')">
        切换学校
        <image class="mall-node mall-image switch-chevron" :src="uiIcon('next')" mode="aspectFit" aria-hidden="true" />
      </button>
    </view>
    <view class="mall-node mall-view search-panel catalog-search">
      <view class="mall-node mall-view search-row">
        <image class="mall-node mall-image search-icon" :src="uiIcon('search')" mode="aspectFit" aria-hidden="true" />
        <input
          class="mall-node mall-input"
          v-model="keyword"
          placeholder="搜索本校校服"
          aria-label="商品名称"
          confirm-type="search"
          @confirm="loadProducts"
        />
        <button class="mall-node mall-button primary small" @click="loadProducts">搜索</button>
      </view>
    </view>
    <view class="mall-node mall-view catalog-body">
      <scroll-view class="mall-node mall-scroll-view category-nav" scroll-y>
        <button
          class="mall-node mall-button"
          v-for="name in categories"
          :key="name"
          :class="{ selected: category === name }"
          @click="changeCategory(name)"
        >
          {{ name }}
        </button>
      </scroll-view>
      <scroll-view class="mall-node mall-scroll-view catalog-products" scroll-y :scroll-top="catalogScroll" @scroll="saveScroll">
        <view class="mall-node mall-view catalog-filter">
          <picker class="mall-node mall-picker stage-picker" :range="stages" :value="stages.indexOf(stage)" @change="changeStage">
            <view class="mall-node mall-view select-control">
              {{ stage }}
              <text class="mall-node mall-text select-chevron" aria-hidden="true"></text>
            </view>
          </picker>
          <text class="mall-node mall-text muted">{{ products.length }} 款</text>
        </view>
        <view v-if="loading" class="mall-node mall-view empty">正在加载校服…</view>
        <view v-else-if="error" class="mall-node mall-view empty">
          <text class="mall-node mall-text">{{ error }}</text>
          <button class="mall-node mall-button outline" @click="loadProducts">重新加载</button>
        </view>
        <template v-else>
          <button
            v-for="p in products"
            :key="p.id"
            class="mall-node mall-button product-row"
            @click="navigate('detail', { id: p.id, schoolId: p.schoolId })"
          >
            <image
              v-if="p.imageUrls?.[0]"
              class="mall-node mall-image product-photo"
              :src="imageURL(p.imageUrls[0])"
              mode="aspectFill"
              lazy-load
            />
            <view v-else class="mall-node mall-view product-photo photo-placeholder">实物图待补充</view>
            <view class="mall-node mall-view product-info">
              <text class="mall-node mall-text product-name">{{ p.name }}</text>
              <view class="mall-node mall-view price">
                ¥{{ money(minPrice(p)) }}
                <text class="mall-node mall-text price-suffix">起</text>
              </view>
            </view>
            <text class="mall-node mall-text pick-label">选码</text>
          </button>
          <view v-if="!products.length" class="mall-node mall-view empty">
            <image class="mall-node mall-image empty-icon" :src="uiIcon('catalog')" mode="aspectFit" />
            <view class="mall-node mall-view section-title">暂无在售校服</view>
            <text class="mall-node mall-text muted">当前没有符合条件的校服</text>
            <button class="mall-node mall-button outline" @click="loadProducts">刷新列表</button>
          </view>
          <view v-if="bundles.length && category === '全部'" class="mall-node mall-view bundle-list">
            <view class="mall-node mall-view section-title">校服套装</view>
            <text class="mall-node mall-text bundle-section-note">上下装可分别选择尺码</text>
            <button
              v-for="b in bundles"
              :key="b.id"
              class="mall-node mall-button school-card bundle-card"
              @click="navigate('bundle', { id: b.id, bundle: b })"
            >
              <view class="mall-node mall-view bundle-card-copy">
                <view class="mall-node mall-view bundle-card-title">{{ b.name }}</view>
                <text class="mall-node mall-text muted">上下装分别选码 · 原价相加</text>
              </view>
              <image
                class="mall-node mall-image arrow catalog-icon-arrow"
                :src="uiIcon('next')"
                mode="aspectFit"
                aria-hidden="true"
              />
            </button>
          </view>
        </template>
      </scroll-view>
    </view>
  </view>
  <view v-else class="mall-node mall-view detail-view">
    <scroll-view class="mall-node mall-scroll-view detail-scroll" scroll-y>
      <view v-if="loading" class="mall-node mall-view empty">正在加载商品…</view>
      <view v-else-if="error" class="mall-node mall-view empty">
        <text class="mall-node mall-text">{{ error }}</text>
        <button class="mall-node mall-button outline" @click="loadDetail">重新加载</button>
      </view>
      <template v-else-if="product">
        <view class="mall-node mall-view gallery-row" :class="{ paired: bottom }">
          <swiper
            v-if="product.imageUrls?.length"
            class="mall-node mall-swiper detail-gallery"
            :indicator-dots="product.imageUrls.length > 1"
          >
            <swiper-item class="mall-node mall-swiper-item" v-for="photo in product.imageUrls" :key="photo">
              <image class="mall-node mall-image detail-photo" :src="imageURL(photo)" mode="aspectFit" />
            </swiper-item>
          </swiper>
          <image
            v-if="bottom?.imageUrls?.length"
            class="mall-node mall-image detail-gallery"
            :src="imageURL(bottom.imageUrls[0])"
            mode="aspectFit"
          />
        </view>
        <view class="mall-node mall-view detail-pad">
          <view class="mall-node mall-view detail-summary">
            <view class="mall-node mall-view grow">
              <view class="mall-node mall-view section-title detail-product-title">{{ bundle?.name || product.name }}</view>
              <text class="mall-node mall-text muted">{{ s.school?.name }} · {{ product.stage }}</text>
              <view v-if="bottom" class="mall-node mall-view muted">{{ product.name }} ＋ {{ bottom.name }}</view>
            </view>
            <view class="mall-node mall-view">
              <text v-if="bundle" class="mall-node mall-text muted">套装合计</text>
              <view class="mall-node mall-view detail-price price">¥{{ money(chosenPrice) }}</view>
            </view>
          </view>
          <view class="mall-node mall-view detail-choice-section">
            <view class="mall-node mall-view choice-heading">
              <view class="mall-node mall-view section-title">{{ bundle ? '上装尺码' : '选择尺码' }}</view>
              <button class="mall-node mall-button link-button" @click="navigate('help')">
                尺码指南
                <image class="mall-node mall-image menu-chevron" :src="uiIcon('next')" mode="aspectFit" />
              </button>
            </view>
            <view class="mall-node mall-view size-options">
              <button
                v-for="sku in product.skus"
                :key="sku.id"
                class="mall-node mall-button size-option"
                :class="{ chosen: skuId === sku.id }"
                :disabled="!available(sku)"
                @click="skuId = sku.id"
              >
                <text class="mall-node mall-text">{{ sku.size }}</text>
                <text class="mall-node mall-text size-stock">{{ sku.stockStatus }}</text>
              </button>
            </view>
            <template v-if="bottom">
              <view class="mall-node mall-view choice-heading spacer">
                <view class="mall-node mall-view section-title">下装尺码</view>
                <text class="mall-node mall-text muted">{{ pairSku ? '已选 ' + pairSku.size + '码' : '请选择' }}</text>
              </view>
              <view class="mall-node mall-view bottom-product-name">{{ bottom.name }}</view>
              <view class="mall-node mall-view size-options">
                <button
                  v-for="sku in bottom.skus"
                  :key="sku.id"
                  class="mall-node mall-button size-option"
                  :class="{ chosen: pairSkuId === sku.id }"
                  :disabled="!available(sku)"
                  @click="pairSkuId = sku.id"
                >
                  <text class="mall-node mall-text">{{ sku.size }}</text>
                  <text class="mall-node mall-text size-stock">{{ sku.stockStatus }}</text>
                </button>
              </view>
            </template>
            <view v-if="bottom && sku && pairSku" class="mall-node mall-view set-price">
              商品金额
              <text class="mall-node mall-text price">¥{{ money(sku.price) }} + ¥{{ money(pairSku.price) }}</text>
            </view>
            <view class="mall-node mall-view quantity-row">
              <text class="mall-node mall-text quantity-label">购买数量</text>
              <view class="mall-node mall-view stepper">
                <button class="mall-node mall-button" :disabled="quantity <= 1" @click="quantity--">−</button>
                <input class="mall-node mall-input" v-model.number="quantity" type="number" aria-label="购买数量" />
                <button class="mall-node mall-button" :disabled="quantity >= 99" @click="quantity++">＋</button>
              </view>
            </view>
            <view class="mall-node mall-view detail-size-note">
              <text class="mall-node mall-text">150及以下为小码，155及以上为大码。</text>
              <text class="mall-node mall-text">请按实际测量选码，价格以当前规格为准。</text>
            </view>
          </view>
          <view v-if="product.description" class="mall-node mall-view detail-description-section">
            <view class="mall-node mall-view section-title">商品说明</view>
            <view class="mall-node mall-view description">{{ product.description }}</view>
          </view>
        </view>
      </template>
    </scroll-view>
    <view v-if="product" class="mall-node mall-view purchase-bar">
      <button class="mall-node mall-button outline purchase-cart" @click="tab('cart')">
        <image class="mall-node mall-image menu-icon" :src="uiIcon('cart')" mode="aspectFit" />
        购物车
      </button>
      <button class="mall-node mall-button primary grow" :disabled="!canBuy || s.busy" @click="addCart">
        {{ s.busy ? '正在加入…' : canBuy ? '加入购物车' : '请选择可售尺码' }}
      </button>
    </view>
  </view>
</template>
<script>
export default { options: { virtualHost: true, styleIsolation: 'apply-shared' } }
</script>
<script setup>
import { ref, computed, onMounted, watch, nextTick } from 'vue'
import { get, post, imageURL } from '../api'
import { uiIcon } from '../ui'
import { s, navigate, tab, selectSchool, money, needAuth, action, refreshCount } from '../store'
// History owns each view's presentation state, including a detail interrupted by login.
const viewRoute = s.route, viewArgs = s.args
const keyword = ref(viewArgs.keyword || ''), category = ref(viewArgs.category || '全部'), stage = ref(viewArgs.stage || '全部学段')
const catalogScroll = ref(0)
const categories = ['全部', '上衣', '裤装', '外套与内胆'], stages = ['全部学段', '小学', '中学', '初中', '通用']
const schools = ref([]), products = ref([]), bundles = ref([]), product = ref(null), bottom = ref(null), bundle = ref(null)
const loading = ref(false), error = ref(''), skuId = ref(viewArgs.skuId || ''), pairSkuId = ref(viewArgs.pairSkuId || ''), quantity = ref(viewArgs.quantity || 1)
watch([keyword, category, stage], ([keyword, category, stage]) => Object.assign(viewArgs, { keyword, category, stage }), { flush: 'sync' })
watch([skuId, pairSkuId, quantity], ([skuId, pairSkuId, quantity]) => Object.assign(viewArgs, { skuId, pairSkuId, quantity }), { flush: 'sync' })
function saveScroll(e) { viewArgs.scrollTop = e.detail.scrollTop }
const available = sku => sku.enabled && sku.stockStatus !== '缺货'
const minPrice = p => { const prices = (p.skus || []).filter(x => x.enabled).map(x => Number(x.price)); return prices.length ? Math.min(...prices) : p.smallPrice || 0 }
const sku = computed(() => product.value?.skus.find(x => x.id === skuId.value))
const pairSku = computed(() => bottom.value?.skus.find(x => x.id === pairSkuId.value))
const chosenPrice = computed(() => Number(sku.value?.price ?? minPrice(product.value || {})) + (bottom.value ? Number(pairSku.value?.price ?? minPrice(bottom.value)) : 0))
const canBuy = computed(() => sku.value && available(sku.value) && (!bottom.value || pairSku.value && available(pairSku.value)))
async function load(fn) { loading.value = true; error.value = ''; try { await fn() } catch (e) { error.value = e.message } finally { loading.value = false } }
function loadSchools() { return load(async () => { schools.value = await get('/public/schools', { keyword: keyword.value }) }) }
function loadProducts() {
  if (!s.school) { navigate('schools', {}, true); return }
  return load(async () => {
    const [rows, sets] = await Promise.all([get('/public/products', { schoolId: s.school.id, keyword: keyword.value, category: category.value === '全部' ? '' : category.value, stage: stage.value === '全部学段' ? '' : stage.value }), get('/public/bundles', { schoolId: s.school.id })])
    products.value = rows; bundles.value = sets
  })
}
function changeCategory(name) { category.value = name; viewArgs.scrollTop = 0; catalogScroll.value = 0; loadProducts() }
function changeStage(e) { stage.value = stages[Number(e.detail.value)]; viewArgs.scrollTop = 0; catalogScroll.value = 0; loadProducts() }
function loadDetail() { return load(async () => {
  if (s.route === 'bundle') {
    bundle.value = s.args.bundle
    if (!bundle.value) throw new Error('套装资料失效，请返回重新选择')
    const [top, pants] = await Promise.all([get('/public/products/' + bundle.value.topProductId, { schoolId: bundle.value.schoolId }), get('/public/products/' + bundle.value.bottomProductId, { schoolId: bundle.value.schoolId })])
    if (top.schoolId !== pants.schoolId || top.schoolId !== bundle.value.schoolId) throw new Error('套装所属学校不一致')
    product.value = top; bottom.value = pants
  } else product.value = await get('/public/products/' + s.args.id, { schoolId: s.args.schoolId || s.school?.id })
}) }
const bannerHeight = ref(190)
async function calcBannerHeight() {
  const banners = s.settings.homeBanners || []
  if (!banners.length) return
  try {
    const sys = uni.getSystemInfoSync()
    const w = (sys && sys.windowWidth) || 375
    const info = await new Promise((resolve, reject) => uni.getImageInfo({ src: imageURL(banners[0]), success: resolve, fail: reject }))
    const ratio = info && info.height ? info.height / info.width : 0
    if (ratio > 0) bannerHeight.value = Math.round(Math.min(320, Math.max(160, w * ratio)))
  } catch (_) {}
}
watch(() => s.settings.homeBanners, calcBannerHeight, { immediate: true })
function previewBanner(src) {
  const urls = (s.settings.homeBanners || []).map(b => imageURL(b))
  if (!urls.length) return
  uni.previewImage({ urls, current: imageURL(src) })
}
async function addCart() {
  if (!canBuy.value) return
  if (!Number.isInteger(Number(quantity.value)) || quantity.value < 1 || quantity.value > 99) { s.notice = '数量请输入1到99之间的整数'; return }
  if (!needAuth(s.route, s.args)) return
  const result = await action(() => post('/user/cart', { skuId: skuId.value, quantity: Number(quantity.value), ...(bundle.value ? { bundleId: bundle.value.id, pairSkuId: pairSkuId.value } : {}) }), '已加入购物车')
  if (result) refreshCount()
}
onMounted(async () => {
  if (viewRoute === 'schools') await loadSchools()
  else if (viewRoute === 'catalog') { const savedScroll = viewArgs.scrollTop || 0; await loadProducts(); await nextTick(); catalogScroll.value = savedScroll }
  else if (['detail', 'bundle'].includes(viewRoute)) await loadDetail()
})
</script>
