import { test } from 'node:test'
import assert from 'node:assert/strict'
import { weixinSelector } from './weixin-styles.mjs'

test('native components use class selectors without a page ID ancestor', () => {
  assert.equal(weixinSelector('#xiaofu-customer .category-nav button'), '.category-nav .mall-button')
  assert.equal(weixinSelector('#xiaofu-customer .promo-photos image'), '.promo-photos .mall-image')
  assert.equal(weixinSelector('#xiaofu-customer .info-row>text'), '.info-row>.mall-text')
})
test('root and universal rules retain their intended native targets', () => {
  assert.equal(weixinSelector('#xiaofu-customer'), '.mall-app')
  assert.equal(weixinSelector('#xiaofu-customer *'), '.mall-node')
  assert.equal(weixinSelector('#xiaofu-customer .primary'), '.primary')
})
test('browser-only keyboard pseudo classes are absent from native WXSS', () => {
  assert.equal(weixinSelector('#xiaofu-customer button:focus-visible'), null)
})
