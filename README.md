# 多学校校服商城

独立校服商城工程，后端沿用苍穹外卖的 Maven 三模块和 Controller → Service → Mapper 分层。管理端 Vue 2 + Element UI，用户端 uni-app Vue 3 共用 H5 与微信小程序源码。本地数据库 MySQL 8，图片存本地文件夹。

**实际使用方式：Java后端用IDEA打开backend/pom.xml，管理端用浏览器，客户端用微信开发者工具导入customer/dist/build/mp-weixin。** `/shop/`是浏览器预览入口。详细步骤见 [三端打开和运行说明](docs/START_HERE.md)。

客户端已统一更新首页、学校、校服列表、详情、购物车、订单与账号页面的视觉样式；手机保持固定视口和内部滚动。设计及H5/微信模拟器验收见 [客户端界面更新记录](docs/CUSTOMER_UI_2026-12-02.md)。

## 本机启动

环境：JDK 17或21、Maven 3.8+、Node 20+、MySQL 8、Python 3.10+。本机已有这些环境。

```powershell
cd E:\lingjie-xiaofu\mall
python -m pip install -r scripts\requirements.txt
python scripts\init_local.py
powershell -ExecutionPolicy Bypass -File scripts\build.ps1
powershell -ExecutionPolicy Bypass -File scripts\start.ps1
```

构建后两端由一个后端进程提供，同源访问：

- 管理端：http://127.0.0.1:8088/admin/
- 用户端：http://127.0.0.1:8088/shop/
- 健康检查：http://127.0.0.1:8088/api/health

开发管理员初始账号 `admin`，初始密码 `Admin12345!`。可在首次初始化前设置 `XA_ADMIN_PASSWORD`；数据库已有账号后启动不会重设密码。开发环境可用用户端“开发一键登录”，也提供普通账号注册/登录。真实用户数据按登录账号隔离。

停止本项目：

```powershell
powershell -File scripts\stop.ps1
```

停止脚本只处理本项目记录且通过命令行路径校验的 Java 进程，不停止苍穹外卖或其他服务。

## 开发运行

后端启动后，两端可分别热更新：

```powershell
cd admin
npm ci
npm run dev
# http://127.0.0.1:5173/admin/

cd ..\customer
npm ci
npm run dev:h5
# http://127.0.0.1:5174/shop/
```

前端开发服务将 `/api` 和 `/uploads` 代理至后端8088。后端单独构建运行：

```powershell
cd E:\lingjie-xiaofu\mall\backend
mvn package
java -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai -jar xiaofu-server\target\xiaofu-server-1.0.0.jar --spring.config.additional-location=file:E:/lingjie-xiaofu/mall/config/local.properties
```

前端编译产物通过 `scripts/build.ps1` 复制进后端 static/admin 和 static/shop，再打包为可运行 JAR。微信小程序优先执行 `powershell -File scripts/build-weixin.ps1`，会生成本地导入配置；产物位于 `customer/dist/build/mp-weixin`。`scripts/open-wechat.ps1 -SkipBuild` 可调用本机微信开发者工具打开项目，需工具服务端口开启。

## 功能与使用顺序

1. **经营概览**：今日、本月营业额和支付订单数，按校筛选，最近7天、30天、本月按日趋势；退款单列，净收等于支付减退款。金额来自数据库支付/退款事件，无随机图表数据。
2. **校服管理**：先选择学校，再查看该校全部校服；可新增、编辑、停用学校。商品行只有“编辑资料”“尺码与库存”两个主要入口，支持本地图片上传。规格需点击保存，库存只选择库存充足/库存紧张/缺货，不维护数量。
3. **套装管理**：同校上装、下装分别配置，购买时两个尺码独立选择，价格相加。
4. **订单管理**：订单与明细快照、取消未付款、已付款发货、用户确认收货；用户只能操作本人订单。
5. **售后管理**：退款或换码申请、审核同意/拒绝及完成处理；模拟退款记入独立退款事件，校验可退额度，不改变库存状态。
6. **店铺设置**：店名、选购提醒、联系方式、交付及售后说明。
7. **用户端**：宣传首页→校服栏选学校→本校分类列表；左侧分类、右侧逐条商品、学段及搜索。详情读真实SKU；购物车按学校分组，每校分别结算；地址、账号、订单、售后记录持久化。

