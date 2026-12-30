# 本地版本验收记录

## 当前本地实例商品上架

2026-12-02，按用户要求将s01学校16款商品上架用于MOCK联调。普通15款暂只配置150、155测试规格，分别按小码价、大码价；p11羽绒内胆保留14条明确尺码价表，150/155均210元。测试库存暂为“库存充足”，未明确学段暂为“通用”，8款缺图商品使用文字占位，不借用其他款式照片。实际库存、完整可售尺码及缺失资料待商家后续录入。

本次数据上架检查单独记录于 `.runtime/listing-acceptance.json`；不改写下面已经完成的历史测试结果。当前实例上架与新库初始导入分开：初始seed仍为安全草稿和停用规格，重启不会覆盖当前实例的商品维护。本次不新增真实微信身份、支付或退款能力。

## 微信模拟器补充验收（本次上架前）

2026-12-02：微信开发者工具服务端口已开启，使用原苍穹项目的现有AppID成功导入校服商城，完成微信模拟器真实UI与Java/MySQL接口联调，记录在 `.runtime/weixin-simulator-acceptance.json`。5组验收覆盖学校切换与搜索保留、缺货禁选和开发登录选码保留、购物车数量/规格修改、套装上下装独立选码、地址录入、305元下单与模拟付款、5元退款申请、后台发货/退款、用户确认收货及库存状态不变。数据库最终订单COMPLETED，支付305元、退款5元；页面无运行异常。自动化使用SDK模拟确认弹窗的“确定”选择，没有拦截或伪造业务API响应。此为模拟器验收，手机真机及真实微信身份、收付款仍未完成。

本次还添加了IDEA Java运行配置、三端运行说明、小程序构建与打开脚本、本地AppID/API配置。小程序使用共享class样式、virtualHost、带wx:key的视图区块，并避让微信状态栏/胶囊。原产物检查 `.runtime/weixin-build-acceptance.json` 只表示构建结构检查，运行验收以新增模拟器报告为准。3项样式转换测试、H5回归与交付数据检查通过。实测发现微信端忽略@click.self导致尺码弹窗误关闭，已改为遮罩点击关闭、弹窗内部@click.stop，模拟器修改规格流程通过。

另使用本机微信开发者工具随附的原生编译器离线检查：wcsc.exe编译app.wxss成功，wcc.exe编译6个页面/组件WXML成功，返回码均为0；记录在 `.runtime/weixin-native-compile.json`。这项离线检查覆盖微信模板和样式编译；模拟器与真机为独立验收范围。

验收日期：2026-12-02，时区 Asia/Shanghai。环境为本机 Windows、JDK 21（Java 17编译目标）、Maven 3.8.8、Node 24、MySQL 8、Edge无头独立浏览器上下文。项目位于 `E:\lingjie-xiaofu\mall`，数据库为独立的 `xiaofu_mall`。测试未覆盖或清理原苍穹外卖工程及数据库。

## 最终结果

| 验收 | 结果 | 证据 |
| --- | --- | --- |
| 管理端生产构建 | 通过 | `admin/dist`，已打入后端JAR |
| uni-app H5构建 | 通过 | `customer/dist/build/h5`，已打入后端JAR |
| uni-app 微信小程序构建 | 通过 | `customer/dist/build/mp-weixin`；不等于真机验收 |
| 微信开发者工具模拟器 | 5组通过 | `.runtime/weixin-simulator-acceptance.json`，真实Java/MySQL业务接口，SDK模拟确认弹窗选择 |
| 后端 Maven package | 通过 | common、pojo、server三模块均成功，可运行JAR已生成 |
| 后端自动集成测试 | 通过 | `CommerceIntegrationTest`：1个测试方法覆盖整条业务调用链，0失败、0错误；H2 MySQL模式、固定上海时钟 |
| 管理端请求层测试 | 5/5通过 | `npm test`：鉴权、401、登录错误、上传和离线/业务错误 |
| MySQL真实HTTP业务验收 | 24/24通过 | `.runtime/api-acceptance.json` |
| MySQL边界验收 | 12/12通过 | `.runtime/edge-acceptance.json` |
| 管理端真实浏览器操作 | 通过 | `.runtime/admin-acceptance.json`；使用生产构建，不拦截业务API |
| H5真实浏览器购买 | 通过 | `.runtime/customer-acceptance.json`；最终在8088打包服务执行 |
| 打包服务资源、发货及退款界面 | 通过 | `.runtime/deployed-acceptance.json` |
| 长商品列表及内部滚动 | 通过 | `customer/scripts/check_ui.py`；此项使用明确的浏览器测试fixture，不写入业务库 |
| 重启持久化 | 通过 | `.runtime/persistence-acceptance.json`；实际停止、重新初始化启动后比较数据 |
| 首次交付数据复核（历史） | 通过 | `.runtime/delivery-acceptance.json`：2所学校、16款真实商品草稿、14条内胆价表、营业额0、无页面异常；当前上架状态见本次独立记录 |

