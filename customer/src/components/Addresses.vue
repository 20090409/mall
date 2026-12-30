<template>
  <scroll-view class="mall-node mall-scroll-view page-scroll address-ui" scroll-y>
    <view class="mall-node mall-view page-pad" :class="{ 'address-list': s.route === 'addresses' }">
      <view v-if="!s.auth" class="mall-node mall-view empty">
        <view class="mall-node mall-view empty-illustration">
          <image class="mall-node mall-image empty-icon" :src="uiIcon('address')" mode="aspectFit" />
        </view>
        <text class="mall-node mall-text">请先登录后管理地址</text>
        <button class="mall-node mall-button primary" @click="needAuth(s.route, s.args)">去登录</button>
      </view>
      <view v-else-if="loading" class="mall-node mall-view empty">正在加载地址…</view>
      <view v-else-if="error" class="mall-node mall-view empty">
        <text class="mall-node mall-text">{{ error }}</text>
        <button class="mall-node mall-button outline" @click="load">重新加载</button>
      </view>
      <template v-else-if="s.route === 'addresses'">
        <button class="mall-node mall-button primary full address-add" @click="navigate('addressEdit')">新增收货地址</button>
        <view v-for="a in addresses" :key="a.id" class="mall-node mall-view address-card">
          <view class="mall-node mall-view address-person">
            <image class="mall-node mall-image address-pin" :src="uiIcon('address')" mode="aspectFit" />
            <view class="mall-node mall-view section-title">
              {{ a.recipient }}
              <text class="mall-node mall-text address-phone">{{ a.phone }}</text>
            </view>
          </view>
          <text class="mall-node mall-text address-detail">{{ a.region }} {{ a.detail }}</text>
          <view class="mall-node mall-view address-actions">
            <view class="mall-node mall-view grow address-default">
              <image v-if="a.isDefault" class="mall-node mall-image menu-chevron" :src="uiIcon('check')" mode="aspectFit" />
              <text class="mall-node mall-text muted" :class="{ 'default-address-tag': a.isDefault }">
                {{ a.isDefault ? '默认地址' : '' }}
              </text>
            </view>
            <view class="mall-node mall-view">
              <button class="mall-node mall-button link-button" @click="navigate('addressEdit', { id: a.id })">编辑</button>
              <button class="mall-node mall-button link-button danger" @click="deleteAddress(a)">删除</button>
            </view>
          </view>
        </view>
        <view v-if="!addresses.length" class="mall-node mall-view empty">
          <view class="mall-node mall-view empty-illustration">
            <image class="mall-node mall-image empty-icon" :src="uiIcon('address')" mode="aspectFit" />
          </view>
          <text class="mall-node mall-text">暂无收货地址，请添加</text>
        </view>
      </template>
      <template v-else>
        <view class="mall-node mall-view address-form-card">
          <view class="mall-node mall-view form-field">
            <text class="mall-node mall-text field-label">收货人</text>
            <input class="mall-node mall-input" v-model="form.recipient" maxlength="30" placeholder="请输入姓名" />
          </view>
          <view class="mall-node mall-view form-field">
            <text class="mall-node mall-text field-label">手机号码</text>
            <input class="mall-node mall-input" v-model="form.phone" type="number" maxlength="11" placeholder="11位手机号码" />
          </view>
          <view class="mall-node mall-view form-field">
            <text class="mall-node mall-text field-label">所在地区</text>
            <input class="mall-node mall-input" v-model="form.region" maxlength="100" placeholder="省 / 市 / 区县" />
          </view>
          <view class="mall-node mall-view form-field">
            <text class="mall-node mall-text field-label">详细地址</text>
            <textarea class="mall-node mall-textarea" v-model="form.detail" maxlength="200" placeholder="街道、小区、楼栋门牌号" />
          </view>
          <view class="mall-node mall-view switch-field">
            <text class="mall-node mall-text">设为默认地址</text>
            <switch
              class="mall-node mall-switch"
              :checked="form.isDefault"
              color="#1157B9"
              @change="form.isDefault = $event.detail.value"
            />
          </view>
          <button class="mall-node mall-button primary full spacer" :disabled="s.busy" @click="save">
            {{ s.busy ? '正在保存…' : '保存地址' }}
          </button>
        </view>
      </template>
    </view>
  </scroll-view>
</template>
<script>
export default { options: { virtualHost: true, styleIsolation: 'apply-shared' } }
</script>
<script setup>
import { uiIcon } from '../ui'
import { ref, reactive, onMounted } from 'vue'
import { get, post, put, remove } from '../api'
import { s, navigate, back, needAuth, action, confirm } from '../store'
const addresses = ref([]), loading = ref(false), error = ref('')
const form = reactive({ recipient: '', phone: '', region: '', detail: '', isDefault: false })
async function load() { if (!s.auth) return; loading.value = true; error.value = ''; try { addresses.value = await get('/user/addresses'); if (s.args.id) { const row = addresses.value.find(a => a.id === s.args.id); if (!row) throw new Error('地址不存在'); Object.assign(form, row) } } catch (e) { error.value = e.message } finally { loading.value = false } }
async function save() {
  if (!form.recipient.trim() || !/^1\d{10}$/.test(form.phone) || !form.region.trim() || !form.detail.trim()) { s.notice = '请填写收货人、正确手机号码、所在地区及详细地址'; return }
  const result = await action(() => s.args.id ? put('/user/addresses/' + s.args.id, form) : post('/user/addresses', form), '地址已保存')
  if (result) back()
}
async function deleteAddress(a) { if (!await confirm('删除此收货地址？', '删除')) return; await action(async () => { await remove('/user/addresses/' + a.id); await load() }, '地址已删除') }
onMounted(load)
</script>