## 当前商品与后续维护

2026-12-02，本地实例已按用户要求将s01赤峰二中国际实验学校的16款商品上架，用于**MOCK联调**，微信小程序选择该校后可以浏览选购。s02仍为明确标注的空演示学校。

普通15款暂只配置150、155两个测试尺码，分别按原价表的小码价、大码价计价；羽绒内胆p11保留130至195中明确列出的14条真实尺码价格，150/155均为210元。测试规格暂标“库存充足”，未明确学段暂设“通用”，8款缺图商品使用文字占位，不借用其他款式照片。这些测试尺码和库存状态不表示商家已确认实际供货。

后续录入真实经营资料，在管理端进入“校服管理 → 赤峰二中国际实验学校 → 管理校服”：

1. 在“编辑资料”核对学段、名称和图片，为缺图商品补传对应实物图。
2. 在“尺码与库存”录入实际可售尺码、对应售价和三种库存状态，启用相应尺码，核对后勾选确认并点保存。
3. 回“编辑资料”选择上架并保存。后端检查学校启用、图片、学段、规格确认和有效售价，资料不全会提示原因。

150及以下按小码，155及以上按大码；羽绒内胆采用独立尺码价格，190/195码250元。商家需按实际供货补齐完整可售尺码、调整三种库存状态，不据测试规格推断全部可售范围。

原始资料说明见 [seed/README.md](seed/README.md)。**新数据库首次初始化仍安全导入草稿和停用规格**，本次上架只作用于当前本地实例；日后重启不会覆盖编辑过的商品、学校、订单或价格。本次上架复核记录位于 `.runtime/listing-acceptance.json`。

## 数据和配置

```text
mall/
├─ backend/
│  ├─ xiaofu-common/     统一结果、业务异常、登录上下文
│  ├─ xiaofu-pojo/       实体、请求DTO、响应VO
│  ├─ xiaofu-server/     Controller、Service、Mapper、认证、事务
│  └─ schema.sql        表结构
├─ admin/src/           管理端Vue源码
├─ customer/src/        uni-app H5/微信共享源码
├─ storage/uploads/     原始校服图与后续上传图片
├─ seed/                确认后的资料及价格原文
├─ config/local.properties  本机数据库/JWT配置，Git忽略
├─ scripts/             初始化、构建、启动、停止与验收
└─ docs/                API契约及验收说明
```

独立数据库 `xiaofu_mall` 和限定该数据库权限的 `xiaofu_mall_app` 账号，不修改原 `sky_take_out` 业务库。初始化在本机可复用原苍穹开发配置连接MySQL以创建独立库和应用账号；不输出原密码。换电脑时用 `XA_MYSQL_HOST`、`XA_MYSQL_PORT`、`XA_MYSQL_ROOT_USER`、`XA_MYSQL_ROOT_PASSWORD` 提供本机初始化权限。

私密配置与 `.runtime` 日志/PID不提交。`storage/uploads` 和数据库需同时备份，数据库只存图片URL。首个管理员仅初始化一次，已有库不会因重启重置账号。全部金额用精确十进制，服务端重新计算订单金额，不采用前端传入价格。

## 密钥与本地配置

`config/local.properties`、`config/weixin.local.json` 含本机明文凭据，已被 `.gitignore` 排除，不会进入 Git。仓库中提供脱敏模板 `config/local.example.properties`，以及微信 AppID / AppSecret 的加密副本 `config/secrets.enc.json`。密文使用 PBKDF2-HMAC-SHA256 派生密钥与 HMAC-SHA256 CTR 流加密（encrypt-then-MAC），解密口令不保存在仓库中。

