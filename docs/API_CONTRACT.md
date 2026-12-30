# 校服商城联调契约

本项目为独立工程，后端沿用苍穹外卖 Spring Boot 2.7.3 + MyBatis 的 common / pojo / server、Controller / Service / Mapper 分层。管理端 Vue 2 + Element UI；用户端提供可维护的移动端源码，优先 uni-app（H5 与微信小程序共用）。本地 MySQL：xiaofu_mall。API http://127.0.0.1:8088，前端经开发代理访问。统一 `/api`，返回 `{code:1,msg:null,data:...}`；业务失败 code=0，认证失败 HTTP401，权限失败403。Authorization: Bearer TOKEN。所有列表 data 为数组，不分页。金额为元的 JSON 数值，后端 BigDecimal。

## 状态与对象

并发过载时保持统一code=0结构：密码工作等待超时返回HTTP429；API容量或数据库临时繁忙返回HTTP503，均带`Retry-After: 1`。客户端仅401清除会话，429/503提示重试。公共目录有2秒有界本机读缓存，后台事务提交后失效；购物车和下单价格、三态库存仍查实时数据库。

- school: id(string),name,region,note,sortOrder,enabled(boolean),demo(boolean).
- product: id,schoolId,name,category(上衣/裤装/外套与内胆),stage(小学/中学/初中/通用/待确认),part(top/bottom/outer),description,imageUrls(string[]),saleStatus(DRAFT/ON_SALE/OFF_SALE),sizeConfirmed(boolean),smallPrice,largePrice,skus.
- sku: id,productId,size(string),price(number),stockStatus(库存充足/库存紧张/缺货),enabled(boolean)。不记录/增减库存数量。大小码150以下含150，155以上含155；p11具体价格按资料导入。
- bundle: id,schoolId,name,topProductId,bottomProductId,enabled。上下装同校、分开选sku，售价两者相加，无折扣。
- order status: UNPAID / PAID / SHIPPED / COMPLETED / CANCELLED。
- aftersale: type EXCHANGE / REFUND；status REQUESTED / APPROVED / REJECTED / COMPLETED。
- MOCK 为本地模拟支付，不真实扣款；真实微信商户、AppID未提供，不伪称真实支付。经营统计从已入库支付/退款事件聚合，不再使用随机演示账本。

## 认证

- POST /api/admin/auth/login {username,password} => {token,user:{id,username,name,role:'ADMIN'},paymentMode:'MOCK'}
- POST /api/user/auth/register {username,password,nickname} => 同登录结构，USER
- POST /api/user/auth/login {username,password} => 同上
- POST /api/user/auth/dev-login {deviceId,nickname} => 同上；仅开发开关开启时可用，deviceId为客户端随机生成并持久化的UUID。
- GET /api/health => {app:'xiaofu-mall',status:'UP',paymentMode:'MOCK'}；仅在显式配置xiaofu.load-test-run-id的隔离测试进程额外返回loadTest:true、loadTestRunId，实际商城不返回测试标记。

## 公开目录

- GET /api/public/schools?keyword= => school[]（启用）
- GET /api/public/products?schoolId=&category=&stage=&keyword= => product[]（仅上架、已确认可售，限定学校）
- GET /api/public/products/{id}?schoolId= => product，含 skus
- GET /api/public/bundles?schoolId= => bundle[]
- GET /api/public/settings => storeName,notice,deliveryDescription,paymentMode,contactPhone,afterSaleDescription

## 管理目录

- GET /api/admin/schools?keyword= => school[]；POST /schools 新增，PUT /schools/{id} 编辑，DELETE /schools/{id}（有引用不可删除，可停用）
- GET /api/admin/products?schoolId=&keyword= => product[]
- POST /api/admin/products => product，body为product字段（无id，skus可空）
- PUT /api/admin/products/{id} => product，基础信息与上架校验；不传skus时保留原规格
- PUT /api/admin/products/{id}/skus {sizeConfirmed,skus:[{id?,size,price,stockStatus,enabled}]} => product；显式保存，支持增删尺码，但订单引用须保留快照
- GET /api/admin/bundles?schoolId= => bundle[]；POST /bundles；PUT /bundles/{id}；DELETE /bundles/{id}
- POST /api/admin/uploads multipart file => {url:'/uploads/uuid.jpg'}；仅图片，<=5MB，图片存本地

## 购物车（需USER）

