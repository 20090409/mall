# 校服商城后端

独立工程，不连接或修改苍穹外卖数据库。沿用其 Spring Boot 2.7.3、MyBatis、多模块分层方式，Java 17 编译，可在 Java 21 运行。

- `xiaofu-common`：统一返回、业务异常、当前用户上下文。
- `xiaofu-pojo`：数据库实体、请求 DTO 和响应 VO。
- `xiaofu-server`：Controller → Service / impl → MyBatis Mapper；配置、JWT 拦截器、启动导入。
- `schema.sql`：与 server resources 下同名文件一致，建表不清空数据。

## 运行

优先使用商城根目录的 `scripts/build.ps1`、`scripts/start.ps1`，它们负责本地配置与前端产物。

用IDEA调试时，打开本目录 `pom.xml` 并作为Maven项目导入；若已打开整个mall目录，右键 `backend/pom.xml` 选择“添加为Maven项目”。等待common、pojo、server三个模块加载后，运行 `XiaofuApplication`，**模块类路径选择 `xiaofu-server`**，主类为 `com.xiaofu.server.XiaofuApplication`。程序参数为 `--spring.config.additional-location=file:E:/lingjie-xiaofu/mall/config/local.properties`，工作目录为 `E:/lingjie-xiaofu/mall`。现有共享运行配置使用本机绝对路径，移动项目后需修改。运行前若8088已有本项目服务，先执行根目录的 `scripts/stop.ps1`。

从mall、backend或xiaofu-server目录直接运行main时，application.yml会自动导入同一份忽略提交的 `mall/config/local.properties`，程序参数可留空；显式参数方式继续支持。密钥与数据库密码仍只存本地私密配置，JWT至少32字节校验保持不变。其他部署目录可通过显式配置路径或环境变量运行。

单独构建：

```powershell
mvn test
mvn -DskipTests package
java -jar xiaofu-server/target/xiaofu-server-1.0.0.jar --spring.config.additional-location=file:E:/lingjie-xiaofu/mall/config/local.properties
```

默认绑定 `127.0.0.1:8088`。数据库须先创建为 `xiaofu_mall`。配置使用 `spring.datasource.url / username / password`，环境变量对应 `XA_DB_URL / XA_DB_USERNAME / XA_DB_PASSWORD`。

业务配置前缀 `xiaofu`：

| 配置 | 用途 |
| --- | --- |
| `jwt-secret` | 至少 32 字节的随机 JWT 密钥，环境 `XA_JWT_SECRET` |
| `admin-password` | 首次创建 admin，至少 8 字符、最多 72 字节；不会在重启时重置已有密码 |
| `upload-dir` | 本地图片绝对目录，环境 `XA_UPLOAD_DIR` |
| `seed-file` | 默认 `classpath:catalog-seed.json`，也可指定 `file:` 资源 |
| `dev-login-enabled` | 默认 false；本地体验登录须显式开启 |
| `mock-payment-enabled` | 默认 false；本地模拟支付须显式开启 |

`MOCK` 不发起真实资金支付。未实现真实微信身份、微信支付回调及真实退款，启用它们需要商户资料并另行实现适配。

## 数据和事务

关系表保存学校、商品、规格、套装、用户、购物车、地址、订单明细、售后、支付、退款、店铺配置。商品图片 URL 数组按 JSON 存储，其余主要字段及查询索引均为明确列。没有库存数量字段。

原始商品仅在学校表为空时一次性导入，全部为草稿；规格尚待确认时不能上架。商品管理、规格保存、订单和退款更新均使用数据库事务。结算锁定用户及相关商品，并在锁后按最新规格重算价格。同学校才能组成套装或订单。用户订单幂等键、每单唯一支付事件、每售后唯一退款事件同时由数据库唯一约束保护。

购物车保留添加时快照，规格失效后仍可识别、取消勾选和删除；结算重新校验商品、学校、规格、三态库存。订单学校、商品名称、图片、尺码、价格和地址是下单快照。调价、改名、删除规格不会重写历史订单。

库存仅人工维护“库存充足 / 库存紧张 / 缺货”；下单、支付、取消和退款均不修改库存。`stock_change` 保存人工新增、变更和移除规格时的前后库存状态、操作人和时间。

所有业务时间采用 `Asia/Shanghai` Clock，数据库事件时间为该时区本地 DATETIME。统计按支付事件时间归集营业额，按退款事件时间归集退款，净收为两者相减。SQL 在所选日期范围内按日聚合，没有记录的日期补零。跨月退款可以出现当天净收为负。

后续数据库字段变更需增加迁移脚本；当前 `CREATE TABLE IF NOT EXISTS` 负责首次建表，不自动修改既有表结构。

## 验证

`CommerceIntegrationTest` 使用 H2 MySQL 模式及固定上海时钟，验证真实 Controller / Service / Mapper 调用链：角色权限、用户隔离、草稿上架、订单服务端计价及幂等、六次并发支付唯一记账、部分退款幂等、统计补零/跨月/负净收、库存不自动改变，以及规格删除后购物车快照和取消勾选。

MySQL 实库验收使用商城根目录 `scripts/smoke_api.py` 与 `scripts/smoke_edges.py`，只创建明确标记的测试学校和数据。
