"""Real-MySQL API acceptance. Creates labelled QA schools, then disables them; never edits source schools."""
from __future__ import annotations
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime
from decimal import Decimal
import json
from pathlib import Path
import secrets
import sys
import time

import requests

ROOT=Path(__file__).resolve().parents[1]
checks=[]
tokens={}
created_schools=[]


def props():
    return dict(line.split('=',1) for line in (ROOT/'config/local.properties').read_text(encoding='utf-8').splitlines() if '=' in line and not line.startswith('#'))


def request(method,path,body=None,role=None,ok=True):
    response=requests.request(method,BASE+path,json=body,headers={'Authorization':'Bearer '+tokens[role]} if role else {},timeout=20)
    try:
        value=response.json()
    except ValueError:
        raise AssertionError(f'{method} {path}: HTTP{response.status_code}, not JSON')
    accepted=response.ok and value.get('code')==1
    if ok:
        assert accepted,(method,path,response.status_code,value.get('msg'))
        return value.get('data')
    assert not accepted,('Unexpectedly accepted',method,path)
    return response.status_code,value.get('msg')


def check(name,condition=True):
    assert condition,name
    checks.append(name)
    print('PASS',name,flush=True)


def eq_money(actual,expected):
    return Decimal(str(actual))==Decimal(str(expected))


def admin_product(school,name,part,prices,image):
    product=request('POST','/api/admin/products',{'schoolId':school,'name':name,'category':'裤装' if part=='bottom' else '上衣','stage':'通用','part':part,'description':'联调测试商品，不代表真实可售规格。','imageUrls':[image],'saleStatus':'DRAFT','sizeConfirmed':False,'smallPrice':prices[0][1],'largePrice':prices[-1][1]},'admin')
    product=request('PUT','/api/admin/products/'+product['id']+'/skus',{'sizeConfirmed':True,'skus':[{'size':str(size),'price':price,'stockStatus':'库存充足','enabled':True} for size,price in prices]},'admin')
    product=request('PUT','/api/admin/products/'+product['id'],{**product,'saleStatus':'ON_SALE'},'admin')
    return product


