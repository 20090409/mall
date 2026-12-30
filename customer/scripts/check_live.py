"""Real H5 + MySQL-backed API checkout regression. Creates a named demo school;
always disables it afterward. Never publishes or changes the 16 source products.
Requires running backend 8088, H5 5174 and Python Playwright. Admin password comes
from MALL_ADMIN_PASSWORD, not from the repository. Screenshots are local artifacts.
"""
import argparse
import json
import os
from pathlib import Path
from time import time
from urllib.request import Request, urlopen
from playwright.sync_api import sync_playwright

parser = argparse.ArgumentParser()
parser.add_argument('--edge')
parser.add_argument('--url', default='http://127.0.0.1:5174/shop/')
parser.add_argument('--api', default='http://127.0.0.1:8088/api')
args = parser.parse_args()
password = os.environ['MALL_ADMIN_PASSWORD']
root = Path(__file__).resolve().parents[1]
artifacts = root / 'test-artifacts'
artifacts.mkdir(exist_ok=True)
admin_token = ''

def api(path, method='GET', body=None, token=None):
    headers = {'Content-Type': 'application/json'}
    if token: headers['Authorization'] = 'Bearer ' + token
    request = Request(args.api + path, data=json.dumps(body,ensure_ascii=False).encode() if body is not None else None, headers=headers, method=method)
    with urlopen(request, timeout=15) as response: result=json.load(response)
    assert result.get('code') == 1, result.get('msg')
    return result.get('data')

