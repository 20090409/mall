# 从这里打开项目

项目结构按 Java后端、网页管理端、微信小程序客户端组织，与苍穹外卖的三端分工一致。

| 部分 | 源码 | 用什么打开 |
| --- | --- | --- |
| Java后端 | `E:\lingjie-xiaofu\mall\backend` | IDEA，打开此目录的pom.xml并作为Maven项目导入 |
| 网页管理端 | `E:\lingjie-xiaofu\mall\admin` | 编辑器修改Vue源码，浏览器访问管理页面 |
| 微信小程序 | `E:\lingjie-xiaofu\mall\customer\src` | 维护uni-app源码，编译为微信小程序后导入微信开发者工具 |
| 微信开发者工具导入目录 | `E:\lingjie-xiaofu\mall\customer\dist\build\mp-weixin` | 微信开发者工具“导入项目” |

`/shop/`网址用于电脑浏览器预览界面。实际微信客户端通过微信开发者工具运行及后续发布。小程序编译目录包含app.js、app.json、WXML、WXSS及原生组件配置；API请求由wx.request调用Java后端。

## 1. Java后端

目录结构：

```text
backend/
├─ pom.xml
├─ xiaofu-common/    统一返回、业务异常、登录上下文
├─ xiaofu-pojo/      Java实体、DTO、VO
└─ xiaofu-server/
   └─ src/main/java/com/xiaofu/server/
      ├─ XiaofuApplication.java
      ├─ controller/
      ├─ service/impl/
      └─ mapper/
```

后端为Spring Boot 2.7.3、MyBatis、MySQL，业务代码是Java。Python脚本只负责本地初始化和验收，不承载商城业务接口。

直接使用现成服务：

```powershell
powershell -ExecutionPolicy Bypass -File E:\lingjie-xiaofu\mall\scripts\start.ps1
```

用IDEA调试：

1. 若8088服务已运行，先执行 `powershell -File E:\lingjie-xiaofu\mall\scripts\stop.ps1`。
2. 在IDEA打开 `E:\lingjie-xiaofu\mall\backend\pom.xml`，选择作为项目打开，等待Maven依赖导入，SDK选JDK17或21。
3. 在右侧Maven窗口确认已出现 `xiaofu-common`、`xiaofu-pojo`、`xiaofu-server` 三个模块。若当前打开整个mall文件夹，右键 `backend/pom.xml`，选择“添加为Maven项目”（Add as Maven Project），再重新加载Maven项目。只显示一个普通mall模块时，尚未完成后端导入。
4. 选择已提供的 `XiaofuApplication` 运行配置，点击运行或调试。配置位于 `backend/.run/XiaofuApplication.run.xml`，**使用模块类路径必须选择 `xiaofu-server`**。
5. 若IDEA未自动识别运行配置，手动新建“应用程序”配置：主类 `com.xiaofu.server.XiaofuApplication`，模块 `xiaofu-server`，程序参数 `--spring.config.additional-location=file:E:/lingjie-xiaofu/mall/config/local.properties`，工作目录 `E:/lingjie-xiaofu/mall`，运行前保留“构建”。本机共享配置使用绝对路径，以便从mall或backend打开都能找到配置；换目录后需同步修改。

若报 `ClassNotFoundException: com.xiaofu.server.XiaofuApplication`，先检查Maven是否已导入以及运行模块是否为 `xiaofu-server`。启动类存在于server模块，普通mall模块的类路径中没有它。配置文件路径中也必须包含 `mall/config`，不能写成 `E:/lingjie-xiaofu/config`。

后端端口8088，数据库配置在 `config/local.properties`。已有本地数据库 `xiaofu_mall`，启动不会重置商品、订单或账号。

在本机从mall、backend或xiaofu-server目录运行启动类时，现在会自动读取同一份 `mall/config/local.properties`，因此直接点击启动类旁的绿色运行按钮也不必另填配置参数。已有显式配置参数仍可保留。若看到 `Set xiaofu.jwt-secret / XA_JWT_SECRET to at least 32 bytes`，表示没有读到有效本地密钥；无需在源码中另写密钥，应检查这份本地配置是否存在。配置含私密信息，不要复制到公共源码或日志中。

## 2. 网页管理端

后端运行后，在电脑浏览器打开：

