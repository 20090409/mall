# 客户端界面更新与验收

2026-12-02，更新实际 `customer/src` uni-app 客户端，同时生成H5预览和微信小程序；管理端和后端业务代码未因本次视觉更新改变。

## 设计与页面

海军蓝、暖白和少量米色，使用原有校服实拍图。统一标题、金额、留白、卡片、表单及Phosphor Regular图标。图标保留SVG源与MIT许可，原生端使用高分辨率透明PNG。无新增运行时UI依赖、外链字体或宣传数据。

- 首页改为实拍校服宣传区，保留选校入口、店铺公告与选购服务。
- 学校页突出搜索、校名和地区；演示学校继续标注。
- 校服页保留左分类、右纵向列表、学段、搜索和切换学校，放大商品图并整理价格层级。
- 详情整理图片、价格、尺码、数量及说明，购买栏固定。
- 购物车、结算、订单、售后、地址、登录和“我的”统一视觉层级及图标。
- 手机视口固定，内容内部向下滚动，底栏固定。上下装独立尺码和三种库存状态保持原业务逻辑。

设计规范：[MASTER.md](../design-system/customer/MASTER.md)。主要视觉文件为 `customer/src/theme.css`、`catalog.css`、`account.css`；各页面组件、根导航与 `ui.js` 使用同一图标资产。

## 验收结果

| 范围 | 方法 | 结果 |
|---|---|---|
| H5真实API只读页面 | 生产8088，320/375/430px，首页、学校、列表、详情、访客购物车与我的 | PASS |
| 窄屏购物车与结算 | 全API内存fixture，320/375/430px；横向溢出、控件重叠、数量按钮触控高度 | PASS |
| 购买回归 | 内存fixture，缺货禁选、登录后保留尺码、购物车、服务端报价、MOCK支付 | PASS |
| H5 / 微信构建 | uni-app生产构建 | PASS |
| 微信样式及产物检查 | 3项样式转换测试、模块/组件依赖与原生结构 | PASS |
| 微信开发者工具模拟器 | 真实API，首页、学校、16款列表、详情、购物车、我的、返回及固定导航 | PASS |

真实只读测试没有账号、购物车、订单或商品写入；购买测试由内存fixture接管全部API。模拟器保留原账号状态，最后停留首页。p01的150码维持商家当前的“缺货”，不能选择；155码85元，羽绒内胆155码210元。未改商品库存、价格或实际订单。未进行实体手机真机验证。

验收证据：

- `customer/test-artifacts/polish-delivered-acceptance.json`：真实API、三宽、图片加载和错误记录。
- `customer/test-artifacts/fixture-polish-acceptance.json`：购物车与结算三宽。
- `.runtime/polish-weixin-acceptance.json`：原生模拟器验证。
- `customer/test-artifacts/polish-delivered-contact-375.png`：六页真实H5截图。
- `customer/test-artifacts/weixin-polish-*.png`：原生模拟器截图。

## 查看与再次构建

当前后端JAR已整合新版H5，入口为 http://127.0.0.1:8088/shop/ 。微信开发者工具项目为 `customer/dist/build/mp-weixin`，已重新编译。若工具沿用旧编译缓存导致空白，可仅清理编译缓存后重新编译，无需清除账号存储：

```powershell
& 'E:\Program Files (x86)\Tencent\微信web开发者工具\cli.bat' cache --clean compile --project 'E:\lingjie-xiaofu\mall\customer\dist\build\mp-weixin'
```

源码重新构建仍使用 `scripts/build.ps1` 或 `scripts/build-weixin.ps1`。H5和微信构建需依次运行；跨端构建后若开发服务缓存失效，重启H5开发服务即可。
