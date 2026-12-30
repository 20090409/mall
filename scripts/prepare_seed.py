"""Normalize the confirmed source price list; unknown sizes remain unset, not invented."""
from pathlib import Path
import json

ROOT=Path(__file__).resolve().parents[1]
CATALOG=ROOT/'seed/catalog-source.json'
source=json.loads(CATALOG.read_text(encoding='utf-8'))
if isinstance(source,dict):
    source=source.get('products',source.get('catalog',[]))
products=[]
for item in source:
    pid=item['id']
    images=[]
    files=sorted((ROOT/'storage/uploads').glob(pid+'-*.jpg'))
    if files:
        images=['/uploads/'+p.name for p in files]
    elif (ROOT/'storage/uploads'/(pid+'.jpg')).exists():
        images=['/uploads/'+pid+'.jpg']
    skus=[{'id':pid+'-'+str(size),'size':str(size),'price':value,'stockStatus':'缺货','enabled':False} for size,value in (item.get('priceBySize') or {}).items()]
    products.append({'id':pid,'schoolId':'s01','name':item['name'],'category':item['category'],'stage':item.get('stage') or '待确认','part':item['part'],'description':'由现有价格资料导入，实际可售尺码、库存及适用学段须在后台核对后上架。','imageUrls':images,'saleStatus':'DRAFT','sizeConfirmed':False,'smallPrice':item['smallPrice'],'largePrice':item['largePrice'],'skus':skus})
seed={'schools':[{'id':'s01','name':'赤峰二中国际实验学校','region':'赤峰','note':'首所资料学校，商品和价格已导入为草稿。','sortOrder':1,'enabled':True,'demo':False},{'id':'s02','name':'示例学校 A','region':'演示','note':'用于演示多校结构，暂无商品资料。','sortOrder':2,'enabled':True,'demo':True}], 'products':products,'bundles':[{'id':'b01','schoolId':'s01','name':'秋季上下装搭配','topProductId':'p01','bottomProductId':'p03','enabled':False}]}
output=ROOT/'backend/xiaofu-server/src/main/resources/catalog-seed.json'
output.parent.mkdir(parents=True,exist_ok=True)
output.write_text(json.dumps(seed,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print('Prepared',len(products),'draft products;',sum(len(p['skus']) for p in products),'disabled explicit-price sizes; no unconfirmed size ranges generated.')