[http://127.0.0.1:8088/admin/](http://127.0.0.1:8088/admin/)

本地管理员账号 `admin`，密码 `Admin12345!`。

修改界面时可单独启动网页热更新：

```powershell
cd E:\lingjie-xiaofu\mall\admin
npm run dev
```

开发地址 `http://127.0.0.1:5173/admin/`，调用同一个Java后端。

## 3. 微信小程序客户端

本机已安装微信开发者工具。先构建：

```powershell
powershell -ExecutionPolicy Bypass -File E:\lingjie-xiaofu\mall\scripts\build-weixin.ps1
```

然后打开微信开发者工具，选择“导入项目”：

1. 项目目录：**`E:\lingjie-xiaofu\mall\customer\dist\build\mp-weixin`**。
2. 项目名称：校服商城；本地可先使用工具允许的测试/游客配置。已有自己的AppID时按下节填写后重新构建。
3. 不使用云开发；该项目调用自己的Java后端。
4. 点击编译。在本地模拟器中查看“首页、校服、购物车、我的”。
5. 如果提示域名校验错误，在“详情 → 本地设置”确认开发阶段“不校验合法域名、web-view域名、TLS版本以及HTTPS证书”。构建脚本已在本机project.private.config.json写入urlCheck=false；发布构建会开启校验。

自动打开的脚本：

```powershell
powershell -ExecutionPolicy Bypass -File E:\lingjie-xiaofu\mall\scripts\open-wechat.ps1 -SkipBuild
```

本机微信开发者工具服务端口已经开启，校服商城已成功自动导入，并在模拟器验证选校、尺码、购物车、地址、下单、模拟付款、退款申请与确认收货。当前 `config/weixin.local.json` 沿用原苍穹外卖项目的现有AppID做本地联调，没有上传或发布。工具已停在校服商城首页，可以直接使用。

换电脑后如命令行提示“服务端口已关闭”，先在工具“设置 → 安全设置 → 服务端口”中开启；手动导入不依赖此开关。小程序产物也已通过工具自带wcc.exe和wcsc.exe的离线模板、样式编译。模拟器自动化中的确认弹窗由SDK模拟“确定”，业务API、计价、订单和支付退款记录均真实落入本地MySQL；尚未进行手机真机验收。

## 4. 配置自己的AppID和接口地址

将 `config/weixin.example.json` 复制为 `config/weixin.local.json`，填自己的AppID及接口地址，例如：

```json
{
  "appId": "你自己的wx开头AppID",
  "apiBaseUrl": "http://127.0.0.1:8088"
}
```

重新运行build-weixin.ps1即可。也可以通过参数传入：

```powershell
powershell -File scripts\build-weixin.ps1 -AppId 你自己的AppID -ApiBaseUrl http://127.0.0.1:8088
```

127.0.0.1供本机模拟器连接本机Java后端。手机真机需改为手机能够访问的接口地址，同时调整后端监听地址；正式小程序需实际HTTPS请求域名。当前后端绑定127.0.0.1，不对局域网开放。发布模式构建可传 `-Release`，需要自己的AppID和HTTPS API地址，构建产物不等同于微信审核发布成功。

## 5. 当前商品和体验

2026-12-02，本地实例已按用户要求将赤峰二中国际实验学校的16款商品上架，用于MOCK联调。小程序点击底部“校服”→选择学校即可查看；已在列表页时可点击“刷新列表”。商品由Java接口实时读取。

普通15款目前只有150、155两个测试尺码，分别使用小码价、大码价；羽绒内胆p11保留14条明确尺码价格，150/155均为210元。测试库存暂设“库存充足”，未明确学段暂设“通用”，8款缺图商品显示文字占位。这些配置不代表实际供货确认。

后续在管理端“校服管理 → 赤峰二中国际实验学校 → 管理校服”核对照片和学段，在“尺码/库存”补齐完整实际可售尺码、价格及三种库存状态并保存。新数据库首次初始化仍导入安全草稿；本次上架不改变初始seed策略，也不会在重启时重置已编辑数据。上架复核记录见 `.runtime/listing-acceptance.json`。

本地开发登录及模拟付款用于验证购买流程。真实微信身份、支付和退款对接尚未完成，需要真实商户配置及接口实现后验收。

小程序样式遵循[uni-app官方的样式与布局限制](https://uniapp.dcloud.io/tutorial/syntax-css.html)，组件使用共享class样式；组件配置参考[uni-app组件说明](https://uniapp.dcloud.net.cn/tutorial/vue-api.html)。
