"""Run against the real local backend; creates an explicitly marked QA school/product and disables the school afterwards.
ADMIN_PASSWORD must be supplied by the local launch configuration. No real school data is changed.
"""
import base64, json, os, sys, time, urllib.request, re
from pathlib import Path
from playwright.sync_api import sync_playwright

ROOT=Path(__file__).resolve().parent
PASSWORD=os.environ['ADMIN_PASSWORD']
SCHOOL='管理端联调学校 '+str(int(time.time()))
token=''
school=None
def api(path, method='GET', body=None):
    headers={'Content-Type':'application/json'}
    if token: headers['Authorization']='Bearer '+token
    req=urllib.request.Request('http://127.0.0.1:8088/api'+path, data=json.dumps(body).encode() if body is not None else None, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=15) as response: result=json.load(response)
    assert result['code']==1, result
    return result.get('data')

def field(scope, label): return scope.locator('.el-form-item').filter(has=scope.page.locator('.el-form-item__label', has_text=label)).first
def choose(scope, label, option):
    field(scope,label).locator('.el-select').click()
    scope.page.locator('.el-select-dropdown:visible').get_by_text(option,exact=True).click()

with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe',headless=True)
    context=browser.new_context(viewport={'width':1366,'height':900},device_scale_factor=1)
    page=context.new_page(); errors=[]
    page.on('pageerror',lambda e: errors.append(str(e)))
    try:
        login=api('/admin/auth/login','POST',{'username':'admin','password':PASSWORD});token=login['token']
        page.goto(os.environ.get('ADMIN_URL','http://127.0.0.1:8088/admin/'))
        page.locator('.login-card input').nth(0).fill('admin');page.locator('.login-card input').nth(1).fill(PASSWORD)
        page.get_by_role('button',name='登录',exact=True).click();page.get_by_role('heading',name='经营概览',exact=True).wait_for()
        page.locator('.summary-grid .stat').first.wait_for();assert page.locator('.summary-grid .stat').count()==2
        page.screenshot(path=str(ROOT/'admin-overview.png'),full_page=True)
        page.get_by_role('button',name='校服管理',exact=True).click();page.get_by_role('button',name=re.compile('新增学校')).click()
        dialog=page.locator('.el-dialog:visible');field(dialog,'学校名称').locator('input').fill(SCHOOL);field(dialog,'地区').locator('input').fill('独立联调测试')
        dialog.get_by_role('button',name='保存学校',exact=True).click();dialog.wait_for(state='hidden')
        school=next(s for s in api('/admin/schools') if s['name']==SCHOOL)
        row=page.locator('.el-table__body tbody tr').filter(has_text=SCHOOL);row.get_by_role('button',name='管理校服',exact=True).click()
        page.get_by_role('heading',name=SCHOOL+'的校服',exact=True).wait_for();page.get_by_role('button',name=re.compile('新增校服')).click()
        form=page.locator('form.el-form').first;field(form,'校服名称').locator('input').fill('联调测试上衣（非真实商品）')
        png=base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jZ0kAAAAASUVORK5CYII=')
        page.locator('input[type=file]').set_input_files({'name':'qa-test.png','mimeType':'image/png','buffer':png})
        page.get_by_text('照片已上传，保存资料后生效',exact=True).wait_for()
        page.get_by_role('button',name='保存并设置尺码库存',exact=True).click();page.get_by_role('heading',name='尺码与库存',exact=True).wait_for()
        page.get_by_role('button',name=re.compile('新增尺码')).click();page.get_by_role('button',name=re.compile('新增尺码')).click()
        rows=page.locator('.stock-table .el-table__body tbody tr')
        for i,(size,price) in enumerate([('130','85'),('155','95')]):
            rows.nth(i).locator('input').nth(0).fill(size);rows.nth(i).locator('.el-input-number input').fill(price)
        page.get_by_text('我已核对该校服实际可售尺码、售价和库存状态',exact=True).click()
        page.get_by_role('button',name='保存尺码与库存',exact=True).click();page.get_by_text('尺码、售价与库存状态已保存',exact=True).wait_for()
        product=api('/admin/products?schoolId='+school['id'])[0];assert product['sizeConfirmed'] and len(product['skus'])==2
        assert [float(s['price']) for s in product['skus']]==[85,95]
        page.screenshot(path=str(ROOT/'admin-stock-saved.png'),full_page=True)
        page.get_by_role('button',name='返回该校校服',exact=True).last.click();page.get_by_role('button',name='编辑资料',exact=True).click()
        form=page.locator('form.el-form').first;choose(form,'适用学段','通用');choose(form,'上架状态','已上架')
        page.get_by_role('button',name='保存资料',exact=True).click();page.get_by_role('button',name='编辑资料',exact=True).wait_for()
        product=api('/admin/products?schoolId='+school['id'])[0];assert product['saleStatus']=='ON_SALE'
        for menu in ['套装管理','订单管理','售后管理','店铺设置','经营概览']:
            page.get_by_role('button',name=menu,exact=True).click();page.get_by_role('heading',name=menu,exact=True).wait_for()
        for width in [736,320]:
            page.set_viewport_size({'width':width,'height':900});page.screenshot(path=str(ROOT/f'admin-overview-{width}.png'),full_page=True)
            assert page.evaluate('document.documentElement.scrollWidth <= window.innerWidth'),f'horizontal overflow {width}'
        assert not errors, errors
        report={'result':'PASS','checks':['real login','school create','photo upload','product draft create','explicit SKU save','publish validation','six menus','320/736 responsive'],'schoolId':school['id'],'productId':product['id'],'pageErrors':errors}
        (ROOT.parents[1]/'.runtime/admin-acceptance.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        print(json.dumps(report,ensure_ascii=False))
    except Exception:
        page.screenshot(path=str(ROOT/'admin-failure.png'),full_page=True)
        print(page.locator('body').inner_text().encode('unicode_escape').decode())
        print(errors)
        raise
    finally:
        if school:
            school['enabled']=False;api('/admin/schools/'+school['id'],'PUT',school)
        context.close();browser.close()