`.runtime` 为本机私有且Git忽略的验收报告、日志及备份目录，不含在可公开提交的配置中。测试报告不输出数据库密码、JWT密钥或登录令牌。

## 业务结果

真实接口验证了未登录和角色权限、用户地址及订单隔离、学校目录隔离、错误跨校套装/订单拒绝、重复尺码和负价拒绝、缺货限制、服务端计价、订单幂等、6次并发模拟付款只生成一个支付事件，以及改学校名、商品名和价格后历史订单快照不变。

接口验收用独立测试学校购买上衣150码80元、裤子160码55元，生成135元订单。发货、收货后完成25元部分模拟退款，净收110元；重复退款完成不重复记账。最近7天、30天和本月趋势补零且与合计一致。将这笔测试支付时间临时移到上月，再核对本月支付为0、退款仍按本月实际退款日统计、退款日净收为-25；测试随后恢复原日期。实际MySQL中对应订单支付事件和退款事件各一条。

H5真实浏览器完成：首页/校服进入学校、校内分类搜索、详情返回保留条件、登录保留尺码、缺货160码禁选、购物车数量修改和规格修改、套装上下装分别选150/155码、添加地址、提交订单、模拟付款、申请5元退款。订单为305元，保存3条商品明细。随后在打包管理端界面完成发货、同意售后及完成5元退款，数据库统计为支付305元、退款5元。

管理端通过真实浏览器新增测试学校、上传有效PNG、新建草稿、添加两个尺码并显式保存、确认规格后上架，遍历六项菜单；顶部返回箭头可以回到订单列表或当前学校商品列表。页面在320/736像素宽度下没有外层横向溢出。图片接口另验证了未登录拒绝、伪造图片拒绝及上传后字节一致。

H5以320、375、430像素及桌面视口检查：桌面手机容器不超过820像素，手机不超出当前屏幕，底栏可见，商品列表内部滚动，返回恢复滚动位置，没有把长列表缩放到一屏。浏览器业务验收未出现JavaScript页面异常。

重启验证比较16款真实商品完整数据、14条羽绒内胆价格、已完成的135元/25元退款订单、按校统计及原始图片哈希，前后完全一致。启动种子未覆盖已编辑的测试商品，也未重置管理员账号。

## 修复并复验的问题

- Element UI与页面在生产构建引用不同Vue运行时，导致表格状态已加载但行列不刷新。通过Vite alias统一Vue ESM运行时，生产构建中的学校、规格、订单和售后表格均已复验。
- 删除规格后购物车不能取消选中。后端允许单纯更新选择状态，前端允许取消已失效项；改数量和重新选购仍校验可售性。
- 详情返回、登录返回、编辑地址返回丢失页面输入。将筛选、滚动、所选规格、备注、交付方式、地址及幂等键保留在对应导航状态中，相关浏览器流程通过。

## 首次交付数据（本次上架前的历史记录）

本轮只创建了明确标识的测试学校及模拟交易，未给真实商品虚构尺码或标为库存充足。完成持久化验收后，按本轮明确记录的16个测试学校ID备份关联数据到 `.runtime/qa-archive-*.json` 与 `.sql`，再在事务内移出当前业务库。归档包含24款测试商品、7笔测试订单及相关支付、退款、售后等记录。s01/s02、16款真实商品与原图片保持不变，最终经营概览为0。后续重新运行验收脚本会创建新的MOCK记录。

补充微信联调另外创建的4所明确标识测试学校、8款测试商品及2笔订单也已分别备份并移出，记录在 `.runtime/weixin-cleanup-*.json`。当时保留2所原始学校、16款真实商品草稿，统计为0；微信开发者工具已退出本轮测试登录并停回真实商城首页。本次随后按用户要求将当前实例16款商品测试上架，最新状态与复核位置见本报告开头。

可查看首次交付时的历史界面截图（商品草稿状态，不代表本次上架后的列表）：

- [管理端真实商品列表](../admin/tests/delivery-source-catalog.png)
- [管理端初始经营概览](../admin/tests/delivery-overview.png)
- [用户端首页](../customer/test-artifacts/delivery-home-375.png)
- [用户端商品待上架状态](../customer/test-artifacts/delivery-draft-empty-375.png)

## 复现

项目启动后，接口验收顺序：

```powershell
python -X utf8 scripts\smoke_api.py
python -X utf8 scripts\smoke_edges.py
```

浏览器脚本需要 `pip install -r scripts\requirements-ui.txt`，使用独立Edge上下文。管理端脚本密码通过 `ADMIN_PASSWORD` 环境变量提供，H5真实购买脚本通过 `MALL_ADMIN_PASSWORD` 提供；本机值来自Git忽略的config/local.properties，不要把密码写入测试源码。

