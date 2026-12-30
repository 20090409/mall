package com.xiaofu.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.server.mapper.Repository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:mall;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "xiaofu.jwt-secret=test-only-secret-with-at-least-thirty-two-bytes",
    "xiaofu.admin-password=TestAdmin123!","xiaofu.dev-login-enabled=true","xiaofu.mock-payment-enabled=true",
    "xiaofu.seed-file=classpath:not-present.json","xiaofu.upload-dir=target/test-uploads"
})
@AutoConfigureMockMvc
class CommerceIntegrationTest {
    @Configuration @Import(XiaofuApplication.class)
    static class FixedTime {
        @Bean @Primary Clock testClock(){return Clock.fixed(Instant.parse("2026-12-02T02:00:00Z"),ZoneId.of("Asia/Shanghai"));}
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired Repository repo;
    JsonNode request(MockHttpServletRequestBuilder req,String token,Object body)throws Exception{
        if(token!=null)req.header("Authorization","Bearer "+token);
        if(body!=null)req.contentType("application/json").content(json.writeValueAsBytes(body));
        var result=mvc.perform(req).andReturn();assertEquals(200,result.getResponse().getStatus(),result.getResponse().getContentAsString());
        return json.readTree(result.getResponse().getContentAsByteArray());
    }
    JsonNode ok(MockHttpServletRequestBuilder req,String token,Object body)throws Exception{JsonNode result=request(req,token,body);assertEquals(1,result.path("code").asInt(),result.toString());return result.path("data");}
    String user(String device)throws Exception{return ok(post("/api/user/auth/dev-login"),null,Map.of("deviceId",device,"nickname","测试用户")).path("token").asText();}
    @Test void authenticatedCommerceAndRefundLedgerRemainConsistent()throws Exception{
        assertEquals(401,mvc.perform(get("/api/admin/orders")).andReturn().getResponse().getStatus());
        String admin=ok(post("/api/admin/auth/login"),null,Map.of("username","admin","password","TestAdmin123!")).path("token").asText();
        String user=user("device-test-user-000001"),other=user("device-test-user-000002");
        assertEquals(403,mvc.perform(get("/api/admin/orders").header("Authorization","Bearer "+user)).andReturn().getResponse().getStatus());
        String school=ok(post("/api/admin/schools"),admin,Map.of("name","测试学校","enabled",true)).path("id").asText();
        Map<String,Object> product=new HashMap<>(Map.of("schoolId",school,"name","测试上装","category","上衣","stage","通用","part","top","saleStatus","DRAFT","sizeConfirmed",false,"imageUrls",List.of("/uploads/test.jpg")));
        String productId=ok(post("/api/admin/products"),admin,product).path("id").asText();
        assertEquals(0,ok(get("/api/public/products").param("schoolId",school),null,null).size());
        JsonNode saved=ok(put("/api/admin/products/"+productId+"/skus"),admin,Map.of("sizeConfirmed",true,"skus",List.of(Map.of("size","150","price",80,"stockStatus","库存充足","enabled",true),Map.of("size","155","price",85,"stockStatus","库存紧张","enabled",true))));
        String skuId=saved.path("skus").get(0).path("id").asText();
        product.put("saleStatus","ON_SALE");product.put("sizeConfirmed",true);ok(put("/api/admin/products/"+productId),admin,product);
        assertEquals(0,request(post("/api/user/cart"),user,Map.of("skuId",skuId,"quantity",1.5)).path("code").asInt());
        assertEquals(0,request(get("/api/public/products/"+productId).param("schoolId","other-school"),null,null).path("code").asInt());
        String cart=ok(post("/api/user/cart"),user,Map.of("skuId",skuId,"quantity",1)).path("id").asText();
        String address=ok(post("/api/user/addresses"),user,Map.of("recipient","家长","phone","13800138000","region","赤峰","detail","学校门口","isDefault",true)).path("id").asText();
        assertEquals(0,request(put("/api/user/addresses/"+address),other,Map.of("recipient","错误用户")).path("code").asInt());
        Map<String,Object> checkout=Map.of("cartItemIds",List.of(cart),"addressId",address,"deliveryMethod","DELIVERY","idempotencyKey","order-test-00001","amount",1);
        JsonNode order=ok(post("/api/user/orders"),user,checkout);String orderId=order.path("id").asText();
        assertEquals(0,request(post("/api/user/orders/"+orderId+"/mock-pay"),user,null).path("code").asInt());
        assertEquals(0,request(post("/api/user/orders/"+orderId+"/mock-pay"),user,Map.of()).path("code").asInt());
        assertEquals(80,order.path("amount").asInt());assertEquals(orderId,ok(post("/api/user/orders"),user,checkout).path("id").asText());
        assertEquals(0,request(get("/api/user/orders/"+orderId),other,null).path("code").asInt());
        ExecutorService executor=Executors.newFixedThreadPool(6);
        try{
            List<Callable<JsonNode>> jobs=new ArrayList<>();for(int n=0;n<6;n++)jobs.add(()->ok(post("/api/user/orders/"+orderId+"/mock-pay"),user,Map.of("idempotencyKey","payment-test-00001")));
            for(Future<JsonNode> future:executor.invokeAll(jobs))assertEquals("PAID",future.get().path("status").asText());
        }finally{executor.shutdownNow();}
        assertEquals(1,repo.list(PaymentEvent.class).size());
        JsonNode after=ok(post("/api/user/aftersales"),user,Map.of("orderId",orderId,"orderItemId",order.path("items").get(0).path("id").asText(),"type","REFUND","reason","部分退款测试","amount",25));
        String afterPath="/api/admin/aftersales/"+after.path("id").asText()+"/process";
        assertEquals("COMPLETED",after.path("status").asText()); // 商家未发货：退款申请自动完成
        assertEquals(0,request(put(afterPath),admin,null).path("code").asInt());assertEquals(0,request(put(afterPath),admin,Map.of()).path("code").asInt());
        assertEquals(0,request(put(afterPath),admin,Map.of("status","APPROVED")).path("code").asInt());
        assertEquals(1,repo.list(RefundEvent.class).size());
        JsonNode summary=ok(get("/api/admin/statistics/summary").param("schoolId",school),admin,null);
        assertEquals(80,summary.path("todayAmount").asInt());assertEquals(25,summary.path("todayRefund").asInt());assertEquals(1,summary.path("todayOrderCount").asInt());assertEquals("2026-12-02",summary.path("date").asText());
        JsonNode trend=ok(get("/api/admin/statistics/trend").param("schoolId",school).param("range","7"),admin,null);
        assertEquals(7,trend.path("days").size());assertEquals(55,trend.path("netAmount").asInt());
        assertEquals("库存充足",repo.get(Sku.class,skuId).getStockStatus());assertEquals(2,repo.list(StockChange.class).size());
        String retiredCart=ok(post("/api/user/cart"),user,Map.of("skuId",skuId,"quantity",1)).path("id").asText();
        JsonNode remaining=saved.path("skus").get(1);
        ok(put("/api/admin/products/"+productId+"/skus"),admin,Map.of("sizeConfirmed",true,"skus",List.of(Map.of("id",remaining.path("id").asText(),"size","155","price",85,"stockStatus","库存紧张","enabled",true))));
        JsonNode retired=ok(put("/api/user/cart/"+retiredCart),user,Map.of("selected",false));
        assertFalse(retired.path("selected").asBoolean());assertFalse(retired.path("enabled").asBoolean());assertEquals(school,retired.path("schoolId").asText());assertEquals("测试上装",retired.path("productName").asText());
        assertEquals(0,request(put("/api/user/cart/"+retiredCart),user,Map.of("quantity",2)).path("code").asInt());
        PaymentEvent oldPayment=repo.list(PaymentEvent.class).get(0);oldPayment.setPaidAt(LocalDateTime.parse("2026-11-30T23:59:59.999"));repo.update(oldPayment);
        Order oldOrder=repo.get(Order.class,orderId);oldOrder.setPaidAt(oldPayment.getPaidAt());repo.update(oldOrder);
        JsonNode crossMonth=ok(get("/api/admin/statistics/summary").param("schoolId",school),admin,null);
        assertEquals(0,crossMonth.path("todayAmount").asInt());assertEquals(0,crossMonth.path("monthAmount").asInt());assertEquals(25,crossMonth.path("monthRefund").asInt());
        JsonNode monthTrend=ok(get("/api/admin/statistics/trend").param("schoolId",school).param("range","month"),admin,null);
        assertEquals(2,monthTrend.path("days").size());assertEquals(-25,monthTrend.path("netAmount").asInt());
        JsonNode seven=ok(get("/api/admin/statistics/trend").param("schoolId",school).param("range","7"),admin,null);
        assertEquals(80,seven.path("totalAmount").asInt());assertEquals(-25,seven.path("days").get(6).path("netAmount").asInt());
    }
}
