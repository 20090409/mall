"""Capture and compare persisted catalogue/order/statistics across an owned server restart."""
import argparse
import hashlib
import json
from pathlib import Path
import requests

ROOT=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser()
parser.add_argument('--capture',action='store_true')
args=parser.parse_args()
config=dict(line.split('=',1) for line in (ROOT/'config/local.properties').read_text(encoding='utf-8').splitlines() if '=' in line and not line.startswith('#'))
BASE='http://127.0.0.1:8088/api'
token=requests.post(BASE+'/admin/auth/login',json=dict(username='admin',password=config['xiaofu.admin-password']),timeout=15).json()['data']['token']
def get(path):
    response=requests.get(BASE+path,headers={'Authorization':'Bearer '+token},timeout=15)
    value=response.json()
    assert response.ok and value['code']==1,value.get('msg')
    return value['data']
report=json.loads((ROOT/'.runtime/api-acceptance.json').read_text(encoding='utf-8'))
source=get('/admin/products?schoolId=s01')
assert len(source)==16 and all(p['saleStatus']=='DRAFT' for p in source)
liner=next(p for p in source if p['id']=='p11')
prices={s['size']:s['price'] for s in liner['skus']}
assert len(prices)==14 and prices['150']==210 and prices['155']==210 and prices['195']==250
order=get('/admin/orders/'+report['orderId'])
assert order['status']=='COMPLETED' and order['amount']==135 and order['refundAmount']==25
data=dict(source=sorted(source,key=lambda p:p['id']),order=order,stats=get('/admin/statistics/summary?schoolId='+report['schoolId']),imageHash=hashlib.sha256(requests.get('http://127.0.0.1:8088/uploads/p01.jpg',timeout=15).content).hexdigest())
path=ROOT/'.runtime/persistence-baseline.json'
if args.capture:
    path.write_text(json.dumps(data,ensure_ascii=False,sort_keys=True,indent=2)+'\n',encoding='utf-8')
    print('Captured persisted source catalogue, completed 135/25 order, statistics and original image hash.')
else:
    assert data==json.loads(path.read_text(encoding='utf-8')),'Persisted snapshot changed across restart'
    (ROOT/'.runtime/persistence-acceptance.json').write_text(json.dumps(dict(result='PASS',sourceProducts=16,linerPrices=14,orderId=order['id'],amount=135,refund=25,status='COMPLETED',imageUnchanged=True),ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print('PASS restart retains 16 source products, 14 liner prices, completed order, 135/25 amount/refund, statistics and image.')
