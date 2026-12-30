"""Additional persisted date-boundary, upload and stale-cart acceptance checks."""
from __future__ import annotations
import base64
from datetime import datetime,timedelta,timezone
from decimal import Decimal
import json
from pathlib import Path
import secrets
import struct
import sys
import zlib
from urllib.parse import urlparse

import pymysql
import requests

ROOT=Path(__file__).resolve().parents[1]
BASE='http://127.0.0.1:8088'
config=dict(l.split('=',1) for l in (ROOT/'config/local.properties').read_text(encoding='utf-8').splitlines() if '=' in l and not l.startswith('#'))
record=json.loads((ROOT/'.runtime/api-acceptance.json').read_text(encoding='utf-8'))
checks=[];failures=[];school=None;tokens={}


def call(method,path,body=None,role='admin',ok=True):
    r=requests.request(method,BASE+path,json=body,headers={'Authorization':'Bearer '+tokens[role]} if role else {},timeout=15)
    value=r.json();accepted=r.ok and value.get('code')==1
    if ok:assert accepted,(method,path,r.status_code,value.get('msg'))
    else:assert not accepted,(method,path,'unexpected success')
    return value.get('data')


def check(name,condition):
    if condition:checks.append(name);print('PASS',name,flush=True)
    else:failures.append(name);print('FAIL',name,flush=True)


def png():
    def chunk(name,data):return struct.pack('!I',len(data))+name+data+struct.pack('!I',zlib.crc32(name+data)&0xffffffff)
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('!2I5B',1,1,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(b'\x00\x20\x50\x90'))+chunk(b'IEND',b'')


