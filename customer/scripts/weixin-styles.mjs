// WeChat custom components accept class-based shared styles. Keep the web's
// scoped specificity while compiling the same design to native WXSS selectors.
const nativeTags = ['scroll-view', 'swiper-item', 'textarea', 'button', 'input', 'image', 'picker', 'switch', 'swiper', 'text', 'view']
export function weixinSelector(selector) {
  if (selector.includes(':focus-visible')) return null
  let result = selector.trim()
  if (result === '#xiaofu-customer') return '.mall-app'
  result = result.replace(/#xiaofu-customer\s*/g, '')
  result = result.replace(/(^|[\s>+~])\*(?=$|[\s:.#>+~])/g, '$1.mall-node')
  for (const tag of nativeTags) {
    result = result.replace(new RegExp('(^|[\\s>+~])(?:uni-)?' + tag + '(?=$|[\\s:.#\\[>+~])', 'g'), '$1.mall-' + tag)
  }
  return result
}
export function weixinStyles() {
  return {
    postcssPlugin: 'xiaofu-native-weixin-styles',
    Rule(rule) {
      if (process.env.UNI_PLATFORM !== 'mp-weixin') return
      const selectors = rule.selectors.map(weixinSelector).filter(Boolean)
      if (selectors.length) rule.selectors = [...new Set(selectors)]
      else rule.remove()
    }
  }
}
