"""Validate native WeChat build structure. This does not replace simulator/device QA."""
from pathlib import Path
import json
import re

ROOT=Path(__file__).resolve().parents[1]
OUTPUT=ROOT/'customer/dist/build/mp-weixin'
app=json.loads((OUTPUT/'app.json').read_text(encoding='utf-8-sig'))
project=json.loads((OUTPUT/'project.config.json').read_text(encoding='utf-8-sig'))
assert project['compileType']=='miniprogram'
checks=[]
for page in app['pages']:
    for suffix in ['.js','.json','.wxml']:
        assert (OUTPUT/(page+suffix)).is_file(),page+suffix
    data=json.loads((OUTPUT/(page+'.json')).read_text(encoding='utf-8-sig'))
    for component in data.get('usingComponents',{}).values():
        target=(OUTPUT/page).parent/component
        for suffix in ['.js','.json','.wxml']:
            assert Path(str(target)+suffix).is_file(),str(target)+suffix
checks.append('native app/page/component JS, JSON and WXML files exist')
for file in OUTPUT.rglob('*.js'):
    for name in re.findall(r'require\([\"\x27]([^\"\x27]+)[\"\x27]\)',file.read_text(encoding='utf-8')):
        if name.startswith('.'):
            target=file.parent/name
            assert target.exists() or Path(str(target)+'.js').exists(),str(target)
checks.append('all static relative JavaScript module dependencies resolve')
css=(OUTPUT/'app.wxss').read_text(encoding='utf-8')
assert '#xiaofu-customer' not in css and ':focus-visible' not in css
assert '.mall-button{' in css and '.promo-photos .mall-image{' in css
for file in (OUTPUT/'components').glob('*.js'):
    source=file.read_text(encoding='utf-8')
    assert 'virtualHost:!0' in source and 'styleIsolation:"apply-shared"' in source,file.name
checks.append('native shared class styles and virtual component hosts generated')
wxml=(OUTPUT/'pages/index/index.wxml').read_text(encoding='utf-8')
assert 'wx:for=' in wxml and 'wx:key=' in wxml
assert 'window.location' not in (OUTPUT/'api.js').read_text(encoding='utf-8')
checks.append('keyed native views and wx-target API module generated')
report=dict(result='PASS',scope='BUILD_ARTIFACT_ONLY',checks=checks,simulatorVerified=False,deviceVerified=False,appIdConfigured=project['appid']!='touristappid')
(ROOT/'.runtime/weixin-build-acceptance.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(report,ensure_ascii=False))