```powershell
# 用口令解密并写回被忽略的本地配置
$env:XA_SECRETS_PASSWORD = "<你的解密口令>"
python scripts\secrets_crypto.py verify
python scripts\secrets_crypto.py decrypt --write
```

修改本机 `config/local.properties` 后可用 `python scripts\secrets_crypto.py encrypt` 重新生成密文副本；口令丢失则无法解密，需重新生成并更新密文。

## 微信与支付边界

本地模式为 **MOCK模拟支付**，无真实扣款。开发登录、模拟付款有明确开关，默认后端配置关闭，本机初始化脚本显式开启并只监听127.0.0.1。统计中的MOCK标识指模拟支付记录，不代表银行实收或实际营业收入。

微信小程序源码与编译产物已生成；在微信开发者工具中需配置自己的AppID。真机请求需要可访问的API地址；正式发布还需HTTPS合法请求域名。真正的微信登录、支付和退款尚未实现对接，后续需提供AppID、AppSecret、商户号、支付证书/密钥，编写对应适配、回调验签并完成实际收款验收。当前可运行本地完整业务流程，不支持真实微信收款。

配送、自提方式和售后承诺仍需商家确认。当前流程用于本地完整验证，店铺说明可在管理端维护。

## 并发处理与容量边界

公共学校、商品、详情、套装和店铺信息使用有界的2秒本机缓存，目录商品及SKU批量查询。后台修改在事务提交后清除缓存，失效期间的旧读取不能回填旧值。下单仍实时读取MySQL，对学校、套装及商品取得共享锁，重新校验价格、学校归属和库存状态；缓存不参与结算。

真实密码注册和登录保留BCrypt11，默认最多6个密码计算同时执行；无密码的开发体验登录不执行无意义的密码哈希。注册的密码计算不持有数据库事务连接等待。默认API同时处理上限160，超出返回503；密码工作过载返回429，两端保留已有登录态并提示重试。以上是并发处理上限，不是每秒请求数或性能保证。

默认Hikari连接池上限24、Tomcat工作线程上限200，并开启文本gzip和图片HTTP缓存。实际吞吐、延迟及100个虚拟用户的本机单实例测试范围见 [并发测试报告](docs/CONCURRENCY_REPORT_2026-12-02.md)，复现步骤见 [并发测试说明](docs/CONCURRENCY_TEST.md)。本机测试不等于公网100台手机或真实微信支付验收，也不提供数量库存防超卖承诺；库存仍按既定三状态人工维护。

## 验收

服务启动后：

```powershell
python scripts\smoke_api.py
python scripts\smoke_edges.py
```

验收脚本通过真实HTTP及MySQL验证多校隔离、账号权限、服务端计价、上下装不同尺码、幂等/并发模拟付款、历史快照、部分退款及统计。先运行 smoke_api，再运行依赖其记录的 smoke_edges。只新增明确标识的联调学校与测试商品/订单，结束停用测试学校，不改真实商品。再次运行会保留新增的MOCK历史记录。

2026-12-02交付前已通过上述36项检查及真实浏览器流程，并验证重启前后数据一致。本轮16所测试学校及其商品、交易已备份到忽略目录 `.runtime/qa-archive-*.json/sql` 后移出业务库，初始经营概览为零；保留s01真实资料学校和s02空演示学校。

之后补充微信开发者工具模拟器全流程验收，305元订单、5元模拟退款和收货状态均与MySQL一致；对应另外4所测试学校及交易也已归档移出。当前工具已导入校服商城，可直接浏览真实商城。本地配置复用苍穹原项目现有AppID，未上传发布；真实微信身份和收付款仍需后续对接。

本次按用户要求上架16款供MOCK联调，未新增真实支付能力；实际库存、完整尺码、学段和照片仍需商家后续维护。构建、浏览器、持久化及本次上架复核说明见 [docs/TEST_REPORT.md](docs/TEST_REPORT.md)。完整接口字段见 [docs/API_CONTRACT.md](docs/API_CONTRACT.md)。
