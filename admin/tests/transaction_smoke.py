"""Real API + isolated browser checks for shipping, refund and exchange. Uses only the marked admin QA school."""
import json, os, sys, uuid, urllib.request, urllib.parse
from pathlib import Path
sys.path.insert(0,r'C:\Users\冯尚斌\AppData\Local\Temp\codex-uniform-ui-qa-deps')
from playwright.sync_api import sync_playwright
PASSWORD=os.environ['ADMIN_PASSWORD'];ROOT=Path(__file__).resolve().parent
tokens={}
def api(path,method='GET',body=None,role='admin'):
    headers={'Content-Type':'application/json'}
    if role in tokens:headers['Authorization']='Bearer '+tokens[role]
    req=urllib.request.Request('http://127.0.0.1:8088/api'+path,data=json.dumps(body).encode() if body is not None else None,headers=headers,method=method)
    with urllib.request.urlopen(req,timeout=15) as response: result=json.load(response)
    assert result['code']==1,result
    return result.get('data')
tokens['admin']=api('/admin/auth/login','POST',{'username':'admin','password':PASSWORD})['token']
school=next(s for s in api('/admin/schools') if s['name'].startswith('管理端联调学校'))
school['enabled']=True;api('/admin/schools/'+school['id'],'PUT',school)
try:
    product=next(p for p in api('/admin/products?schoolId='+school['id']) if p['saleStatus']=='ON_SALE')
    skus={s['size']:s for s in product['skus']}
    tokens['user']=api('/user/auth/dev-login','POST',{'deviceId':str(uuid.uuid4()),'nickname':'管理端售后联调（测试）'},role='user')['token']
    address=api('/user/addresses','POST',{'recipient':'联调收货人（测试）','phone':'13800000000','region':'联调测试','detail':'非真实地址，仅本地验收','isDefault':True},role='user')
    def order():
        cart=api('/user/cart','POST',{'skuId':skus['130']['id'],'quantity':1},role='user')
        o=api('/user/orders','POST',{'cartItemIds':[cart['id']],'addressId':address['id'],'remark':'管理端验收，不实际发货','idempotencyKey':str(uuid.uuid4()),'deliveryMethod':'DELIVERY'},role='user')
        return api('/user/orders/'+o['id']+'/mock-pay','POST',{'idempotencyKey':str(uuid.uuid4())},role='user')
    refund_order=order();exchange_order=order()
    refund=api('/user/aftersales','POST',{'orderId':refund_order['id'],'orderItemId':refund_order['items'][0]['id'],'type':'REFUND','reason':'管理端退款联调（测试）','amount':10},role='user')
    exchange=api('/user/aftersales','POST',{'orderId':exchange_order['id'],'orderItemId':exchange_order['items'][0]['id'],'type':'EXCHANGE','reason':'管理端换码联调（测试）','targetSize':'155'},role='user')
    with sync_playwright() as p:
        browser=p.chromium.launch(executable_path=r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe',headless=True)
        context=browser.new_context(viewport={'width':1366,'height':900});page=context.new_page();errors=[]
        page.on('pageerror',lambda e:errors.append(str(e)))
        try:
            page.goto('http://127.0.0.1:5173/admin/');page.locator('.login-card input').nth(0).fill('admin');page.locator('.login-card input').nth(1).fill(PASSWORD);page.get_by_role('button',name='登录',exact=True).click();page.get_by_role('heading',name='经营概览',exact=True).wait_for()
            page.get_by_role('button',name='订单管理',exact=True).click();page.get_by_role('heading',name='订单管理',exact=True).wait_for()
            row=page.locator('.el-table__body tbody tr').filter(has_text=exchange_order['orderNo']);row.get_by_role('button',name='查看订单',exact=True).click()
            page.get_by_role('button',name='发货',exact=True).click();dialog=page.locator('.el-dialog:visible');dialog.locator('input').fill('QA-NO-REAL-SHIPMENT');dialog.locator('textarea').fill('管理端自动化验收，不实际发货');dialog.get_by_role('button',name='确认发货',exact=True).click();page.get_by_text('交付状态已更新',exact=True).wait_for();assert api('/admin/orders/'+exchange_order['id'])['status']=='SHIPPED'
            page.get_by_role('button',name='售后管理',exact=True).click();page.get_by_role('heading',name='售后管理',exact=True).wait_for()
            for application,button in [(refund,'完成退款'),(exchange,'完成换码')]:
                row=page.locator('.el-table__body tbody tr').filter(has_text=application['orderNo']);row.get_by_role('button',name='审核处理',exact=True).click();dialog=page.locator('.el-dialog:visible');dialog.locator('textarea').fill('管理端联调处理（测试）');dialog.get_by_role('button',name='同意申请',exact=True).click();dialog.get_by_role('button',name=button,exact=True).wait_for();dialog.get_by_role('button',name=button,exact=True).click();page.locator('.el-message-box').get_by_role('button',name='确认完成',exact=True).click();dialog.get_by_text('已完成',exact=False).wait_for();dialog.get_by_role('button',name='关闭',exact=True).click();dialog.wait_for(state='hidden')
            results=api('/admin/aftersales?schoolId='+school['id']);assert all(next(a for a in results if a['id']==x['id'])['status']=='COMPLETED' for x in [refund,exchange])
            assert float(api('/admin/orders/'+refund_order['id'])['refundAmount'])==10
            page.screenshot(path=str(ROOT/'admin-aftersales-completed.png'),full_page=True)
            page.evaluate("localStorage.setItem('xiaofu_admin_session',JSON.stringify({token:'invalid-test-token',user:{name:'测试'}}))")
            page.reload();page.get_by_role('heading',name='商家登录',exact=True).wait_for();assert not errors,errors
            print(json.dumps({'result':'PASS','checks':['real paid order shipping','refund approve/complete via UI','exchange approve/complete via UI','refund ledger persisted','401 returns login'],'refundId':refund['id'],'exchangeId':exchange['id']},ensure_ascii=False))
        except Exception:
            page.screenshot(path=str(ROOT/'admin-transaction-failure.png'),full_page=True);print(page.locator('body').inner_text().encode('unicode_escape').decode());print(errors);raise
        finally:context.close();browser.close()
finally:
    school['enabled']=False;api('/admin/schools/'+school['id'],'PUT',school)