```powershell
python -X utf8 admin\tests\browser_smoke.py
python -X utf8 customer\scripts\check_live.py --edge "C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe" --url http://127.0.0.1:8088/shop/
python -X utf8 scripts\check_deployed.py --edge "C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
python -X utf8 customer\scripts\check_ui.py --edge "C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe" --url http://127.0.0.1:8088/shop/
```

check_deployed依赖前一步check_live生成且尚未归档的测试订单，用于管理端发货/退款。重启对比需先运行smoke_api生成记录，再执行verify_persistence.py --capture、stop.ps1、start.ps1、verify_persistence.py。归档后旧测试订单已不在业务库，需重新创建测试记录才能重复这些验收。

## 尚未完成的生产接入

本地开发者工具使用原苍穹项目现有AppID，配置仅在忽略的weixin.local.json中；DCloud应用AppID仍为空，因此构建日志会提示uni统计不可用，这与微信小程序AppID是两项配置。微信模拟器业务流程已通过，微信真机授权、正式HTTPS域名及真实支付/退款未验收。当前没有真实微信身份、商户支付/退款适配和回调验签实现，需要业务资料后继续接入。所有当前付款与退款均为明确标记的MOCK，不会扣款。

原始商品完整实际尺码、三状态库存、照片归属和缺失学段需要商家核对；当前本地实例已使用明确的测试规格上架，不能以此替代实际供货确认。配送范围、自提安排、运费及售后实际承诺尚待确认，当前订单按商品合计计价。以上事项不影响本地业务流程运行，但未完成前不能作为真实营业版本发布。

## 本次商品上架复核

当前本地MySQL的s01已上架16款、启用44条规格，原秋季上下装套装已启用；s02仍无商品，营业额和订单统计未改动。所有商品图片URL可访问。H5在375像素宽度显示16款且无横向溢出；微信开发者工具模拟器显示16款、内部滚动有效。两端均验证小学秋季上衣150/155码为80/85元、羽绒内胆155码为210元，页面错误为空。本次未创建新订单。汇总见 `.runtime/listing-acceptance.json`，上架前快照为 `.runtime/catalog-before-listing-20261202-132616.json`。

- [微信模拟器已上架列表](../customer/test-artifacts/weixin-published-catalog.png)
- [H5已上架列表](../customer/test-artifacts/h5-published-catalog-375.png)

## IDEA启动配置修复

2026-12-02核实，IDEA将mall目录作为无Maven依赖的普通Java模块打开，启动配置又引用该模块，导致找不到server启动类；相对配置路径也因项目根不同漏掉了mall目录。共享配置现使用xiaofu-server模块及本机正确的绝对配置路径，并在当前mall工程登记backend/pom.xml。IDEA仍需重新加载Maven，确保三个子模块导入。

Maven三模块compile通过；另在JDK21用三个模块的target/classes与已有运行依赖直接运行com.xiaofu.server.XiaofuApplication，在临时18088端口验证健康接口UP、16款商品仍上架后退出。记录见.runtime/idea-main-acceptance.json。IDEA界面中的Maven重新导入尚需用户完成，未声称已在IDEA点击运行成功。

随后用户在IDEA直接新建Spring Boot运行配置，已加载启动类，但未携带additional-location，JWT初始化因未读本地密钥失败。现由application.yml自动导入三个常用工作目录对应的本地配置路径；没有将密钥写入源码，也未降低JWT校验。从mall、backend、xiaofu-server三个目录分别不带配置路径参数启动main，均验证健康UP、已有管理员登录成功、16款商品和原图片可访问，检查进程均已退出，记录见.runtime/local-config-acceptance.json。现有H2业务集成测试通过（1项、0失败/错误），JAR重新打包成功；测试配置仍使用H2，未改写本地商品或营业数据。

## 100用户并发改进与验收

完成目录缓存与批量查询、结算共享锁、登录CPU限容量、请求过载保护、连接池及压缩缓存优化。最终Maven21项测试、压测脚本6项安全/统计检查均通过。在独立MySQL库运行100用户同步登录与60秒持续业务流：17,766次业务请求、1,269笔模拟订单及支付事件，错误率0；密码验证仍BCrypt11。另检查了压力期间真实H5手机尺寸交互、MySQL共享读并行及管理员写互斥、20请求同设备首次登录收敛。

实际8088服务已切换最终JAR，并验证管理员登录、16款商品、gzip、图片缓存正常，无压测订单混入原商城；原有业务订单与营收保留，不再将首次交付时的零营收作为当前状态断言。微信开发者工具再次验证列表16款、150/155价差、内胆155码210元及内部滚动，无页面错误。性能数据、方法和适用范围见 [100用户实测报告](CONCURRENCY_REPORT_2026-12-02.md)，复现见 [压测说明](CONCURRENCY_TEST.md)。