def main():
    stamp=datetime.now().strftime('%Y%m%d%H%M%S')+secrets.token_hex(2)
    health=request('GET','/api/health')
    check('Backend health and explicit MOCK payment',health['paymentMode']=='MOCK')
    login=request('POST','/api/admin/auth/login',{'username':'admin','password':props()['xiaofu.admin-password']})
    tokens['admin']=login['token']
    request('GET','/api/admin/schools',ok=False)
    request('POST','/api/admin/auth/login',{'username':'admin','password':'invalid-password'},ok=False)
    for who in ['u1','u2']:
        user=request('POST','/api/user/auth/dev-login',{'deviceId':'acceptance-'+who+'-'+stamp,'nickname':'联调家长（测试）'})
        tokens[who]=user['token']
    request('GET','/api/admin/schools',role='u1',ok=False)
    check('Authentication and role isolation')
    source=request('GET','/api/admin/products?schoolId=s01',role='admin')
    check('Sixteen source products persist in local MySQL',len(source)==16)
    liner=next(p for p in source if p['id']=='p11')
    explicit={s['size']:s['price'] for s in liner['skus']}
    check('Independent liner prices retained',eq_money(explicit['150'],210) and eq_money(explicit['155'],210) and eq_money(explicit['195'],250))
    for name in ['联调验收学校（测试）','跨校验收学校（测试）']:
        school=request('POST','/api/admin/schools',{'name':name+stamp,'region':'联调','note':'由smoke_api.py创建，验收后停用。','sortOrder':999,'enabled':True,'demo':True},'admin')
        created_schools.append(school)
    sid=created_schools[0]['id'];other=created_schools[1]['id'];school_name=created_schools[0]['name']
    top=admin_product(sid,'联调上衣（测试）','top',[(150,80),(155,85),(160,85)],'/uploads/p01.jpg')
    bottom=admin_product(sid,'联调裤子（测试）','bottom',[(150,50),(160,55),(165,55)],'/uploads/p03.jpg')
    foreign=admin_product(other,'跨校上衣（测试）','top',[(150,20)],'/uploads/p01.jpg')
    sku=lambda p,size:next(s['id'] for s in p['skus'] if s['size']==str(size))
    public=request('GET','/api/public/products?schoolId='+sid)
    check('School product isolation and public published list',len(public)==2 and all(p['schoolId']==sid for p in public))
    request('GET','/api/public/products/'+top['id']+'?schoolId='+other,ok=False)
    request('PUT','/api/admin/products/'+top['id']+'/skus',{'sizeConfirmed':True,'skus':[{'size':'150','price':80,'stockStatus':'库存充足','enabled':True},{'size':'150','price':90,'stockStatus':'库存充足','enabled':True}]},'admin',False)
    request('PUT','/api/admin/products/'+top['id']+'/skus',{'sizeConfirmed':True,'skus':[{'size':'150','price':-1,'stockStatus':'库存充足','enabled':True}]},'admin',False)
    check('SKU validation rejects duplicate sizes and negative prices')
    bundle=request('POST','/api/admin/bundles',{'schoolId':sid,'name':'上下装联调套装','topProductId':top['id'],'bottomProductId':bottom['id'],'enabled':True},'admin')
    request('POST','/api/admin/bundles',{'schoolId':sid,'name':'非法跨校套装','topProductId':foreign['id'],'bottomProductId':bottom['id'],'enabled':True},'admin',False)
    request('POST','/api/user/cart',{'skuId':sku(top,150),'quantity':1,'bundleId':bundle['id'],'pairSkuId':sku(foreign,150)},'u1',False)
    check('Cross-school bundle/cart components rejected')
    address=request('POST','/api/user/addresses',{'recipient':'验收家长','phone':'13800000000','region':'测试地区','detail':'联调示例地址，不用于配送','isDefault':True},'u1')
    request('PUT','/api/user/addresses/'+address['id'],{'recipient':'越权修改','phone':'13800000000','region':'测试','detail':'测试地址','isDefault':True},'u2',False)
    check('User address ownership isolation')
    cart=request('POST','/api/user/cart',{'skuId':sku(top,150),'quantity':1,'bundleId':bundle['id'],'pairSkuId':sku(bottom,160)},'u1')
    check('Independent top/bottom sizes and exact sum',str(cart['size'])=='150' and str(cart['pairSize'])=='160' and eq_money(cart['lineTotal'],135))
    foreign_cart=request('POST','/api/user/cart',{'skuId':sku(foreign,150),'quantity':1},'u1')
    request('POST','/api/user/orders',{'cartItemIds':[cart['id'],foreign_cart['id']],'addressId':address['id'],'deliveryMethod':'PICKUP','idempotencyKey':'mixed-'+stamp},'u1',False)
    check('Mixed-school order rejected')
    body={'cartItemIds':[cart['id']],'addressId':address['id'],'deliveryMethod':'PICKUP','remark':'联调测试订单','idempotencyKey':'order-'+stamp,'amount':0.01}
    order=request('POST','/api/user/orders',body,'u1')
    repeated=request('POST','/api/user/orders',body,'u1')
    check('Server pricing and order submission idempotency',eq_money(order['amount'],135) and repeated['id']==order['id'])
    remaining=request('GET','/api/user/cart',role='u1')
    check('Checkout consumes only selected school cart lines',len(remaining)==1 and remaining[0]['schoolId']==other)
    request('GET','/api/user/orders/'+order['id'],role='u2',ok=False)
    request('POST','/api/user/orders/'+order['id']+'/mock-pay',{},'u2',False)
    check('Order/payment ownership isolation')
    before=request('GET','/api/admin/products?schoolId='+sid,role='admin')
    def pay(_):return request('POST','/api/user/orders/'+order['id']+'/mock-pay',{'idempotencyKey':'payment-'+stamp},'u1')
    with ThreadPoolExecutor(max_workers=6) as pool:
        results=list(pool.map(pay,range(6)))
    check('Concurrent mock payment records exactly one paid order',all(result['status']=='PAID' for result in results))
    stats=request('GET','/api/admin/statistics/summary?schoolId='+sid,role='admin')
    check('Today/month revenue from persisted successful payment',eq_money(stats['todayAmount'],135) and eq_money(stats['monthAmount'],135) and stats['todayOrderCount']==1 and stats['monthOrderCount']==1)
    request('POST','/api/user/orders/'+order['id']+'/cancel',{},'u1',False)
    request('POST','/api/user/orders/'+order['id']+'/complete',{},'u1',False)
    check('Illegal order status transitions rejected')
    renamed={**created_schools[0],'name':'改名后的联调学校'+stamp}
    request('PUT','/api/admin/schools/'+sid,renamed,'admin')
    changed={**top,'name':'改名后的测试上衣','saleStatus':'ON_SALE'}
    request('PUT','/api/admin/products/'+top['id'],changed,'admin')
    changed_skus=[{**s,'price':999} for s in top['skus']]
    request('PUT','/api/admin/products/'+top['id']+'/skus',{'sizeConfirmed':True,'skus':changed_skus},'admin')
    frozen=request('GET','/api/user/orders/'+order['id'],role='u1')
    check('School/product/price order snapshots stay frozen',frozen['schoolName']==school_name and eq_money(frozen['amount'],135) and any(i['productName']=='联调上衣（测试）' and eq_money(i['unitPrice'],80) for i in frozen['items']))
    request('POST','/api/admin/orders/'+order['id']+'/ship',{'trackingNo':'LOCAL-TEST-'+stamp,'note':'仅用于本地联调'},'admin')
    completed=request('POST','/api/user/orders/'+order['id']+'/complete',{},'u1')
    check('Admin shipment and user completion workflow',completed['status']=='COMPLETED')
    item=next(i for i in frozen['items'] if i['productId']==top['id'])
    request('POST','/api/user/aftersales',{'orderId':order['id'],'orderItemId':item['id'],'type':'REFUND','reason':'联调','amount':1000},'u1',False)
    after=request('POST','/api/user/aftersales',{'orderId':order['id'],'orderItemId':item['id'],'type':'REFUND','reason':'本地部分退款验收','amount':25},'u1')
    request('PUT','/api/admin/aftersales/'+after['id']+'/process',{'status':'APPROVED','note':'验收同意'},'admin')
    done=request('PUT','/api/admin/aftersales/'+after['id']+'/process',{'status':'COMPLETED','note':'模拟退款完成','refundAmount':25},'admin')
    # Repeating completion may be an explicit rejection or the same result; it must never add another event.
    response=requests.put(BASE+'/api/admin/aftersales/'+after['id']+'/process',json={'status':'COMPLETED','note':'重试','refundAmount':25},headers={'Authorization':'Bearer '+tokens['admin']},timeout=20)
    stats=request('GET','/api/admin/statistics/summary?schoolId='+sid,role='admin')
    check('Partial refund is capped, separate and idempotent',done['status']=='COMPLETED' and eq_money(stats['todayRefund'],25))
    for interval,count in [('7',7),('30',30),('month',datetime.now().day)]:
        trend=request('GET','/api/admin/statistics/trend?schoolId='+sid+'&range='+interval,role='admin')
        check('Trend '+interval+' zero fills and matches totals',len(trend['days'])==count and sum(Decimal(str(d['amount'])) for d in trend['days'])==Decimal('135') and eq_money(trend['refundAmount'],25) and eq_money(trend['netAmount'],110))
    owned_after=request('GET','/api/user/aftersales',role='u2')
    check('Aftersale user isolation',all(a['id']!=after['id'] for a in owned_after))
    # Inventory statuses remain manual across checkout, payment, shipment, completion and refund.
    after_products=request('GET','/api/admin/products?schoolId='+sid,role='admin')
    statuses=lambda values:{s['id']:s['stockStatus'] for product in values for s in product['skus']}
    check('Transactions never mutate stock states',statuses(before)==statuses(after_products))
    report={'time':datetime.now().isoformat(),'baseUrl':BASE,'checks':checks,'schoolId':sid,'orderId':order['id'],'orderNo':order['orderNo'],'expectedAmount':135,'expectedRefund':25,'paymentMode':'MOCK','sourceProducts':len(source),'notes':'Only labelled QA schools/products/orders created. QA schools are disabled at exit; source catalog remains untouched.'}
    (ROOT/'.runtime/api-acceptance.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print('Acceptance checks:',len(checks))


if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--base',default='http://127.0.0.1:8088');BASE=parser.parse_args().base.rstrip('/')
    try:
        main()
    finally:
        for school in created_schools:
            try:request('PUT','/api/admin/schools/'+school['id'],{**school,'enabled':False},'admin')
            except Exception:print('QA school cleanup requires attention:',school['id'],file=sys.stderr)
