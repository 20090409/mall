"""Check the packaged clients and fulfilment UI against explicitly recorded QA orders."""
import argparse
import json
from pathlib import Path
from urllib.parse import urljoin
import re
import requests
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument('--edge', required=True)
args = parser.parse_args()
BASE = 'http://127.0.0.1:8088'
config = dict(line.split('=', 1) for line in (ROOT/'config/local.properties').read_text(encoding='utf-8').splitlines() if '=' in line and not line.startswith('#'))
record = json.loads((ROOT/'.runtime/customer-acceptance.json').read_text(encoding='utf-8'))
checks = []
for client in ['admin', 'shop']:
    response = requests.get(BASE+'/'+client+'/', timeout=15)
    assert response.ok and 'html' in response.headers['Content-Type']
    assets = re.findall(r'(?:src|href)="([^\"]+\.(?:js|css))"', response.text)
    assert assets
    for asset in assets:
        assert requests.get(urljoin(response.url, asset), timeout=15).ok, asset
    checks.append(client+' packaged HTML/JS/CSS')
assert requests.get(BASE+'/uploads/p01.jpg',timeout=15).ok
checks.append('original local image')

token = requests.post(BASE+'/api/admin/auth/login',json=dict(username='admin',password=config['xiaofu.admin-password']),timeout=15).json()['data']['token']
def api(path):
    value=requests.get(BASE+'/api'+path,headers={'Authorization':'Bearer '+token},timeout=15).json()
    assert value['code']==1,value.get('msg')
    return value['data']

order = api('/admin/orders/'+record['orderId'])
assert order['schoolId']==record['schoolId'] and 'H5用户端联调学校-' in order['schoolName']
with sync_playwright() as pw:
    browser=pw.chromium.launch(headless=True,executable_path=args.edge)
    page=browser.new_page(viewport=dict(width=1366,height=900))
    errors=[]
    page.on('pageerror',lambda e:errors.append(str(e)))
    page.goto(BASE+'/admin/')
    page.locator('.login-card input').nth(0).fill('admin')
    page.locator('.login-card input').nth(1).fill(config['xiaofu.admin-password'])
    page.get_by_role('button',name='登录',exact=True).click()
    page.get_by_role('heading',name='经营概览',exact=True).wait_for()
    page.get_by_role('button',name='订单管理',exact=True).click()
    page.locator('.el-table__body tr').filter(has_text=record['orderNo']).get_by_role('button',name='查看订单',exact=True).click()
    page.get_by_role('heading',name='订单详情',exact=True).wait_for()
    if order['status']=='PAID':
        page.get_by_role('button',name='发货',exact=True).click()
        dialog=page.locator('.el-dialog:visible')
        dialog.locator('input').fill('LOCAL-QA-DELIVERY')
        dialog.locator('textarea').fill('自动联调，不实际配送')
        dialog.get_by_role('button',name='确认发货',exact=True).click()
        dialog.wait_for(state='hidden')
    assert api('/admin/orders/'+record['orderId'])['status']=='SHIPPED'
    checks.append('admin UI ships actual QA order')
    page.locator('#admin-back').click()
    page.get_by_role('heading',name='订单管理',exact=True).wait_for()
    checks.append('top back arrow returns to order list')
    page.get_by_role('button',name='售后管理',exact=True).click()
    page.locator('.el-table__body tr').filter(has_text=record['orderNo']).get_by_role('button',name='审核处理',exact=True).click()
    dialog=page.locator('.el-dialog:visible')
    dialog.get_by_role('button',name='同意申请',exact=True).click()
    dialog.get_by_role('button',name='完成退款',exact=True).click()
    page.locator('.el-message-box').get_by_role('button',name='确认完成',exact=True).click()
    dialog.get_by_text('已完成',exact=False).wait_for()
    after=next(a for a in api('/admin/aftersales') if a['orderId']==record['orderId'])
    assert after['status']=='COMPLETED' and float(after['amount'])==5
    stats=api('/admin/statistics/summary?schoolId='+record['schoolId'])
    assert float(stats['todayAmount'])==305 and float(stats['todayRefund'])==5
    checks.append('admin UI approves/completes refund, persisted statistics 305/5')
    page.screenshot(path=str(ROOT/'admin/tests/admin-refund-completed.png'))
    assert not errors,errors
    page.close()
    for width,height in [(320,812),(375,812),(430,812),(1366,900)]:
        page=browser.new_page(viewport=dict(width=width,height=height))
        page.goto(BASE+'/shop/')
        page.locator('.home-promo').wait_for()
        assert page.locator('.mall-app').evaluate('(e)=>e.getBoundingClientRect().height')<=min(height,820)
        assert page.evaluate('document.documentElement.scrollWidth<=window.innerWidth')
        page.locator('.bottom-nav').wait_for()
        page.screenshot(path=str(ROOT/f'customer/test-artifacts/deployed-home-{width}.png'))
        page.close()
    checks.append('packaged H5 fixed phone frame at 320/375/430/desktop widths')
    browser.close()
report=dict(result='PASS',checks=checks,orderId=record['orderId'],pageErrors=errors)
(ROOT/'.runtime/deployed-acceptance.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(report,ensure_ascii=False))
