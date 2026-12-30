package com.xiaofu.server.service.impl;
import com.xiaofu.common.CurrentUser;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.server.mapper.Repository;
import com.xiaofu.server.mapper.StatisticsMapper;
import com.xiaofu.server.pay.WechatPayService;
import com.xiaofu.server.service.BusinessService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static com.xiaofu.common.BusinessException.require;
import static com.xiaofu.server.service.impl.CatalogServiceImpl.*;
@Service
public class BusinessServiceImpl implements BusinessService {
    private final Repository repo;private final ShopServiceImpl shop;private final Clock clock;private final StatisticsMapper statistics;private final WechatPayService wechatPay;
    public BusinessServiceImpl(Repository repo,ShopServiceImpl shop,Clock clock,StatisticsMapper statistics,WechatPayService wechatPay){this.repo=repo;this.shop=shop;this.clock=clock;this.statistics=statistics;this.wechatPay=wechatPay;}
    @Override public List<Aftersale> aftersales(String schoolId,String status,boolean admin){return repo.list(Aftersale.class,admin?Map.of():Map.of("user_id",CurrentUser.id())).stream().filter(a->blank(schoolId)||schoolId.equals(a.getSchoolId())).filter(a->blank(status)||status.equals(a.getStatus())).sorted(Comparator.comparing(Aftersale::getCreatedAt).reversed()).peek(a->a.setUserId(null)).toList();}
    private BigDecimal lineAmount(OrderItem item){return item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()));}
    private BigDecimal reserved(List<Aftersale> all,String excluded){return all.stream().filter(a->!a.getId().equals(excluded)&&"REFUND".equals(a.getType())&&Set.of("REQUESTED","APPROVED").contains(a.getStatus())).map(Aftersale::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);}
    @Override @Transactional public Aftersale request(AfterRequest b){
        Order o=shop.owned(b.getOrderId(),false,true);require(o.getPaidAt()!=null&&!"CANCELLED".equals(o.getStatus()),"只有已付款订单可以申请售后");
        OrderItem item=repo.get(OrderItem.class,b.getOrderItemId());require(item!=null&&o.getId().equals(item.getOrderId()),"售后商品不属于当前订单");require("REFUND".equals(b.getType())||"EXCHANGE".equals(b.getType()),"请选择退费或换码");require(!blank(b.getReason())&&b.getReason().length()<=2000,"请填写售后原因，最多2000字");
        List<Aftersale> all=repo.list(Aftersale.class,Map.of("order_id",o.getId()));require(all.stream().noneMatch(a->a.getOrderItemId().equals(item.getId())&&Set.of("REQUESTED","APPROVED").contains(a.getStatus())),"当前商品已有待处理的售后申请");
        BigDecimal amount=BigDecimal.ZERO;
        if("REFUND".equals(b.getType())){
            BigDecimal lineRefunded=all.stream().filter(a->a.getOrderItemId().equals(item.getId())&&"REFUND".equals(a.getType())&&"COMPLETED".equals(a.getStatus())).map(Aftersale::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);
            BigDecimal maximum=lineAmount(item).subtract(lineRefunded).min(o.getAmount().subtract(o.getRefundAmount()).subtract(reserved(all,"")));
            amount=money(b.getAmount()==null?maximum:b.getAmount());require(amount.signum()>0&&amount.compareTo(maximum)<=0,"退款金额超过该商品或订单的可退金额");
        }else {
            BigDecimal refunded=all.stream().filter(a->a.getOrderItemId().equals(item.getId())&&"REFUND".equals(a.getType())&&"COMPLETED".equals(a.getStatus())).map(Aftersale::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);
            require(refunded.compareTo(lineAmount(item))<0&&o.getRefundAmount().compareTo(o.getAmount())<0,"已全额退款的商品不能再申请换码");validateExchange(item,b.getTargetSize());
        }
        Aftersale a=new Aftersale();a.setId(Repository.id());a.setUserId(CurrentUser.id());a.setOrderId(o.getId());a.setOrderNo(o.getOrderNo());a.setSchoolId(o.getSchoolId());a.setSchoolName(o.getSchoolName());a.setOrderItemId(item.getId());a.setProductName(item.getProductName());a.setType(b.getType());a.setStatus("REQUESTED");a.setReason(b.getReason());a.setTargetSize("EXCHANGE".equals(b.getType())?b.getTargetSize():null);a.setAmount(amount);a.setCreatedAt(LocalDateTime.now(clock));a.setUpdatedAt(a.getCreatedAt());repo.insert(a);
        if("REFUND".equals(b.getType())&&"PAID".equals(o.getStatus())){a.setStatus("COMPLETED");a.setNote("商家未发货，自动退款");a.setUpdatedAt(LocalDateTime.now(clock));repo.update(a);doRefund(o,a,amount);}
        a.setUserId(null);return a;
    }
    private void doRefund(Order o,Aftersale a,BigDecimal amount){
        RefundEvent e=new RefundEvent();e.setId(Repository.id());e.setOrderId(o.getId());e.setSchoolId(o.getSchoolId());e.setAftersaleId(a.getId());e.setAmount(amount);e.setRefundedAt(LocalDateTime.now(clock));repo.insert(e);o.setRefundAmount(o.getRefundAmount().add(amount));repo.update(o);
        if(wechatPay.configured()&&"WECHAT".equals(o.getPaymentMode())){
            wechatPay.refund(o.getOrderNo(),"R"+a.getId().substring(0,28),amount.multiply(BigDecimal.valueOf(100)).intValue(),o.getAmount().multiply(BigDecimal.valueOf(100)).intValue());
        }
    }
    private void validateExchange(OrderItem item,String size){require(!blank(size)&&!size.equals(item.getSize()),"请选择不同的目标尺码");require(repo.list(Sku.class,Map.of("product_id",item.getProductId())).stream().anyMatch(s->size.equals(s.getSize())&&Boolean.TRUE.equals(s.getEnabled())&&!"缺货".equals(s.getStockStatus())),"目标尺码须为同一商品已启用且非缺货的尺码");}
    @Override @Transactional public Aftersale process(String id,AfterProcess b){
        Aftersale initial=repo.get(Aftersale.class,id);require(initial!=null,"售后申请不存在");Order o=repo.lock(Order.class,initial.getOrderId());Aftersale a=repo.lock(Aftersale.class,id);
        require(b.getStatus()!=null&&Set.of("APPROVED","REJECTED","COMPLETED").contains(b.getStatus()),"售后处理状态不正确");
        maxLength(b.getNote(),2000,"处理备注");
        if(a.getStatus().equals(b.getStatus())){a.setUserId(null);return a;}
        require(("REQUESTED".equals(a.getStatus())&&Set.of("APPROVED","REJECTED").contains(b.getStatus()))||("APPROVED".equals(a.getStatus())&&"COMPLETED".equals(b.getStatus())),"售后状态变化不正确，请先审核再完成");
        if("REFUND".equals(a.getType())&&!"REJECTED".equals(b.getStatus())){
            BigDecimal amount=money(b.getRefundAmount()==null?a.getAmount():b.getRefundAmount());require(amount.signum()>0&&amount.compareTo(a.getAmount())<=0,"处理退款金额须大于0且不能超过申请/审批金额");
            List<Aftersale> all=repo.list(Aftersale.class,Map.of("order_id",o.getId()));require(amount.compareTo(o.getAmount().subtract(o.getRefundAmount()).subtract(reserved(all,a.getId())))<=0,"订单剩余可退金额不足");a.setAmount(amount);
            if("COMPLETED".equals(b.getStatus())){
                doRefund(o,a,amount);
            }
        }else if("EXCHANGE".equals(a.getType())&&"COMPLETED".equals(b.getStatus()))validateExchange(repo.get(OrderItem.class,a.getOrderItemId()),a.getTargetSize());
        a.setStatus(b.getStatus());a.setNote(b.getNote());a.setUpdatedAt(LocalDateTime.now(clock));repo.update(a);a.setUserId(null);return a;
    }
    private List<Map<String,Object>> daily(String schoolId,LocalDate start,LocalDate end){
        var payments=statistics.payments(schoolId,start.atStartOfDay(),end.plusDays(1).atStartOfDay());var refunds=statistics.refunds(schoolId,start.atStartOfDay(),end.plusDays(1).atStartOfDay());
        Map<String,StatisticsMapper.DailyPayment> paid=new HashMap<>();payments.forEach(p->paid.put(p.getDate(),p));Map<String,BigDecimal> refunded=new HashMap<>();refunds.forEach(r->refunded.put(r.getDate(),r.getAmount()));List<Map<String,Object>> days=new ArrayList<>();
        for(LocalDate date=start;!date.isAfter(end);date=date.plusDays(1)){var payment=paid.get(date.toString());BigDecimal amount=payment==null?BigDecimal.ZERO:payment.getAmount(),refund=refunded.getOrDefault(date.toString(),BigDecimal.ZERO);days.add(Map.of("date",date.toString(),"amount",amount,"refundAmount",refund,"netAmount",amount.subtract(refund),"orderCount",payment==null?0L:payment.getOrderCount()));}return days;
    }
    private BigDecimal sum(List<Map<String,Object>> days,String key){return days.stream().map(d->(BigDecimal)d.get(key)).reduce(BigDecimal.ZERO,BigDecimal::add);}
    @Override @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Map<String,Object> summary(String schoolId){LocalDate today=LocalDate.now(clock),month=today.withDayOfMonth(1);List<Map<String,Object>> days=daily(schoolId,month,today);Map<String,Object> current=days.get(days.size()-1),out=new LinkedHashMap<>();out.put("todayAmount",current.get("amount"));out.put("todayOrderCount",current.get("orderCount"));out.put("monthAmount",sum(days,"amount"));out.put("monthOrderCount",days.stream().mapToLong(d->((Number)d.get("orderCount")).longValue()).sum());out.put("todayRefund",current.get("refundAmount"));out.put("monthRefund",sum(days,"refundAmount"));out.put("paymentMode","MOCK");out.put("date",today.toString());out.put("timeZone","Asia/Shanghai");return out;}
    @Override @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ) public Map<String,Object> trend(String schoolId,String range){
        require(range!=null&&Set.of("7","30","month").contains(range),"趋势范围须为7、30或month");LocalDate today=LocalDate.now(clock),start="month".equals(range)?today.withDayOfMonth(1):today.minusDays(Integer.parseInt(range)-1L);List<Map<String,Object>> days=daily(schoolId,start,today);
        BigDecimal amount=sum(days,"amount"),refund=sum(days,"refundAmount");return Map.of("startDate",start.toString(),"endDate",today.toString(),"totalAmount",amount,"refundAmount",refund,"netAmount",amount.subtract(refund),"days",days);
    }
}
