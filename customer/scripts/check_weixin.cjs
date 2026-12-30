const automator=require(require('node:path').resolve(__dirname,'../../.runtime/wechat-qa/node_modules/miniprogram-automator'))
const fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict')
const ROOT=path.resolve(__dirname,'../..'),BASE='http://127.0.0.1:8088/api'
const cfg=Object.fromEntries(fs.readFileSync(path.join(ROOT,'config/local.properties'),'utf8').split(/\r?\n/).filter(l=>l&&!l.startsWith('#')&&l.includes('=')).map(l=>[l.slice(0,l.indexOf('=')),l.slice(l.indexOf('=')+1)]))
let admin='',user='',school,mp,p,oldSession,oldDevice,oldSchool,newAddressId
const errors=[],checks=[]
const check=name=>{checks.push(name);console.log('PASS',name)}
async function api(route,method='GET',body,token=admin){
 const r=await fetch(BASE+route,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},body:body===undefined?undefined:JSON.stringify(body),signal:AbortSignal.timeout(15000)})
 const result=await r.json();assert.ok(r.ok&&result.code===1,route+': '+result.msg);return result.data
}
async function wait(fn){let result;for(let i=0;i<50;i++){result=await fn();if(result)return result;await p.waitFor(100)}throw Error('UI state did not appear')}
async function host(){return wait(()=>p.$('[u-i]'))}
async function find(selector,text,scope){scope=scope||await host();const rows=await scope.$$(selector);for(const row of rows){if((await row.text()).includes(text))return row}return null}
async function tap(selector,text,scope){const row=await wait(()=>find(selector,text,scope));await row.tap();await p.waitFor(150);return row}
async function title(name){await wait(async()=>{const t=await p.$('.page-title');return t&&(await t.text())===name})}
async function tab(index){const tabs=await p.$$('.tab-button');assert.equal(tabs.length,4);await tabs[index].tap();await p.waitFor(200)}
async function screenshot(name){await mp.screenshot({path:path.join(ROOT,'customer/test-artifacts','weixin-'+name+'.png')})}
async function fillField(label,value){const row=await find('.form-field',label);assert.ok(row,label);const input=await row.$('input')||await row.$('textarea');assert.ok(input,label);await input.input(value)}
;(async()=>{
 admin=(await api('/admin/auth/login','POST',{username:'admin',password:cfg['xiaofu.admin-password']},'')).token
 school=await api('/admin/schools','POST',{name:'微信小程序联调学校（测试）'+Date.now(),region:'模拟器联调',note:'本轮自动化验收专用，不用于真实销售',enabled:true,demo:true,sortOrder:999})
 const products=[]
 for(const [name,part,small,large,img] of [['小程序联调上衣','top',80,85,'p01'],['小程序联调裤子','bottom',50,55,'p03']]){
  products.push(await api('/admin/products','POST',{schoolId:school.id,name,category:part==='top'?'上衣':'裤装',stage:'小学',part,imageUrls:['/uploads/'+img+'.jpg'],saleStatus:'ON_SALE',sizeConfirmed:true,smallPrice:small,largePrice:large,description:'明确标识的微信模拟器测试商品',skus:[{size:'150',price:small,enabled:true,stockStatus:'库存充足'},{size:'155',price:large,enabled:true,stockStatus:'库存紧张'},{size:'160',price:large,enabled:true,stockStatus:'缺货'}]}))
 }
 await api('/admin/bundles','POST',{schoolId:school.id,name:'小程序联调套装',topProductId:products[0].id,bottomProductId:products[1].id,enabled:true})
 mp=await automator.connect({wsEndpoint:'ws://127.0.0.1:9420'})
 mp.on('exception',e=>errors.push(String(e).slice(0,500)))
 // Native confirmModal did not dismiss this simulator's dialog; use the
 // documented wx mock. Business/payment HTTP requests remain real.
 await mp.mockWxMethod('showModal',{confirm:true,cancel:false})
 await mp.reLaunch('/pages/index/index')
 for(let i=0;i<30;i++){
  try{p=await mp.currentPage();if(p&&await p.$('.tab-button'))break}catch{}
  await new Promise(resolve=>setTimeout(resolve,1000))
 }
 assert.ok(p&&await p.$('.tab-button'),'Simulator must finish compiling before the test')
 oldSession=await mp.callWxMethod('getStorageSync','xiaofu.customer.session')
 oldDevice=await mp.callWxMethod('getStorageSync','xiaofu.customer.device')
 oldSchool=await mp.callWxMethod('getStorageSync','xiaofu.customer.school')
 await tab(0);await title('首页');await screenshot('home')
 await tap('.home-promo','查看校服');await title('选择学校')
 await tap('.school-card',school.name);await title('校服分类')
 await tap('.category-nav button','上衣')
 const input=await (await host()).$('.catalog-search input');await input.input('小程序联调');await tap('.catalog-search button','搜索')
 await tap('.product-row','小程序联调上衣');await title('校服详情')
 await (await p.$('.back-button')).tap();await title('校服分类')
 assert.equal(await (await (await host()).$('.catalog-search input')).value(),'小程序联调')
 check('native school navigation and retained category/search')
 await tap('.product-row','小程序联调上衣')
 const unavailable=await find('.size-option','160');assert.equal(await unavailable.attribute('disabled'),'true')
 await tap('.size-option','150');await tap('.purchase-bar button','加入购物车')
 await p.waitFor(300)
 if((await (await p.$('.page-title')).text())==='账号登录'){
  await tap('button','开发一键登录');await title('校服详情')
  const selected=await find('.size-option','150');assert.ok((await selected.attribute('class')).includes('chosen'))
  await tap('.purchase-bar button','加入购物车')
 }
 check('native disabled-stock guard, login and retained size')
 const session=await mp.callWxMethod('getStorageSync','xiaofu.customer.session');user=session.token;assert.ok(user)
 await tap('.purchase-bar button','购物车');await title('购物车')
 let group=await find('.cart-group',school.name);assert.ok(group)
 await tap('.stepper button','＋',group)
 await wait(async()=>{const lines=await api('/user/cart','GET',undefined,user);return lines.some(x=>x.schoolId===school.id&&x.quantity===2&&Number(x.lineTotal)===160)})
 await tap('.spec-button','修改规格',await find('.cart-group',school.name))
 const sheet=await wait(async()=>(await host()).$('.sheet'));await tap('.size-option','155',sheet);await tap('button','保存规格',sheet)
 await wait(async()=>{const lines=await api('/user/cart','GET',undefined,user);return lines.some(x=>x.schoolId===school.id&&x.quantity===2&&x.size==='155'&&Number(x.lineTotal)===170)})
 check('native cart quantity and SKU editing use real API')
 await tab(1);await title('选择学校');await tap('.school-card',school.name)
 await tap('.bundle-list .school-card','小程序联调套装');await title('套装选购')
 const options=await (await host()).$$('.size-options');await tap('.size-option','150',options[0]);await tap('.size-option','155',options[1]);await tap('.purchase-bar button','加入购物车')
 await tap('.purchase-bar button','购物车');await title('购物车');group=await find('.cart-group',school.name);await tap('.group-checkout button','结算本校',group);await title('确认订单')
 const before=await api('/user/addresses','GET',undefined,user)
 if(before.length){await tap('button','管理收货地址');await title('收货地址');await tap('button','新增收货地址')}else await tap('button','添加地址')
 await title('编辑地址');await fillField('收货人','小程序联调家长');await fillField('手机号码','13800000000');await fillField('所在地区','内蒙古 赤峰市 测试区');await fillField('详细地址','模拟器验收地址，不用于真实配送');await tap('button','保存地址');
 await p.waitFor(350)
 newAddressId=(await api('/user/addresses','GET',undefined,user)).find(a=>!before.some(b=>b.id===a.id))?.id
 assert.ok(newAddressId)
 if((await (await p.$('.page-title')).text())==='收货地址'){await (await p.$('.back-button')).tap()}
 await title('确认订单');await screenshot('checkout')
 await tap('.purchase-bar button','提交订单');await title('订单详情')
 const pay=await wait(()=>find('.order-actions button','模拟付款 ¥305'));await pay.tap()
 await wait(async()=>{const order=(await api('/user/orders','GET',undefined,user)).find(o=>o.schoolId===school.id);return order?.status==='PAID'})
 let order=(await api('/user/orders','GET',undefined,user)).find(o=>o.schoolId===school.id)
 assert.equal(Number(order.amount),305);assert.equal(order.items.length,3)
 const stock=products.flatMap(p=>p.skus).map(s=>[s.id,s.stockStatus])
 await screenshot('paid-order');check('native independent set sizes, address, 305 order and database MOCK payment')
 const afterButtons=await (await host()).$$('.aftersale-link');await afterButtons[0].tap();await title('申请售后')
 await tap('.option-row button','申请退款');await fillField('申请退款金额','5');await fillField('申请原因','微信模拟器联调退款申请，不用于真实售后');await tap('button','提交申请');await title('售后记录')
 const after=(await api('/user/aftersales','GET',undefined,user)).find(a=>a.orderId===order.id);assert.ok(after);assert.equal(after.status,'REQUESTED')
 await api('/admin/aftersales/'+after.id+'/process','PUT',{status:'APPROVED',note:'模拟器验收同意'})
 await api('/admin/aftersales/'+after.id+'/process','PUT',{status:'COMPLETED',note:'模拟器验收完成',refundAmount:5})
 await api('/admin/orders/'+order.id+'/ship','POST',{trackingNo:'WEIXIN-SIMULATOR-QA',note:'不实际配送'})
 await (await p.$('.back-button')).tap();await title('首页');await tab(3);await title('我的');await tap('.menu-group button','我的订单');await title('我的订单')
 await tap('.order-card',school.name);await title('订单详情');await tap('.order-actions button','确认收货');await p.waitFor(300)
 order=await api('/admin/orders/'+order.id);assert.equal(order.status,'COMPLETED');assert.equal(Number(order.refundAmount),5)
 const stats=await api('/admin/statistics/summary?schoolId='+school.id);assert.equal(Number(stats.todayAmount),305);assert.equal(Number(stats.todayRefund),5)
 const current=await api('/admin/products?schoolId='+school.id)
 assert.deepEqual(current.flatMap(p=>p.skus).map(s=>[s.id,s.stockStatus]).sort(),stock.sort())
 assert.deepEqual(errors,[])
 check('native refund application and receipt confirmation; 305/5 ledger and manual stock remain consistent')
 await screenshot('completed-order')
 fs.writeFileSync(path.join(ROOT,'.runtime/weixin-simulator-acceptance.json'),JSON.stringify({result:'PASS',simulatorVerified:true,deviceVerified:false,modalConfirmation:'SDK_MOCK_CONFIRM',businessApi:'REAL_MYSQL',checks,schoolId:school.id,orderId:order.id,orderNo:order.orderNo,amount:305,refund:5,status:'COMPLETED',pageErrors:errors},null,2)+'\n')
 console.log('Native WeChat simulator acceptance passed.')
})().catch(async e=>{
 console.error('FAIL:',e.stack)
 if(mp)try{await screenshot('failure')}catch{}
 process.exitCode=1
}).finally(async()=>{
 if(school)try{await api('/admin/schools/'+school.id,'PUT',{...school,enabled:false});console.log('QA school disabled:',school.id);fs.writeFileSync(path.join(ROOT,'.runtime/weixin-qa-scope.json'),JSON.stringify({schoolId:school.id,name:school.name})+'\n')}catch(e){console.error('QA cleanup:',e.message)}
 if(newAddressId&&user)try{await api('/user/addresses/'+newAddressId,'DELETE',undefined,user)}catch{}
 if(mp){
  try{await (await p.$('.back-button'))?.tap();const tabs=await p.$$('.tab-button');if(tabs.length)await tabs[0].tap()}catch{}
  await mp.restoreWxMethod('showModal')
  await mp.disconnect()
 }
})
