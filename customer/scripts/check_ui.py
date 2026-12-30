"""Browser UI regression using an explicit API fixture, not a production mock server.

Start `npm run dev:h5`, install Python playwright and its browser, then run this file.
The root project additionally tests the real MySQL-backed API. Fixtures never enter
the application build or database. Pass --edge PATH to use an installed Edge.
"""
import argparse
import json
from pathlib import Path
from urllib.parse import urlparse, parse_qs
from playwright.sync_api import sync_playwright

parser = argparse.ArgumentParser()
parser.add_argument('--edge')
parser.add_argument('--url', default='http://127.0.0.1:5174/shop/')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
artifacts = root / 'test-artifacts'
artifacts.mkdir(exist_ok=True)
schools = [dict(id='s01', name='赤峰二中国际实验学校', region='赤峰', enabled=True, demo=False), dict(id='s02', name='示例学校 A', region='演示', enabled=True, demo=True)]
products = [dict(id=f'p{i:02}', schoolId='s01', name='小学秋季上衣' if i == 1 else '校服裤子' if i == 2 else f'测试校服{i}', category='上衣' if i != 2 else '裤装', stage='小学', part='top' if i != 2 else 'bottom', imageUrls=[f'/uploads/p{min(i,2):02}.jpg'], saleStatus='ON_SALE', sizeConfirmed=True, smallPrice=80, largePrice=85, skus=[dict(id=f'sku{i}-150', productId=f'p{i:02}', size='150', price=80, stockStatus='库存充足', enabled=True),dict(id=f'sku{i}-155', productId=f'p{i:02}', size='155', price=85, stockStatus='库存紧张', enabled=True),dict(id=f'sku{i}-160', productId=f'p{i:02}', size='160', price=85, stockStatus='缺货', enabled=True)]) for i in range(1,17)]
cart = []
address = dict(id='a01', recipient='测试家长', phone='13800000000', region='内蒙古 赤峰市', detail='测试地址1号', isDefault=True)
orders = []
requests = []
visual_checks = []

def fixture(route):
    req = route.request
    url = urlparse(req.url)
    path = url.path.removeprefix('/api')
    query = parse_qs(url.query)
    body = json.loads(req.post_data or '{}')
    requests.append((req.method, path, body))
    data = None
    if path == '/public/settings': data = dict(storeName='校服商城', paymentMode='MOCK', notice='请先选择学校，再核对款式和尺码后选购。')
    elif path == '/public/schools': data = schools
    elif path == '/public/bundles': data = []
    elif path == '/public/products':
        data = products if query.get('schoolId') == ['s01'] else []
        for key in ['category','stage']:
            if key in query: data = [p for p in data if p[key] == query[key][0]]
        if 'keyword' in query: data = [p for p in data if query['keyword'][0] in p['name']]
    elif path.startswith('/public/products/'): data = next(p for p in products if p['id'] == path.split('/')[-1])
    elif path == '/user/auth/dev-login': data = dict(token='test-user-token',user=dict(id='u01',username='test',name='测试家长',role='USER'),paymentMode='MOCK')
    elif path == '/user/cart' and req.method == 'GET': data = cart
    elif path == '/user/cart' and req.method == 'POST':
        sku = next(s for p in products for s in p['skus'] if s['id'] == body['skuId'])
        p = next(p for p in products if p['id'] == sku['productId'])
        data = dict(id='c01',schoolId='s01',schoolName=schools[0]['name'],productId=p['id'],productName=p['name'],imageUrl=p['imageUrls'][0],skuId=sku['id'],size=sku['size'],unitPrice=sku['price'],quantity=body['quantity'],stockStatus=sku['stockStatus'],enabled=True,selected=True,mode='SINGLE',lineTotal=sku['price']*body['quantity'])
        cart.append(data)
    elif path.startswith('/user/cart/') and req.method == 'PUT':
        data = next(c for c in cart if c['id'] == path.split('/')[-1]); data.update(body); data['lineTotal'] = data['quantity'] * data['unitPrice']
    elif path == '/user/addresses': data = [address]
    elif path == '/user/orders' and req.method == 'POST':
        assert 'amount' not in body, 'client must not submit an amount'
        assert body['cartItemIds'] == ['c01'] and body['addressId'] == 'a01'
        data = dict(id='o01',orderNo='TEST0001',schoolId='s01',schoolName=schools[0]['name'],status='UNPAID',paymentMode='MOCK',amount=cart[0]['lineTotal'],refundAmount=0,createdAt='2026-12-02T12:00:00',consignee=address['recipient'],phone=address['phone'],address=address['region']+address['detail'],deliveryMethod=body['deliveryMethod'],items=[dict(id='i01',productId=cart[0]['productId'],productName=cart[0]['productName'],size=cart[0]['size'],quantity=cart[0]['quantity'],unitPrice=cart[0]['unitPrice'],imageUrl=cart[0]['imageUrl'])]);orders.append(data)
    elif path == '/user/orders/o01': data = orders[0]
    elif path == '/user/orders/o01/mock-pay': orders[0]['status'] = 'PAID';cart.clear();data=orders[0]
    elif path == '/user/orders': data = orders
    elif path == '/user/aftersales': data = []
    else:
        route.fulfill(status=404,content_type='application/json',body=json.dumps(dict(code=0,msg='Unexpected fixture path: '+path)))
        return
    route.fulfill(content_type='application/json',body=json.dumps(dict(code=1,msg=None,data=data),ensure_ascii=False))

