<template>
  <scroll-view class="mall-node mall-scroll-view page-scroll auth-ui" scroll-y>
    <view class="mall-node mall-view auth-page">
      <view class="mall-node mall-view auth-intro">
        <view class="mall-node mall-view auth-title">{{ s.settings.storeName }}</view>
        <text class="mall-node mall-text muted">登录后可查看购物车和订单</text>
      </view>
      <view class="mall-node mall-view auth-form-card">
        <view class="mall-node mall-view auth-tabs">
          <button class="mall-node mall-button" :class="{ selected: !register }" @click="register = false">账号登录</button>
          <button class="mall-node mall-button" :class="{ selected: register }" @click="register = true">注册账号</button>
        </view>
        <view class="mall-node mall-view form-field">
          <image class="mall-node mall-image auth-field-icon" mode="aspectFit" :src="uiIcon('user')" aria-hidden="true" />
          <text class="mall-node mall-text field-label">用户名</text>
          <input class="mall-node mall-input" v-model="username" maxlength="40" placeholder="请输入用户名" />
        </view>
        <view v-if="register" class="mall-node mall-view form-field">
          <image class="mall-node mall-image auth-field-icon" mode="aspectFit" :src="uiIcon('pencil')" aria-hidden="true" />
          <text class="mall-node mall-text field-label">昵称</text>
          <input class="mall-node mall-input" v-model="nickname" maxlength="30" placeholder="如：学生家长" />
        </view>
        <view class="mall-node mall-view form-field">
          <image class="mall-node mall-image auth-field-icon" mode="aspectFit" :src="uiIcon('lock')" aria-hidden="true" />
          <text class="mall-node mall-text field-label">密码</text>
          <input
            class="mall-node mall-input"
            v-model="password"
            :password="!showPassword"
            maxlength="72"
            placeholder="至少6位密码"
            confirm-type="done"
            @confirm="submit"
          />
          <button
            class="mall-node mall-button link-button password-toggle"
            :aria-label="showPassword ? '隐藏密码' : '显示密码'"
            @click="showPassword = !showPassword"
          >
            <image class="mall-node mall-image auth-field-icon" mode="aspectFit" :src="uiIcon(showPassword ? 'eyeSlash' : 'eye')" />
          </button>
        </view>
        <button class="mall-node mall-button primary full" :disabled="s.busy" @click="submit">
          {{ s.busy ? '正在提交…' : register ? '注册并登录' : '登录' }}
        </button>
      </view>
      <!-- #ifdef MP-WEIXIN -->
      <view class="mall-node mall-view wechat-login-block">
        <view class="mall-node mall-view login-divider">其他登录方式</view>
        <button class="mall-node mall-button wechat-button" :disabled="s.busy" @click="wechatLogin">
          <image class="mall-node mall-image menu-icon" :src="uiIcon('wechat')" mode="aspectFit" />
          微信一键登录
        </button>
      </view>
      <!-- #endif -->
      <view class="mall-node mall-view dev-login">
        <text class="mall-node mall-text dev-login-title">本地开发体验</text>
        <button class="mall-node mall-button outline full" :disabled="s.busy" @click="devLogin">开发一键登录</button>
        <text class="mall-node mall-text muted">模拟支付不会真实扣款。微信授权及真实支付尚未接入。</text>
      </view>
    </view>
  </scroll-view>
</template>
<script>
export default { options: { virtualHost: true, styleIsolation: 'apply-shared' } }
</script>
<script setup>
import { uiIcon } from '../ui'
import { ref } from 'vue'
import { post, saveSession } from '../api'
import { s, navigate, action, refreshCount, uid } from '../store'
const username = ref(''), password = ref(''), nickname = ref(''), register = ref(false), showPassword = ref(false)
async function login(path, data) {
  const result = await action(async () => saveSession(await post(path, data)))
  if (!result) return
  s.auth = result; const next = s.pending || { route: 'mine', args: {} }; s.pending = null
  navigate(next.route, next.args, true); refreshCount()
}
function submit() {
  if (!username.value.trim() || password.value.length < 6 || register.value && !nickname.value.trim()) { s.notice = '请填写用户名、至少6位密码；注册时还需昵称'; return }
  login('/user/auth/' + (register.value ? 'register' : 'login'), { username: username.value.trim(), password: password.value, ...(register.value ? { nickname: nickname.value.trim() } : {}) })
}
function devLogin() { let deviceId = uni.getStorageSync('xiaofu.customer.device'); if (!deviceId) { deviceId = 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => { const r = Math.floor(Math.random() * 16); return (c === 'x' ? r : (r & 3) | 8).toString(16) }); uni.setStorageSync('xiaofu.customer.device', deviceId) } login('/user/auth/dev-login', { deviceId, nickname: '校服家长' }) }
// #ifdef MP-WEIXIN
function wechatLogin() { if (s.busy) return; uni.login({ provider: 'weixin', success(res) { if (!res.code) { s.notice = '获取微信登录凭证失败'; return } login('/user/auth/wechat-login', { code: res.code }) }, fail() { s.notice = '微信登录失败，请重试' } }) }
// #endif
</script>