def main():
    global school
    tokens['admin']=call('POST','/api/admin/auth/login',{'username':'admin','password':config['xiaofu.admin-password']},None)['token']
    call('GET','/api/public/products/p01',role=None,ok=False)
    check('Public details require explicit school context',True)
    url=urlparse(config['spring.datasource.url'].removeprefix('jdbc:'))
    conn=pymysql.connect(host=url.hostname,port=url.port or 3306,user=config['spring.datasource.username'],password=config['spring.datasource.password'],database='xiaofu_mall',charset='utf8mb4',autocommit=True)
    original=None
    try:
        with conn.cursor() as cur:
            cur.execute('SELECT demo,name FROM school WHERE id=%s',(record['schoolId'],));row=cur.fetchone()
            assert row and row[0] and '联调' in row[1], 'Only acceptance school may be time-shifted'
            cur.execute('SELECT paid_at FROM payment_event WHERE order_id=%s AND school_id=%s',(record['orderId'],record['schoolId']));original=cur.fetchone()[0]
            last_month=(datetime.now(timezone(timedelta(hours=8))).date().replace(day=1)-timedelta(days=1))
            old=datetime.combine(last_month,datetime.min.time()).replace(hour=12)
            cur.execute('UPDATE payment_event SET paid_at=%s WHERE order_id=%s AND school_id=%s',(old,record['orderId'],record['schoolId']))
            cur.execute('UPDATE mall_order SET paid_at=%s WHERE id=%s AND school_id=%s',(old,record['orderId'],record['schoolId']))
            summary=call('GET','/api/admin/statistics/summary?schoolId='+record['schoolId'])
            check('Last-month payment excluded from current day/month',Decimal(str(summary['todayAmount']))==0 and Decimal(str(summary['monthAmount']))==0)
            check('Current refund stays on refund date, not original payment date',Decimal(str(summary['todayRefund']))==25 and Decimal(str(summary['monthRefund']))==25)
            trend=call('GET','/api/admin/statistics/trend?schoolId='+record['schoolId']+'&range=7')
            today_row=next(d for d in trend['days'] if d['date']==summary['date'])
            check('Refund-only day has negative net and zero gross',Decimal(str(today_row['amount']))==0 and Decimal(str(today_row['refundAmount']))==25 and Decimal(str(today_row['netAmount']))==-25)
            cur.execute('SELECT COUNT(*) FROM payment_event WHERE order_id=%s',(record['orderId'],));payments=cur.fetchone()[0]
            cur.execute('SELECT COUNT(*) FROM refund_event WHERE order_id=%s',(record['orderId'],));refunds=cur.fetchone()[0]
            check('Actual MySQL contains one payment and one refund event',payments==1 and refunds==1)
    finally:
        if original is not None:
            with conn.cursor() as cur:
                cur.execute('UPDATE payment_event SET paid_at=%s WHERE order_id=%s AND school_id=%s',(original,record['orderId'],record['schoolId']))
                cur.execute('UPDATE mall_order SET paid_at=%s WHERE id=%s AND school_id=%s',(original,record['orderId'],record['schoolId']))
        conn.close()
    headers={'Authorization':'Bearer '+tokens['admin']}
    good=requests.post(BASE+'/api/admin/uploads',files={'file':('acceptance.png',png(),'image/png')},headers=headers,timeout=20)
    assert good.ok and good.json().get('code')==1,good.text
    uploaded=good.json()['data']['url']
    image=requests.get(BASE+uploaded,timeout=15)
    check('Local image upload and public serving are byte-correct',image.ok and image.content==png())
    bad=requests.post(BASE+'/api/admin/uploads',files={'file':('fake.jpg',b'not an image','image/jpeg')},headers=headers,timeout=15)
    check('Image validation rejects renamed text',not bad.ok or bad.json().get('code')!=1)
    unauth=requests.post(BASE+'/api/admin/uploads',files={'file':('acceptance.png',png(),'image/png')},timeout=15)
    check('Unauthenticated image upload rejected',unauth.status_code==401)
    path=(ROOT/'storage/uploads'/uploaded.rsplit('/',1)[1]).resolve()
    assert path.parent==(ROOT/'storage/uploads').resolve()
    path.unlink()
    stamp=secrets.token_hex(6)
    tokens['user']=call('POST','/api/user/auth/dev-login',{'deviceId':'edge-acceptance-'+stamp,'nickname':'边界验收家长'},None)['token']
    school=call('POST','/api/admin/schools',{'name':'购物车边界验收学校（测试）'+stamp,'region':'测试','note':'smoke_edges.py 创建，结束停用','sortOrder':999,'enabled':True,'demo':True})
    sid=school['id']
    duplicate=requests.post(BASE+'/api/admin/schools',json={**school,'id':None},headers=headers,timeout=15)
    check('Duplicate school name rejected',not duplicate.ok or duplicate.json().get('code')!=1)
    p=call('POST','/api/admin/products',{'schoolId':sid,'name':'边界验收上衣（测试）','category':'上衣','stage':'通用','part':'top','imageUrls':['/uploads/p01.jpg'],'saleStatus':'DRAFT','sizeConfirmed':False,'smallPrice':80,'largePrice':85})
    p=call('PUT','/api/admin/products/'+p['id']+'/skus',{'sizeConfirmed':True,'skus':[{'size':'150','price':80,'stockStatus':'库存充足','enabled':True},{'size':'160','price':85,'stockStatus':'库存紧张','enabled':True}]})
    p=call('PUT','/api/admin/products/'+p['id'],{**p,'saleStatus':'ON_SALE'})
    sku=next(s for s in p['skus'] if s['size']=='150')
    cart=call('POST','/api/user/cart',{'skuId':sku['id'],'quantity':1},'user')
    call('PUT','/api/admin/products/'+p['id']+'/skus',{'sizeConfirmed':True,'skus':[s for s in p['skus'] if s['size']!='150']})
    stale=call('GET','/api/user/cart',role='user')[0]
    check('Removed SKU cart retains school/product snapshots',stale['schoolId']==sid and stale['productName']=='边界验收上衣（测试）' and stale['enabled'] is False)
    deselect=requests.put(BASE+'/api/user/cart/'+cart['id'],json={'selected':False},headers={'Authorization':'Bearer '+tokens['user']},timeout=15)
    check('Invalid cart item can still be deselected',deselect.ok and deselect.json().get('code')==1)
    call('DELETE','/api/user/cart/'+cart['id'],role='user')
    check('Invalid cart item can be removed',call('GET','/api/user/cart',role='user')==[])
    (ROOT/'.runtime/edge-acceptance.json').write_text(json.dumps({'checks':checks,'failures':failures,'time':datetime.now().isoformat()},ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    if failures:raise AssertionError('Failed: '+', '.join(failures))


if __name__=='__main__':
    try:main()
    finally:
        if school:
            try:call('PUT','/api/admin/schools/'+school['id'],{**school,'enabled':False})
            except Exception:print('QA school cleanup requires attention',school['id'],file=sys.stderr)