with sync_playwright() as pw:
    browser = pw.chromium.launch(headless=True, **({'executable_path': args.edge} if args.edge else {}))
    context = browser.new_context(viewport=dict(width=375,height=812),device_scale_factor=1)
    page = context.new_page()
    errors=[]
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.on('console', lambda msg: print('Browser:', msg.type, msg.text, flush=True) if msg.type == 'error' else None)
    page.on('requestfailed', lambda req: print('Request failed:', req.url, req.failure, flush=True))
    # Intercept every API origin, including an explicitly configured backend
    # origin, so all writes stay in this test's in-memory fixture.
    page.route('**/api/**', fixture)
    def photo(route):
        path = root.parent / 'storage' / 'uploads' / urlparse(route.request.url).path.split('/')[-1]
        if path.exists(): route.fulfill(path=path,content_type='image/jpeg')
        else: route.fulfill(status=404)
    page.route('**/uploads/**',photo)

    def intersects(a, b):
        return (min(a['x'] + a['width'], b['x'] + b['width']) - max(a['x'], b['x']) > 1
                and min(a['y'] + a['height'], b['y'] + b['height']) - max(a['y'], b['y']) > 1)

    def commerce_layout(name):
        # Capture the steady UI after the normal add-to-cart feedback expires.
        page.get_by_text('已加入购物车',exact=True).wait_for(state='hidden',timeout=6000)
        for width in [320,375,430]:
            page.set_viewport_size(dict(width=width,height=812))
            page.wait_for_timeout(200)
            assert page.locator('.mall-app').evaluate('(e)=>e.getBoundingClientRect().height') <= 812.5
            assert page.locator('body').evaluate('(e)=>e.scrollWidth') <= width
            overflow = page.locator('.mall-app').evaluate('''(app) => {
                const frame = app.getBoundingClientRect();
                return [...app.querySelectorAll('.mall-button,.product-name,.section-title,input,.price')]
                  .filter(e => e.getClientRects().length && getComputedStyle(e).visibility !== 'hidden')
                  .filter(e => { const r=e.getBoundingClientRect(); return r.width && (r.left < frame.left-1 || r.right > frame.right+1) })
                  .map(e => ({cls:e.className,text:e.textContent.slice(0,60)}));
            }''')
            assert not overflow, (name,width,overflow)
            if name == 'cart':
                assert page.locator('.bottom-nav').is_visible()
                for row in page.locator('.cart-item').all():
                    price = row.locator('.item-bottom .price').bounding_box()
                    stepper = row.locator('.stepper').bounding_box()
                    assert price and stepper and not intersects(price,stepper), (name,width,price,stepper)
                    for button in row.locator('.stepper .mall-button').all():
                        assert button.bounding_box()['height'] >= 44, (name,width,'shortQuantityButton')
                for group in page.locator('.group-checkout').all():
                    price = group.locator('.price').bounding_box()
                    button = group.locator('.primary').bounding_box()
                    assert price and button and not intersects(price,button), (name,width,'checkoutButtonOverlapsPrice')
            else:
                for row in page.locator('.checkout-row').all():
                    description = row.locator(':scope > .mall-view').bounding_box()
                    price = row.locator(':scope > .mall-text').bounding_box()
                    assert description and price and not intersects(description,price), (name,width,'rowDescriptionOverlapsPrice')
                bar = page.locator('.purchase-bar')
                price = bar.locator('.price').bounding_box()
                button = bar.locator('.primary').bounding_box()
                assert price and button and not intersects(price,button), (name,width,'submitButtonOverlapsTotal')
                assert button['y'] + button['height'] <= 812.5
            page.screenshot(path=artifacts/f'fixture-polish-{name}-{width}.png')
            visual_checks.append(dict(page=name,width=width,result='PASS',dataSource='IN_MEMORY_API_FIXTURE'))
    page.goto(args.url)
    page.wait_for_timeout(1800)
    page.screenshot(path=artifacts/'initial.png')
    (artifacts/'initial.html').write_text(page.content(), encoding='utf-8')
    print('Initial URL:', page.url, 'errors:', errors, flush=True)
    print('Tab computed:', page.locator('.tab-button').first.evaluate('(e)=>{const s=getComputedStyle(e);return {display:s.display,alignItems:s.alignItems,direction:s.flexDirection,background:s.backgroundColor,padding:s.padding,color:s.color}}'), flush=True)
    if errors:
        page.screenshot(path=artifacts/'runtime-error.png')
        raise AssertionError(errors)
    page.locator('.home-promo .promo-title').wait_for()
    for width in [320,375,430]:
        page.set_viewport_size(dict(width=width,height=812))
        page.screenshot(path=artifacts/f'home-{width}.png')
        assert page.locator('.mall-app').evaluate('(e)=>e.getBoundingClientRect().height') <= 812
        assert page.locator('body').evaluate('(e)=>e.scrollWidth') <= width
        assert page.locator('.bottom-nav').is_visible()
    page.locator('.home-promo').click()
    page.locator('.school-card').filter(has_text='赤峰二中国际实验学校').click()
    page.get_by_text('小学秋季上衣',exact=True).wait_for()
    page.screenshot(path=artifacts/'catalog-430.png')
    assert page.locator('.product-row').count() == 16
    assert page.locator('.catalog-products .uni-scroll-view').last.evaluate('(e)=>e.scrollHeight > e.clientHeight')
    product_scroll=page.locator('.catalog-products .uni-scroll-view').last
    product_scroll.evaluate('(e)=>{e.scrollTop=700;e.dispatchEvent(new Event("scroll"))}')
    page.wait_for_timeout(150)
    page.locator('.product-row').nth(8).click()
    page.locator('.size-option').first.wait_for()
    page.locator('.back-button').click()
    page.locator('.product-row').nth(8).wait_for()
    page.wait_for_timeout(200)
    assert page.locator('.catalog-products .uni-scroll-view').last.evaluate('(e)=>e.scrollTop>400'), 'Back should retain catalogue scroll position'
    page.locator('.product-row').filter(has_text='小学秋季上衣').click()
    page.locator('.size-option').filter(has_text='160').wait_for()
    assert page.locator('.size-option').filter(has_text='160').get_attribute('disabled') is not None or 'disabled' in (page.locator('.size-option').filter(has_text='160').get_attribute('class') or '')
    page.locator('.size-option').filter(has_text='150').click()
    page.locator('uni-button').filter(has_text='加入购物车').click()
    page.locator('uni-button').filter(has_text='开发一键登录').click()
    page.locator('.size-option').filter(has_text='150').click()
    page.locator('uni-button').filter(has_text='加入购物车').click()
    page.locator('.purchase-bar .outline').click()
    page.get_by_text('结算本校',exact=True).wait_for()
    page.screenshot(path=artifacts/'cart-430.png')
    commerce_layout('cart')
    page.locator('uni-button').filter(has_text='结算本校').click()
    page.get_by_text('提交订单',exact=True).wait_for()
    page.screenshot(path=artifacts/'checkout-430.png')
    commerce_layout('checkout')
    # Leaving the confirmation page must never create an order or clear the
    # persisted cart. Cover repeated entry and a page reload, not just its badge.
    cart_before_back = json.loads(json.dumps(cart))
    checkout_request_count = len(requests)
    for _ in range(3):
        page.locator('.back-button').click()
        page.locator('.cart-item').wait_for()
        assert cart == cart_before_back, 'Returning before submission changed the persisted cart'
        assert page.locator('.cart-item').count() == 1
        assert page.locator('.cart-item .product-name').inner_text() == '小学秋季上衣'
        assert page.locator('.cart-item .spec-button').inner_text().startswith('150')
        assert page.locator('.cart-item .stepper').inner_text().split()[1] == '1'
        assert page.locator('.group-checkout .price').inner_text() == '¥80'
        assert page.locator('.cart-badge').inner_text() == '1'
        assert not [r for r in requests[checkout_request_count:] if r[0] != 'GET'], 'Back triggered an API write'
        assert not orders, 'An order was created before pressing submit'
        page.get_by_text('结算本校',exact=True).click()
        page.get_by_text('提交订单',exact=True).wait_for()
        assert page.locator('.checkout-row').count() == 1
    page.locator('.back-button').click()
    page.locator('.cart-item').wait_for()
    page.reload()
    page.locator('.tab-button').filter(has_text='购物车').click()
    page.locator('.cart-item').wait_for()
    assert cart == cart_before_back and not orders
    page.get_by_text('结算本校',exact=True).click()
    page.get_by_text('提交订单',exact=True).wait_for()
    page.locator('uni-button').filter(has_text='提交订单').click()
    page.get_by_text('模拟付款 ¥80',exact=True).wait_for()
    assert cart == cart_before_back and len(orders) == 1 and orders[0]['status'] == 'UNPAID'
    pending_request_count = len(requests)
    page.locator('.back-button').click()
    page.locator('.cart-item').wait_for()
    assert page.locator('.page-title').inner_text() == '购物车', 'Pending order back should return directly to the cart'
    assert page.locator('.cart-item .product-name').inner_text() == '小学秋季上衣'
    assert page.locator('.cart-item .spec-button').inner_text().startswith('150')
    assert page.locator('.group-checkout .price').inner_text() == '¥80'
    assert page.locator('.cart-badge').inner_text() == '1'
    assert cart == cart_before_back
    assert not [r for r in requests[pending_request_count:] if r[0] != 'GET'], 'Pending-order back triggered an API write'
    page.reload()
    page.locator('.tab-button').filter(has_text='购物车').click()
    page.locator('.cart-item').wait_for()
    assert cart == cart_before_back, 'Pending cart should survive a client reload'
    page.locator('.tab-button').filter(has_text='我的').click()
    page.locator('.order-menu-title').click()
    page.locator('.order-card').click()
    page.get_by_text('模拟付款 ¥80',exact=True).wait_for()
    page.locator('uni-button').filter(has_text='模拟付款 ¥80').click()
    page.locator('.uni-modal__btn_primary').click()
    page.get_by_text('商家正在准备校服',exact=True).wait_for()
    page.screenshot(path=artifacts/'paid-order-430.png')
    assert not cart and orders[0]['status'] == 'PAID'
    page.locator('.back-button').click()
    page.locator('.back-button').click()
    page.locator('.tab-button').filter(has_text='购物车').click()
    page.get_by_text('购物车还是空的',exact=True).wait_for()
    assert page.locator('.cart-badge').count() == 0, 'Paid cart badge should refresh immediately'
    assert len([r for r in requests if r[0]=='POST' and r[1]=='/user/orders'])==1
    assert not errors, errors
    (artifacts/'fixture-polish-acceptance.json').write_text(json.dumps(dict(result='PASS',dataSource='IN_MEMORY_API_FIXTURE',databaseWrites=0,checks=visual_checks,pageErrors=errors),ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    browser.close()
print('UI fixture smoke passed: mobile widths, SKU guard, confirmation back, pending-order back/reload preserves cart, payment clears cart and badge.')