- GET /api/user/cart => [{id,schoolId,schoolName,productId,productName,imageUrl,skuId,size,unitPrice,quantity,stockStatus,enabled,selected,mode:'SINGLE'|'SET',bundleId,pairSkuId,pairProductName,pairSize,pairUnitPrice,lineTotal}]
- POST /api/user/cart {skuId,quantity,bundleId?,pairSkuId?} => cart项。套装以配置上装sku作skuId，下装为pairSkuId。
- PUT /api/user/cart/{id} {quantity?,skuId?,pairSkuId?,selected?} => cart项
- DELETE /api/user/cart/{id} => null

## 地址（需USER）

- GET /api/user/addresses => address[]；POST /addresses；PUT /addresses/{id}；DELETE /addresses/{id}
- address: id,recipient,phone,region,detail,isDefault。按用户隔离。

## 订单

- POST /api/user/orders {cartItemIds:[...],addressId,remark,idempotencyKey,deliveryMethod:'PICKUP'|'DELIVERY'} => order
- GET /api/user/orders?status= => order[]；GET /orders/{id} => order
- POST /api/user/orders/{id}/cancel => order（仅未付款）
- POST /api/user/orders/{id}/mock-pay {idempotencyKey} => order（模拟模式，幂等、不扣库存）
- POST /api/user/orders/{id}/complete => order（仅已发货）
- GET /api/admin/orders?schoolId=&status=&keyword= => order[]；GET /orders/{id} => order
- POST /api/admin/orders/{id}/ship {trackingNo,note} => order（仅已付款）
- POST /api/admin/orders/{id}/cancel => order（仅未付款）
- order: id,orderNo,schoolId,schoolName,status,paymentMode,amount,refundAmount,createdAt,paidAt,consignee,phone,address,remark,deliveryMethod,trackingNo,items:[{id,productId,productName,skuId,size,quantity,unitPrice,imageUrl,bundleGroup}]。学校名、商品名、尺码、价格、收货信息均为下单快照，调价改名不改历史。
- 提交时服务端重算价格，校验同校、启用、上架、规格及库存状态；忽略客户端金额。每校一单；购物车仅消耗当前单所选项。事务与幂等防重复。

## 售后

- GET /api/user/aftersales => aftersale[]
- POST /api/user/aftersales {orderId,orderItemId,type,reason,targetSize?,amount?} => aftersale；须已支付，明细属于订单，换码必须同商品有效尺码；退款不得超过未退金额
- GET /api/admin/aftersales?schoolId=&status= => aftersale[]
- PUT /api/admin/aftersales/{id}/process {status,note,refundAmount?} => aftersale；REQUESTED→APPROVED/REJECTED，APPROVED→COMPLETED；完成退款记唯一退款事件，不自动改库存
- aftersale含 id,orderId,orderNo,schoolId,schoolName,orderItemId,productName,type,status,reason,targetSize,amount,note,createdAt,updatedAt。

## 经营统计与设置（ADMIN）

- GET /api/admin/statistics/summary?schoolId= => {todayAmount,todayOrderCount,monthAmount,monthOrderCount,todayRefund,monthRefund,paymentMode:'MOCK',date,timeZone:'Asia/Shanghai'}
- GET /api/admin/statistics/trend?schoolId=&range=7|30|month => {startDate,endDate,totalAmount,refundAmount,netAmount,days:[{date,amount,refundAmount,netAmount,orderCount}]}
- 按paid_at的上海日期归集营业额、去重支付订单；退款按refunded_at单独统计，净收=支付-退款。未付款和付款前取消不计，无记录日补0。
- GET /api/admin/settings；PUT /api/admin/settings {storeName,notice,deliveryDescription,contactPhone,afterSaleDescription}。paymentMode只读，实际微信模式尚未启用。

## 初始资料

s01 赤峰二中国际实验学校（16款真实名称/价格/对应已确认图片），s02 示例学校A（demo true，无商品）。原始可售尺码及库存未确认，导入商品为DRAFT；可录入/核对规格后上架。不得把缺少图片/未确认规格的资料默认为真实可售。允许本地开发模式查看草稿预览，但正式公开目录只返回已上架记录。

## 协作边界

backend代理维护 backend/ 所有源码和schema.sql；admin代理维护 admin/；customer代理维护 customer/。root负责 storage/uploads真实图片与catalog seed、scripts启动/初始化、根README和联调测试。任何契约调整立即通知另三方，避免各自猜字段。