admin_token = api('/admin/auth/login','POST',dict(username='admin',password=password))['token']
school = api('/admin/schools','POST',dict(name='H5用户端联调学校-'+str(int(time())),region='联调测试',note='明确标识的自动联调数据，完成后停用，不属于真实业务',enabled=True,demo=True,sortOrder=999),admin_token)
try:
    products=[]
    for part, name, small, large, image in [('top','联调上衣',80,85,'/uploads/p01.jpg'),('bottom','联调裤子',50,55,'/uploads/p03.jpg')]:
        products.append(api('/admin/products','POST',dict(schoolId=school['id'],name=name,category='上衣' if part=='top' else '裤装',stage='小学',part=part,description='自动联调专用，非真实销售',imageUrls=[image],saleStatus='ON_SALE',sizeConfirmed=True,smallPrice=small,largePrice=large,skus=[dict(size='150',price=small,stockStatus='库存充足',enabled=True),dict(size='155',price=large,stockStatus='库存紧张',enabled=True),dict(size='160',price=large,stockStatus='缺货',enabled=True)]),admin_token))
    bundle=api('/admin/bundles','POST',dict(schoolId=school['id'],name='联调上下装套装',topProductId=products[0]['id'],bottomProductId=products[1]['id'],enabled=True),admin_token)
    with sync_playwright() as pw:
        browser=pw.chromium.launch(headless=True, **({'executable_path':args.edge} if args.edge else {}))
        context=browser.new_context(viewport=dict(width=375,height=812),device_scale_factor=1)
        page=context.new_page()
        errors=[]
        page.on('pageerror',lambda e:errors.append(str(e)))
        page.goto(args.url)
        page.locator('.home-promo').wait_for()
        page.locator('.bottom-nav .tab-button').nth(1).click()
        page.locator('.school-card').filter(has_text=school['name']).click()
        page.locator('.category-nav uni-button').filter(has_text='上衣').click()
        page.locator('.catalog-search input').fill('联调')
        page.locator('.catalog-search uni-button').click()
        page.locator('.product-row').filter(has_text='联调上衣').click()
        page.locator('.back-button').click()
        assert page.locator('.catalog-search input').input_value() == '联调'
        assert page.locator('.category-nav .selected').inner_text() == '上衣'
        page.locator('.product-row').filter(has_text='联调上衣').click()
        assert page.locator('.size-option').filter(has_text='160').get_attribute('disabled') is not None
        page.locator('.size-option').filter(has_text='150').click()
        page.locator('uni-button').filter(has_text='加入购物车').click()
        page.locator('uni-button').filter(has_text='开发一键登录').click()
        page.locator('.size-option').filter(has_text='150').wait_for()
        assert 'chosen' in page.locator('.size-option').filter(has_text='150').get_attribute('class'), 'Login should retain size selection'
        page.locator('uni-button').filter(has_text='加入购物车').click()
        page.locator('.purchase-bar .outline').click()
        page.locator('.compact uni-button').last.click()
        page.get_by_text('¥160',exact=True).first.wait_for()
        page.locator('.spec-button').click()
        page.locator('.sheet .size-option').filter(has_text='155').click()
        page.locator('.sheet .primary').click()
        page.get_by_text('¥170',exact=True).first.wait_for()
        page.locator('.bottom-nav .tab-button').nth(1).click()
        page.locator('.school-card').filter(has_text=school['name']).click()
        page.locator('.bundle-list .school-card').click()
        page.locator('.size-options').first.locator('.size-option').filter(has_text='150').click()
        page.locator('.size-options').last.locator('.size-option').filter(has_text='155').click()
        page.get_by_text('¥135',exact=True).wait_for()
        page.locator('uni-button').filter(has_text='加入购物车').click()
        page.locator('.purchase-bar .outline').click()
        page.locator('uni-button').filter(has_text='结算本校').click()
        page.locator('uni-button').filter(has_text='添加地址').click()
        page.locator('.page-title').filter(has_text='编辑地址').wait_for()
        page.wait_for_timeout(500)
        page.screenshot(path=artifacts/'live-address-form-375.png')
        page.locator('.form-field').filter(has_text='收货人').locator('input').fill('联调家长')
        page.locator('.form-field').filter(has_text='手机号码').locator('input').fill('13800000000')
        page.locator('.form-field').filter(has_text='所在地区').locator('input').fill('内蒙古 赤峰市 测试区')
        page.locator('.form-field').filter(has_text='详细地址').locator('textarea').fill('自动联调测试地址，不实际配送')
        page.locator('uni-button').filter(has_text='保存地址').click()
        page.get_by_text('联调家长 13800000000',exact=True).wait_for()
        page.screenshot(path=artifacts/'live-checkout-375.png')
        page.locator('uni-button').filter(has_text='提交订单').click()
        page.locator('uni-button').filter(has_text='模拟付款 ¥305').wait_for()
        page.screenshot(path=artifacts/'live-unpaid-375.png')
        page.locator('uni-button').filter(has_text='模拟付款 ¥305').click()
        page.locator('.uni-modal__btn_primary').click()
        page.get_by_text('商家正在准备校服',exact=True).wait_for()
        page.screenshot(path=artifacts/'live-paid-375.png')
        page.locator('.aftersale-link').first.click()
        page.locator('.option-row uni-button').filter(has_text='申请退款').click()
        page.locator('.form-field input').fill('5')
        page.locator('.form-field').filter(has_text='申请原因').locator('textarea').fill('H5真实API联调申请，非真实售后')
        page.locator('uni-button').filter(has_text='提交申请').click()
        page.get_by_text('退款申请',exact=True).wait_for()
        page.get_by_text('待处理',exact=True).wait_for()
        page.screenshot(path=artifacts/'live-aftersale-375.png')
        session=page.evaluate("JSON.parse(localStorage.getItem('xiaofu.customer.session'))")
        if isinstance(session,str): session=json.loads(session)
        if isinstance(session,dict) and 'data' in session: session=session['data']
        if isinstance(session,str): session=json.loads(session)
        user_token=session['token']
        real_orders=api('/user/orders',token=user_token)
        test_order=next(o for o in real_orders if o['schoolId']==school['id'])
        assert float(test_order['amount'])==305 and test_order['status']=='PAID'
        assert len(test_order['items'])==3
        assert not errors, errors
        (root.parent/'.runtime/customer-acceptance.json').write_text(json.dumps(dict(result='PASS',schoolId=school['id'],orderId=test_order['id'],orderNo=test_order['orderNo'],amount=305,status='PAID',itemCount=3,pageErrors=errors),ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        print('Live H5 test passed: real school/products, missing-stock guard, separate set sizes, cart SKU and quantity edit, address save, server total 305, database MOCK payment, refund request. Order:',test_order['orderNo'])
        browser.close()
finally:
    api('/admin/schools/'+school['id'],'PUT',{**school,'enabled':False},admin_token)
    print('QA school disabled:',school['id'])
