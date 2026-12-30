package com.xiaofu.server.service.impl;
import com.xiaofu.common.CurrentUser;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.pojo.Views.*;
import com.xiaofu.server.config.AppProperties;
import com.xiaofu.server.mapper.Repository;
import com.xiaofu.server.pay.WechatPayService;
import com.xiaofu.server.service.ShopService;
import com.xiaofu.server.scheduler.OrderExpiryScheduler;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static com.xiaofu.common.BusinessException.require;
import static com.xiaofu.server.service.impl.CatalogServiceImpl.*;

@Service
public class ShopServiceImpl implements ShopService {
    private final Repository repo;private final CatalogServiceImpl catalog;private final AppProperties props;private final Clock clock;private final WechatPayService wechatPay;
    public ShopServiceImpl(Repository repo,CatalogServiceImpl catalog,AppProperties props,Clock clock,WechatPayService wechatPay){this.repo=repo;this.catalog=catalog;this.props=props;this.clock=clock;this.wechatPay=wechatPay;}
    private User lockUser(){User u=repo.lock(User.class,CurrentUser.id());require(u!=null,"用户不存在");return u;}
    private record Selection(Sku sku,Product product,Sku pair,Product pairProduct,Bundle bundle){}
    private record CartCatalog(Map<String,Sku> skus,Map<String,Product> products,Map<String,School> schools,Map<String,Bundle> bundles){}
    private static <T> Map<String,T> indexed(List<T> items,java.util.function.Function<T,String> key){Map<String,T> map=new HashMap<>();items.forEach(item->map.put(key.apply(item),item));return map;}
    private CartCatalog cartCatalog(List<CartItem> carts){
        Set<String> skuIds=new HashSet<>(),bundleIds=new HashSet<>();
        for(CartItem cart:carts){skuIds.add(cart.getSkuId());if(!blank(cart.getPairSkuId()))skuIds.add(cart.getPairSkuId());if(!blank(cart.getBundleId()))bundleIds.add(cart.getBundleId());}
        Map<String,Sku> skus=indexed(repo.listIn(Sku.class,"id",skuIds),Sku::getId);
        Map<String,Product> products=indexed(repo.listIn(Product.class,"id",skus.values().stream().map(Sku::getProductId).toList()),Product::getId);
        Map<String,School> schools=indexed(repo.listIn(School.class,"id",products.values().stream().map(Product::getSchoolId).toList()),School::getId);
        return new CartCatalog(skus,products,schools,indexed(repo.listIn(Bundle.class,"id",bundleIds),Bundle::getId));
    }
    private Selection select(String skuId,String bundleId,String pairSkuId){
        Sku sku=repo.get(Sku.class,skuId);require(sku!=null,"尺码已调整，请重新选择商品");Product p=repo.get(Product.class,sku.getProductId());validateSku(sku,p);
        Sku pair=null;Product pairProduct=null;Bundle bundle=null;
        if(!blank(bundleId)){
            bundle=repo.get(Bundle.class,bundleId);require(bundle!=null&&Boolean.TRUE.equals(bundle.getEnabled()),"套装已停用");pair=repo.get(Sku.class,pairSkuId);require(pair!=null,"请选择下装尺码");pairProduct=repo.get(Product.class,pair.getProductId());validateSku(pair,pairProduct);
            require(bundle.getTopProductId().equals(p.getId())&&bundle.getBottomProductId().equals(pairProduct.getId())&&bundle.getSchoolId().equals(p.getSchoolId())&&p.getSchoolId().equals(pairProduct.getSchoolId()),"套装上下装或学校不匹配");
        }else require(blank(pairSkuId),"单件商品不能附带下装规格");
        return new Selection(sku,p,pair,pairProduct,bundle);
    }
    private void validateSku(Sku s,Product p){require(catalog.available(p),"商品未上架或学校已停用");require(Boolean.TRUE.equals(s.getEnabled()),"该尺码已停用");require(!"缺货".equals(s.getStockStatus()),"该尺码缺货，请选择其他尺码");require(s.getPrice()!=null&&s.getPrice().signum()>0,"该尺码价格待确认");}
    private boolean available(CartCatalog rows,Sku sku,Product product){
        School school=product==null?null:rows.schools().get(product.getSchoolId());
        return sku!=null&&product!=null&&school!=null&&Boolean.TRUE.equals(school.getEnabled())&&"ON_SALE".equals(product.getSaleStatus())&&Boolean.TRUE.equals(product.getSizeConfirmed())&&Boolean.TRUE.equals(sku.getEnabled())&&!"缺货".equals(sku.getStockStatus())&&sku.getPrice()!=null&&sku.getPrice().signum()>0;
    }
    private CartView cartView(CartItem c){return cartView(c,cartCatalog(List.of(c)));}
    private CartView cartView(CartItem c,CartCatalog rows){
        CartView v=new CartView();v.setId(c.getId());v.setSkuId(c.getSkuId());v.setBundleId(c.getBundleId());v.setPairSkuId(c.getPairSkuId());v.setQuantity(c.getQuantity());v.setSelected(c.getSelected());v.setMode(blank(c.getBundleId())?"SINGLE":"SET");v.setEnabled(false);v.setUnitPrice(BigDecimal.ZERO);v.setPairUnitPrice(BigDecimal.ZERO);v.setLineTotal(BigDecimal.ZERO);v.setStockStatus("缺货");v.setProductName("商品规格已调整，请移除后重新选择");
        v.setSchoolId(c.getSchoolId());v.setSchoolName(c.getSchoolName());v.setProductId(c.getProductId());v.setProductName(c.getProductName());v.setSize(c.getSize());v.setImageUrl(c.getImageUrl());v.setUnitPrice(c.getUnitPrice());v.setPairProductName(c.getPairProductName());v.setPairSize(c.getPairSize());v.setPairUnitPrice(c.getPairUnitPrice());v.setLineTotal(c.getUnitPrice().add(c.getPairUnitPrice()).multiply(BigDecimal.valueOf(c.getQuantity())));
        Sku s=rows.skus().get(c.getSkuId());if(s==null)return v;Product p=rows.products().get(s.getProductId());if(p==null)return v;
        School school=rows.schools().get(p.getSchoolId());v.setSchoolId(p.getSchoolId());v.setSchoolName(school==null?"学校已停用":school.getName());v.setProductId(p.getId());v.setProductName(p.getName());v.setImageUrl(catalog.images(p).stream().findFirst().orElse(""));v.setSize(s.getSize());v.setUnitPrice(s.getPrice());v.setStockStatus(s.getStockStatus());
        Sku pair=rows.skus().get(c.getPairSkuId());Product pp=pair==null?null:rows.products().get(pair.getProductId());
        if(pair!=null){v.setPairSize(pair.getSize());v.setPairUnitPrice(pair.getPrice());v.setPairProductName(pp==null?"商品已停用":pp.getName());if("缺货".equals(pair.getStockStatus()))v.setStockStatus("缺货");else if("库存紧张".equals(pair.getStockStatus())&&!"缺货".equals(v.getStockStatus()))v.setStockStatus("库存紧张");}
        v.setLineTotal(v.getUnitPrice().add(v.getPairUnitPrice()).multiply(BigDecimal.valueOf(c.getQuantity())));
        boolean valid=available(rows,s,p);
        if(!blank(c.getBundleId())){Bundle bundle=rows.bundles().get(c.getBundleId());valid=valid&&available(rows,pair,pp)&&bundle!=null&&Boolean.TRUE.equals(bundle.getEnabled())&&bundle.getTopProductId().equals(p.getId())&&bundle.getBottomProductId().equals(pp.getId())&&bundle.getSchoolId().equals(p.getSchoolId())&&p.getSchoolId().equals(pp.getSchoolId());}
        else valid=valid&&blank(c.getPairSkuId());
        v.setEnabled(valid);
        return v;
    }
    @Override public List<CartView> cart(){List<CartItem> carts=repo.list(CartItem.class,Map.of("user_id",CurrentUser.id()));CartCatalog rows=cartCatalog(carts);return carts.stream().map(c->cartView(c,rows)).toList();}
    @Override @Transactional public CartView saveCart(String id,CartEdit b){
        lockUser();CartItem c=id==null?new CartItem():repo.get(CartItem.class,id);require(c!=null&&(id==null||CurrentUser.id().equals(c.getUserId())),"购物车商品不存在");
        // Selection alone must still work after an administrator retires a size.
        // Purchase eligibility is rechecked when editing merchandise and at checkout.
        if(id!=null&&b.getSelected()!=null&&b.getQuantity()==null&&b.getSkuId()==null&&b.getPairSkuId()==null&&b.getBundleId()==null){c.setSelected(b.getSelected());repo.update(c);return cartView(c);}
        if(id==null){c.setId(Repository.id());c.setUserId(CurrentUser.id());c.setSelected(true);c.setQuantity(1);c.setSkuId(b.getSkuId());c.setBundleId(b.getBundleId());c.setPairSkuId(b.getPairSkuId());}
        else {if(b.getSkuId()!=null)c.setSkuId(b.getSkuId());if(b.getPairSkuId()!=null)c.setPairSkuId(b.getPairSkuId());}
        if(b.getQuantity()!=null)c.setQuantity(b.getQuantity());if(b.getSelected()!=null)c.setSelected(b.getSelected());require(c.getQuantity()>=1&&c.getQuantity()<=99,"数量须为1至99件");Selection selection=select(c.getSkuId(),c.getBundleId(),c.getPairSkuId());
        c.setSchoolId(selection.product().getSchoolId());c.setSchoolName(repo.get(School.class,c.getSchoolId()).getName());c.setProductId(selection.product().getId());c.setProductName(selection.product().getName());c.setSize(selection.sku().getSize());c.setImageUrl(catalog.images(selection.product()).stream().findFirst().orElse(""));c.setUnitPrice(selection.sku().getPrice());c.setPairProductName(selection.pairProduct()==null?null:selection.pairProduct().getName());c.setPairSize(selection.pair()==null?null:selection.pair().getSize());c.setPairUnitPrice(selection.pair()==null?BigDecimal.ZERO:selection.pair().getPrice());
        if(id==null){
            CartItem same=repo.list(CartItem.class,Map.of("user_id",CurrentUser.id())).stream().filter(x->Objects.equals(x.getSkuId(),c.getSkuId())&&Objects.equals(x.getBundleId(),c.getBundleId())&&Objects.equals(x.getPairSkuId(),c.getPairSkuId())).findFirst().orElse(null);
            if(same!=null){require(same.getQuantity()+c.getQuantity()<=99,"同款数量不能超过99件");same.setQuantity(same.getQuantity()+c.getQuantity());same.setSelected(true);repo.update(same);return cartView(same);}repo.insert(c);
        }else repo.update(c);return cartView(c);
    }
    @Override @Transactional public void deleteCart(String id){lockUser();CartItem c=repo.get(CartItem.class,id);require(c!=null&&CurrentUser.id().equals(c.getUserId()),"购物车商品不存在");repo.delete(CartItem.class,id);}
    @Override public List<Address> addresses(){return repo.list(Address.class,Map.of("user_id",CurrentUser.id())).stream().peek(a->a.setUserId(null)).sorted(Comparator.comparing(a->!Boolean.TRUE.equals(a.getIsDefault()))).toList();}
    @Override @Transactional public Address saveAddress(String id,Address b){
        lockUser();if(id!=null){Address old=repo.get(Address.class,id);require(old!=null&&CurrentUser.id().equals(old.getUserId()),"地址不存在");}
        require(!blank(b.getRecipient())&&b.getRecipient().length()<=100,"请填写收货人");require(b.getPhone()!=null&&b.getPhone().matches("[0-9+() -]{5,40}"),"请填写有效联系电话");require(!blank(b.getDetail())&&b.getDetail().length()<=500,"请填写详细地址");
        maxLength(b.getRegion(),200,"地区");
        b.setId(id==null?Repository.id():id);b.setUserId(CurrentUser.id());b.setIsDefault(Boolean.TRUE.equals(b.getIsDefault()));List<Address> old=repo.list(Address.class,Map.of("user_id",CurrentUser.id()));if(old.isEmpty())b.setIsDefault(true);
        if(Boolean.TRUE.equals(b.getIsDefault()))old.stream().filter(a->Boolean.TRUE.equals(a.getIsDefault())).forEach(a->{a.setIsDefault(false);repo.update(a);});if(id==null)repo.insert(b);else repo.update(b);b.setUserId(null);return b;
    }
    @Override @Transactional public void deleteAddress(String id){lockUser();Address a=repo.get(Address.class,id);require(a!=null&&CurrentUser.id().equals(a.getUserId()),"地址不存在");repo.delete(Address.class,id);if(Boolean.TRUE.equals(a.getIsDefault()))repo.list(Address.class,Map.of("user_id",CurrentUser.id())).stream().findFirst().ifPresent(next->{next.setIsDefault(true);repo.update(next);});}
    public OrderView view(Order order){return view(order,repo.list(OrderItem.class,Map.of("order_id",order.getId())));}
    private OrderView view(Order order,List<OrderItem> items){OrderView v=new OrderView();BeanUtils.copyProperties(order,v);v.setUserId(null);v.setIdempotencyKey(null);v.setItems(items);return v;}
    public Order owned(String id,boolean admin,boolean lock){Order o=lock?repo.lock(Order.class,id):repo.get(Order.class,id);require(o!=null&&(admin||CurrentUser.id().equals(o.getUserId())),"订单不存在");return o;}
    public static void idempotency(String key){require(key!=null&&key.matches("[A-Za-z0-9_.:-]{8,100}"),"请提供8至100位有效幂等标识");}
    @Override @Transactional(isolation=Isolation.READ_COMMITTED) public OrderView createOrder(CreateOrder b){
        User user=lockUser();idempotency(b.getIdempotencyKey());
        List<Order> duplicate=repo.list(Order.class,Map.of("user_id",CurrentUser.id(),"idempotency_key",b.getIdempotencyKey()));if(!duplicate.isEmpty())return view(duplicate.get(0));
        require(repo.list(Order.class,Map.of("user_id",CurrentUser.id(),"status","UNPAID")).isEmpty(),"温馨提示：您目前有未支付的订单，您可以到[我的]->[待付款]去处理。");
        require(b.getCartItemIds()!=null&&!b.getCartItemIds().isEmpty()&&b.getCartItemIds().size()<=100,"请选择要结算的商品");require(new HashSet<>(b.getCartItemIds()).size()==b.getCartItemIds().size(),"结算商品不能重复");require("PICKUP".equals(b.getDeliveryMethod())||"DELIVERY".equals(b.getDeliveryMethod()),"请选择配送方式");
        maxLength(b.getRemark(),1000,"订单备注");
        List<CartItem> carts=repo.listIn(CartItem.class,"id",b.getCartItemIds());
        require(carts.size()==b.getCartItemIds().size()&&carts.stream().allMatch(c->CurrentUser.id().equals(c.getUserId())),"购物车商品不存在");
        CartCatalog preliminary=cartCatalog(carts);Set<String> productIds=new TreeSet<>(),schoolIds=new TreeSet<>(),bundleIds=new TreeSet<>();
        for(CartItem c:carts){Sku sku=preliminary.skus().get(c.getSkuId());require(sku!=null,"商品尺码已调整");productIds.add(sku.getProductId());if(!blank(c.getPairSkuId())){Sku pair=preliminary.skus().get(c.getPairSkuId());require(pair!=null,"下装尺码已调整");productIds.add(pair.getProductId());}if(!blank(c.getBundleId()))bundleIds.add(c.getBundleId());}
        for(String id:productIds){Product product=preliminary.products().get(id);require(product!=null,"商品已调整");schoolIds.add(product.getSchoolId());}
        // Shared locks allow buyers of the same clothes to check out together while preserving
        // atomic administrator edits. Keep school -> bundle -> product order, then reread SKUs.
        for(String id:schoolIds)require(repo.shareLock(School.class,id)!=null,"学校不存在");
        for(String id:bundleIds)require(repo.shareLock(Bundle.class,id)!=null,"套装已停用");
        for(String id:productIds)require(repo.shareLock(Product.class,id)!=null,"商品已调整");
        Address address=repo.get(Address.class,b.getAddressId());if(address!=null)require(CurrentUser.id().equals(address.getUserId()),"地址不存在");require(!"DELIVERY".equals(b.getDeliveryMethod())||address!=null,"请选择收货地址");
        Order o=new Order();o.setId(Repository.id());o.setOrderNo("XF"+LocalDateTime.now(clock).format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))+Repository.id().substring(0,10).toUpperCase(Locale.ROOT));o.setUserId(CurrentUser.id());o.setStatus("UNPAID");o.setPaymentMode(wechatPay.configured()?"WECHAT":"MOCK");o.setCreatedAt(LocalDateTime.now(clock));o.setRefundAmount(BigDecimal.ZERO);o.setRemark(b.getRemark());o.setDeliveryMethod(b.getDeliveryMethod());o.setIdempotencyKey(b.getIdempotencyKey());
        o.setConsignee(address==null?user.getNickname():address.getRecipient());o.setPhone(address==null?"":address.getPhone());o.setAddress(address==null?"到店自提":Objects.toString(address.getRegion(),"")+" "+address.getDetail());
        List<OrderItem> lines=new ArrayList<>();BigDecimal amount=BigDecimal.ZERO;
        for(CartItem c:carts){Selection s=select(c.getSkuId(),c.getBundleId(),c.getPairSkuId());if(o.getSchoolId()==null){o.setSchoolId(s.product().getSchoolId());School school=repo.get(School.class,o.getSchoolId());o.setSchoolName(school.getName());}require(o.getSchoolId().equals(s.product().getSchoolId()),"每次只能结算同一学校的商品，请分校下单");String group=s.pair()==null?null:Repository.id();OrderItem line=line(o,s.product(),s.sku(),c.getQuantity(),group);lines.add(line);amount=amount.add(line.getUnitPrice().multiply(BigDecimal.valueOf(line.getQuantity())));if(s.pair()!=null){OrderItem pair=line(o,s.pairProduct(),s.pair(),c.getQuantity(),group);lines.add(pair);amount=amount.add(pair.getUnitPrice().multiply(BigDecimal.valueOf(pair.getQuantity())));}}
        o.setAmount(money(amount));require(amount.signum()>0,"订单金额必须大于0");repo.insert(o);lines.forEach(repo::insert);
        // Submitting an unpaid order is reversible: only successful payment consumes its cart selection.
        for(CartItem cart:carts){OrderCartItem link=new OrderCartItem();link.setId(Repository.id());link.setOrderId(o.getId());link.setCartItemId(cart.getId());link.setSkuId(cart.getSkuId());link.setBundleId(cart.getBundleId());link.setPairSkuId(cart.getPairSkuId());link.setQuantity(cart.getQuantity());link.setRemainingQuantity(cart.getQuantity());repo.insert(link);}
        return view(o);
    }
    private OrderItem line(Order order,Product p,Sku s,int quantity,String group){OrderItem item=new OrderItem();item.setId(Repository.id());item.setOrderId(order.getId());item.setProductId(p.getId());item.setProductName(p.getName());item.setSkuId(s.getId());item.setSize(s.getSize());item.setImageUrl(catalog.images(p).stream().findFirst().orElse(""));item.setBundleGroup(group);item.setQuantity(quantity);item.setUnitPrice(s.getPrice());return item;}
    @Override public List<OrderView> orders(String schoolId,String status,String keyword,boolean admin){
        Map<String,Object> criteria=new LinkedHashMap<>();if(!admin)criteria.put("user_id",CurrentUser.id());if(!blank(schoolId))criteria.put("school_id",schoolId);if(!blank(status))criteria.put("status",status);
        List<Order> orders=repo.query(Order.class,criteria,List.of("order_no","consignee","phone"),keyword,"created_at",true);
        Map<String,List<OrderItem>> items=new HashMap<>();for(OrderItem item:repo.listIn(OrderItem.class,"order_id",orders.stream().map(Order::getId).toList()))items.computeIfAbsent(item.getOrderId(),key->new ArrayList<>()).add(item);
        return orders.stream().map(o->view(o,items.getOrDefault(o.getId(),List.of()))).toList();
    }
    @Override public OrderView order(String id,boolean admin){return view(owned(id,admin,false));}
    @Override @Transactional public OrderView cancel(String id,boolean admin){Order o=owned(id,admin,true);if("CANCELLED".equals(o.getStatus()))return view(o);require("UNPAID".equals(o.getStatus()),"只有待付款订单可以取消");o.setStatus("CANCELLED");repo.update(o);return view(o);}
    @Override @Transactional public OrderView pay(String id,Payment b){
        require(props.isMockPaymentEnabled(),"本地模拟支付未启用");idempotency(b.getIdempotencyKey());lockUser();Order o=owned(id,false,true);
        if(o.getPaidAt()!=null)return view(o);require("UNPAID".equals(o.getStatus()),"当前订单无法付款");
        // 超过 15 分钟支付窗口后不能再付款；订单由定时任务在 30 秒内自动取消。
        boolean expired=o.getCreatedAt()!=null&&o.getCreatedAt().isBefore(LocalDateTime.now(clock).minus(OrderExpiryScheduler.UNPAID_TTL));
        require(!expired,"支付超时，订单已取消，请重新下单");
        require(repo.list(PaymentEvent.class,Map.of("idempotency_key",b.getIdempotencyKey())).isEmpty(),"支付幂等标识已用于其他订单");
        PaymentEvent e=new PaymentEvent();e.setId(Repository.id());e.setOrderId(o.getId());e.setSchoolId(o.getSchoolId());e.setIdempotencyKey(b.getIdempotencyKey());e.setPaymentMode("MOCK");e.setAmount(o.getAmount());e.setPaidAt(LocalDateTime.now(clock));repo.insert(e);o.setPaidAt(e.getPaidAt());o.setStatus("PAID");repo.update(o);consumePaidCart(o);return view(o);
    }
    @Override @Transactional public Map<String,String> createWechatPayment(String id){
        require(wechatPay.configured(),"微信支付未配置");
        lockUser();Order o=owned(id,false,true);
        require(o.getPaidAt()==null,"订单已付款");require("UNPAID".equals(o.getStatus()),"当前订单无法付款");
        boolean expired=o.getCreatedAt()!=null&&o.getCreatedAt().isBefore(LocalDateTime.now(clock).minus(OrderExpiryScheduler.UNPAID_TTL));
        require(!expired,"支付超时，订单已取消，请重新下单");
        User user=repo.get(User.class,o.getUserId());
        require(user!=null&&!blank(user.getOpenid()),"缺少微信身份，请用微信登录后支付");
        int totalFen=o.getAmount().multiply(BigDecimal.valueOf(100)).intValue();
        String prepayId=wechatPay.createJsapiOrder(o.getOrderNo(),"校服购买",totalFen,user.getOpenid());
        return wechatPay.buildPaymentParams(prepayId);
    }
    @Override @Transactional public void handlePaidNotify(String orderNo){
        List<Order> rows=repo.list(Order.class,Map.of("order_no",orderNo));
        if(rows.isEmpty())return;
        Order o=repo.lock(Order.class,rows.get(0).getId());
        if(o.getPaidAt()!=null||!"UNPAID".equals(o.getStatus()))return;
        repo.lock(User.class,o.getUserId());
        PaymentEvent e=new PaymentEvent();e.setId(Repository.id());e.setOrderId(o.getId());e.setSchoolId(o.getSchoolId());e.setIdempotencyKey("wechat_"+orderNo);e.setPaymentMode("WECHAT");e.setAmount(o.getAmount());e.setPaidAt(LocalDateTime.now(clock));
        repo.insert(e);o.setPaidAt(e.getPaidAt());o.setStatus("PAID");repo.update(o);consumePaidCart(o);
    }
    private boolean sameSelection(OrderCartItem a,OrderCartItem b){return a.getCartItemId().equals(b.getCartItemId())&&Objects.equals(a.getSkuId(),b.getSkuId())&&Objects.equals(a.getBundleId(),b.getBundleId())&&Objects.equals(a.getPairSkuId(),b.getPairSkuId());}
    private boolean sameSelection(OrderCartItem link,CartItem cart){return Objects.equals(link.getSkuId(),cart.getSkuId())&&Objects.equals(link.getBundleId(),cart.getBundleId())&&Objects.equals(link.getPairSkuId(),cart.getPairSkuId());}
    /** Caller owns the user lock, shared with all cart edits and order creation. Never infer old orders' cart links. */
    private void consumePaidCart(Order order){
        List<OrderCartItem> paidLinks=repo.list(OrderCartItem.class,Map.of("order_id",order.getId())).stream().filter(link->link.getRemainingQuantity()>0).toList();
        if(paidLinks.isEmpty())return;
        List<OrderCartItem> overlapping=repo.listIn(OrderCartItem.class,"cart_item_id",paidLinks.stream().map(OrderCartItem::getCartItemId).toList());
        for(OrderCartItem paid:paidLinks){
            int quantity=paid.getRemainingQuantity();CartItem cart=repo.get(CartItem.class,paid.getCartItemId());
            if(cart!=null&&order.getUserId().equals(cart.getUserId())&&sameSelection(paid,cart)){
                int remaining=cart.getQuantity()-quantity;
                if(remaining<=0)repo.delete(CartItem.class,cart.getId());else{cart.setQuantity(remaining);repo.update(cart);}
            }
            // Overlapping unpaid orders refer to the same selected units. Consume each unit only once,
            // while retaining any additional units captured by a later, larger checkout.
            for(OrderCartItem link:overlapping)if(link.getRemainingQuantity()>0&&sameSelection(paid,link)){link.setRemainingQuantity(Math.max(0,link.getRemainingQuantity()-quantity));repo.update(link);}
        }
    }
    @Override @Transactional public OrderView complete(String id){Order o=owned(id,false,true);if("COMPLETED".equals(o.getStatus()))return view(o);require("SHIPPED".equals(o.getStatus()),"只有已发货订单可以确认收货");o.setStatus("COMPLETED");repo.update(o);return view(o);}
    @Override @Transactional public OrderView ship(String id,Ship body){Order o=owned(id,true,true);require("PAID".equals(o.getStatus()),"只有已付款订单可以发货");require(o.getRefundAmount().compareTo(o.getAmount())<0,"订单已全额退款，不能发货");if("DELIVERY".equals(o.getDeliveryMethod()))require(!blank(body.getTrackingNo())&&body.getTrackingNo().length()<=100,"配送订单请填写物流单号");o.setTrackingNo(body.getTrackingNo());o.setShippingNote(body.getNote());o.setStatus("SHIPPED");repo.update(o);return view(o);}
}
