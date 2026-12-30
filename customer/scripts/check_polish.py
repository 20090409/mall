"""Read-only visual acceptance against the real local mall API.

No routes are fulfilled with fixture data. No account, cart, order, catalogue or
database writes are permitted. Missing-stock interaction is exercised only when
the public catalogue already contains an unavailable SKU; the separate fixture
suite covers that case otherwise. Screenshots are evidence of the actual UI.
"""
import argparse
import json
from datetime import datetime, timezone
from pathlib import Path
from urllib.request import urlopen

from playwright.sync_api import expect, sync_playwright


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--url', default='http://127.0.0.1:5174/shop/')
    parser.add_argument('--api', default='http://127.0.0.1:8088/api')
    parser.add_argument('--edge', default=r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe')
    parser.add_argument('--prefix', default='polish')
    parser.add_argument('--widths', default='375,320,430')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    artifacts = root / 'test-artifacts'
    artifacts.mkdir(exist_ok=True)

    def public(path):
        with urlopen(args.api.rstrip('/') + path, timeout=15) as response:
            result = json.load(response)
        assert result.get('code') == 1, result.get('msg')
        return result['data']

    schools = public('/public/schools')
    school = next(s for s in schools if s['id'] == 's01')
    products = public('/public/products?schoolId=s01')
    product = next(p for p in products if p['id'] == 'p01')
    assert len(products) == 16, 'Expected the 16 real source products'
    assert {s['size']: float(s['price']) for s in product['skus']}['150'] == 80
    assert {s['size']: float(s['price']) for s in product['skus']}['155'] == 85
    unavailable = next((p for p in products if any(not s['enabled'] or s['stockStatus'] == '缺货' for s in p['skus'])), None)
    report = dict(result='RUNNING', dataSource='REAL_LOCAL_API', databaseWrites=0,
                  url=args.url, timestamp=datetime.now(timezone.utc).isoformat(), widths=[], screenshots=[],
                  stockGuard='NOT_EXERCISED_NO_UNAVAILABLE_PUBLIC_SKU', pageErrors=[], imageErrors=[], blockedWrites=[])

    with sync_playwright() as pw:
        browser = pw.chromium.launch(headless=True, executable_path=args.edge)
        try:
            for width in map(int, args.widths.split(',')):
                context = browser.new_context(viewport=dict(width=width, height=812), device_scale_factor=1,
                                              reduced_motion='reduce')
                page = context.new_page()
                page.on('pageerror', lambda error: report['pageErrors'].append(str(error)))
                page.on('response', lambda response: report['imageErrors'].append(dict(status=response.status, url=response.url))
                        if response.request.resource_type == 'image' and response.status >= 400 else None)

                def guard(route):
                    request = route.request
                    if '/api/' in request.url and request.method != 'GET':
                        report['blockedWrites'].append(dict(method=request.method, url=request.url))
                        route.abort()
                    else:
                        route.continue_()

                page.route('**/api/**', guard)

                def layout(name, tabs=True):
                    page.wait_for_timeout(200)
                    page.wait_for_function('''() => [...document.querySelectorAll('img[src]')]
                        .filter(e => e.getAttribute('src'))
                        .every(e => e.complete && e.naturalWidth > 0)''', timeout=7000)
                    app = page.locator('.mall-app').bounding_box()
                    assert app and app['height'] <= 812.5, (name, app)
                    assert app['width'] <= width + .5, (name, app)
                    assert page.locator('body').evaluate('(e) => e.scrollWidth') <= width + 1, name
                    # Body width alone can conceal overflowing descendants behind
                    # overflow:hidden. Check visible interactive/content boxes too.
                    overflow = page.locator('.mall-app').evaluate('''(app) => {
                        const frame = app.getBoundingClientRect();
                        return [...app.querySelectorAll('.mall-button,.product-name,.section-title,.select-control,input')]
                          .filter(e => e.getClientRects().length && getComputedStyle(e).visibility !== 'hidden')
                          .filter(e => { const r=e.getBoundingClientRect(); return r.width && (r.left < frame.left-1 || r.right > frame.right+1) })
                          .map(e => ({cls:e.className,text:e.textContent.slice(0,60)}));
                    }''')
                    assert not overflow, (name, overflow)
                    if tabs:
                        nav = page.locator('.bottom-nav').bounding_box()
                        assert nav and nav['height'] >= 44 and nav['y'] + nav['height'] <= 812.5, (name, nav)
                        assert page.locator('.bottom-nav .tab-button').count() == 4
                    filename = f'{args.prefix}-{name}-{width}.png'
                    page.screenshot(path=artifacts / filename)
                    report['screenshots'].append(str(artifacts / filename))

                def go_school():
                    page.locator('.bottom-nav .tab-button').nth(1).click()
                    page.locator('.school-card').filter(has_text=school['name']).first.wait_for()
                    assert not page.locator('.catalog-view').count(), 'School selection must precede the catalogue'
                    return page.locator('.school-card').filter(has_text=school['name']).first

                page.goto(args.url, wait_until='networkidle')
                page.locator('.home-promo').wait_for()
                layout('home')
                go_school()
                layout('schools')
                page.locator('.school-card').filter(has_text=school['name']).first.click()
                page.locator('.product-row').filter(has_text=product['name']).wait_for()
                assert page.locator('.product-row').count() == len(products)
                layout('catalog')
                scroller = page.locator('.catalog-products .uni-scroll-view').last
                assert scroller.evaluate('(e) => e.scrollHeight > e.clientHeight + 1'), 'Catalogue must scroll inside the fixed phone frame'
                scroller.evaluate('(e) => {e.scrollTop=600;e.dispatchEvent(new Event("scroll"))}')
                page.wait_for_timeout(200)
                target = page.locator('.product-row').nth(7)
                target.scroll_into_view_if_needed()
                saved_scroll = scroller.evaluate('(e) => e.scrollTop')
                target.click()
                page.locator('.size-option').first.wait_for()
                page.locator('.back-button').click()
                page.locator('.product-row').nth(7).wait_for()
                page.wait_for_timeout(250)
                restored_scroll = page.locator('.catalog-products .uni-scroll-view').last.evaluate('(e) => e.scrollTop')
                assert abs(restored_scroll - saved_scroll) < 12, (saved_scroll, restored_scroll)
                # Also retain filters across detail/back without writing any data.
                page.locator('.category-nav .mall-button').filter(has_text='上衣').click()
                page.locator('.catalog-search input').fill('秋季')
                page.locator('.catalog-search .mall-button').click()
                page.locator('.product-row').filter(has_text=product['name']).click()
                sku150 = next(s for s in product['skus'] if s['size'] == '150')
                option150 = page.locator('.size-option').filter(has_text='150')
                if sku150['enabled'] and sku150['stockStatus'] != '缺货':
                    option150.click()
                    assert 'chosen' in (option150.get_attribute('class') or '')
                    assert page.locator('.detail-price').inner_text().strip() == '¥80'
                else:
                    # Preserve the actual operator's stock status. In this case
                    # the 150 price is checked from the real API above, while
                    # the UI must refuse to select that unavailable option.
                    assert option150.get_attribute('disabled') is not None
                    assert 'chosen' not in (option150.get_attribute('class') or '')
                page.locator('.size-option').filter(has_text='155').click()
                assert 'chosen' in (page.locator('.size-option').filter(has_text='155').get_attribute('class') or '')
                assert page.locator('.detail-price').inner_text().strip() == '¥85'
                layout('detail', tabs=False)
                detail_scroller = page.locator('.detail-scroll .uni-scroll-view').last
                detail_scroller.evaluate('(e) => {e.scrollTop=e.scrollHeight;e.dispatchEvent(new Event("scroll"))}')
                page.wait_for_timeout(150)
                qty = page.locator('.quantity-row').bounding_box()
                purchase = page.locator('.purchase-bar').bounding_box()
                assert qty and purchase and qty['y'] + qty['height'] <= purchase['y'] + 1, ('quantityCoveredByPurchaseBar', qty, purchase)
                page.locator('.quantity-row .stepper .mall-button').last.click()
                expect(page.locator('.quantity-row input')).to_have_value('2')
                page.locator('.quantity-row .stepper .mall-button').first.click()
                expect(page.locator('.quantity-row input')).to_have_value('1')
                layout('detail-bottom', tabs=False)
                page.locator('.back-button').click()
                page.locator('.catalog-search input').wait_for()
                assert page.locator('.catalog-search input').input_value() == '秋季'
                assert '上衣' in page.locator('.category-nav .selected').inner_text()
                if unavailable:
                    go_school().click()
                    page.locator('.product-row').filter(has_text=unavailable['name']).click()
                    page.locator('.size-option').first.wait_for()
                    for sku in unavailable['skus']:
                        if not sku['enabled'] or sku['stockStatus'] == '缺货':
                            option = page.locator('.size-option').filter(has_text=sku['size'])
                            assert option.get_attribute('disabled') is not None
                    report['stockGuard'] = 'PASS_REAL_PUBLIC_UNAVAILABLE_SKU'
                    page.locator('.back-button').click()
                page.locator('.bottom-nav .tab-button').nth(2).click()
                page.locator('.login-empty').wait_for()
                layout('cart-guest')
                page.locator('.bottom-nav .tab-button').nth(3).click()
                page.locator('.mine-page').wait_for()
                layout('mine-guest')
                report['widths'].append(dict(width=width, checks=['fixedFrame', 'noHorizontalOverflow', 'fourVisibleTabs',
                    'schoolFirst', 'sixteenRealProducts', 'internalCatalogueScroll', 'detailBackScrollRetained',
                    'detailBackFiltersRetained', 'size150Price80', 'size155Price85', 'detailQuantityAccessible',
                    'imagesAndIconsLoaded', 'guestCart', 'guestMine']))
                context.close()
            assert not report['pageErrors'], report['pageErrors']
            assert not report['imageErrors'], report['imageErrors']
            assert not report['blockedWrites'], report['blockedWrites']
            report['result'] = 'PASS'
        finally:
            browser.close()
            (artifacts / f'{args.prefix}-acceptance.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

    # These are contact sheets of our own test screenshots, never garment edits.
    try:
        from PIL import Image, ImageDraw
        for width in map(int, args.widths.split(',')):
            names = ['home', 'schools', 'catalog', 'detail', 'cart-guest', 'mine-guest']
            sheet = Image.new('RGB', (width * 3, 844 * 2), '#dce2e8')
            draw = ImageDraw.Draw(sheet)
            for i, name in enumerate(names):
                frame = Image.open(artifacts / f'{args.prefix}-{name}-{width}.png').convert('RGB')
                x, y = (i % 3) * width, (i // 3) * 844
                draw.text((x + 12, y + 8), f'{name} / {width}px', fill='#22314a')
                sheet.paste(frame, (x, y + 32))
            sheet.save(artifacts / f'{args.prefix}-contact-{width}.png')
    except ImportError:
        pass
    print(json.dumps(dict(result=report['result'], widths=[x['width'] for x in report['widths']],
                          dataSource=report['dataSource'], stockGuard=report['stockGuard'], databaseWrites=0), ensure_ascii=False))


if __name__ == '__main__':
    main()
