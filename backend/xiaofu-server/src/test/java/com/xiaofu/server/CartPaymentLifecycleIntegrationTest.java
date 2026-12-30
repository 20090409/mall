package com.xiaofu.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.server.mapper.Repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Real controller/service/SQL transactions, isolated from the user's MySQL database. */
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:cart_payment_lifecycle;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "xiaofu.jwt-secret=test-only-cart-lifecycle-secret-at-least-thirty-two-bytes",
    "xiaofu.admin-password=TestAdmin123!","xiaofu.dev-login-enabled=true","xiaofu.mock-payment-enabled=true",
    "xiaofu.seed-file=classpath:not-present.json","xiaofu.upload-dir=target/test-uploads"
})
@AutoConfigureMockMvc
class CartPaymentLifecycleIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired Repository repo;
    private String token,userId;
    private School school;
    private Product top,bottom;
    private Sku top150,top155,bottom150,bottom155;

    private JsonNode request(MockHttpServletRequestBuilder request,Object body)throws Exception{
        if(token!=null)request.header("Authorization","Bearer "+token);
        if(body!=null)request.contentType("application/json").content(json.writeValueAsBytes(body));
        var result=mvc.perform(request).andReturn();
        assertEquals(200,result.getResponse().getStatus(),result.getResponse().getContentAsString());
        return json.readTree(result.getResponse().getContentAsByteArray());
    }
    private JsonNode ok(MockHttpServletRequestBuilder request,Object body)throws Exception{
        JsonNode result=request(request,body);assertEquals(1,result.path("code").asInt(),result.toString());return result.path("data");
    }
    private School school(){
        School row=new School();row.setId(Repository.id());row.setName("付款购物车测试-"+row.getId());row.setSortOrder(0);row.setEnabled(true);row.setDemo(false);repo.insert(row);return row;
    }
    private Product product(School school,String part){
        Product row=new Product();row.setId(Repository.id());row.setSchoolId(school.getId());row.setName("付款测试"+part);row.setCategory("上衣");row.setStage("通用");row.setPart(part);row.setSaleStatus("ON_SALE");row.setSizeConfirmed(true);row.setImageUrlsJson("[]");row.setSmallPrice(new BigDecimal("80.00"));row.setLargePrice(new BigDecimal("85.00"));repo.insert(row);return row;
    }
    private Sku sku(Product product,String size){
        Sku row=new Sku();row.setId(Repository.id());row.setProductId(product.getId());row.setSize(size);row.setStockStatus("库存充足");row.setEnabled(true);row.setPrice(new BigDecimal("80.00"));repo.insert(row);return row;
    }
    @BeforeEach void setup()throws Exception{
        JsonNode login=ok(post("/api/user/auth/dev-login"),Map.of("deviceId","cart-payment-"+Repository.id(),"nickname","付款流程测试"));
        token=login.path("token").asText();userId=login.path("user").path("id").asText();
        school=school();top=product(school,"top");bottom=product(school,"bottom");
        top150=sku(top,"150");top155=sku(top,"155");bottom150=sku(bottom,"150");bottom155=sku(bottom,"155");
    }
    private String add(Sku sku,int quantity)throws Exception{return ok(post("/api/user/cart"),Map.of("skuId",sku.getId(),"quantity",quantity)).path("id").asText();}
    private JsonNode order(String... carts)throws Exception{return ok(post("/api/user/orders"),Map.of("cartItemIds",List.of(carts),"deliveryMethod","PICKUP","idempotencyKey","order-"+Repository.id()));}
    private JsonNode pay(String order)throws Exception{return ok(post("/api/user/orders/"+order+"/mock-pay"),Map.of("idempotencyKey","pay-"+Repository.id()));}
    private List<CartItem> cart(){return repo.list(CartItem.class,Map.of("user_id",userId));}
    private List<OrderCartItem> links(String order){return repo.list(OrderCartItem.class,Map.of("order_id",order));}

    @Test void submittedButUnpaidAndCancelledOrdersKeepTheCart()throws Exception{
        String cartId=add(top150,2);CartItem before=repo.get(CartItem.class,cartId);
        JsonNode order=order(cartId);String orderId=order.path("id").asText();
        assertEquals("UNPAID",order.path("status").asText());assertEquals(before,repo.get(CartItem.class,cartId));
        assertEquals(1,ok(get("/api/user/cart"),null).size());assertEquals("UNPAID",ok(get("/api/user/orders/"+orderId),null).path("status").asText());
        assertEquals(2,links(orderId).get(0).getQuantity());assertEquals(2,links(orderId).get(0).getRemainingQuantity());
        assertEquals("CANCELLED",ok(post("/api/user/orders/"+orderId+"/cancel"),null).path("status").asText());
        assertEquals(before,repo.get(CartItem.class,cartId));
        assertEquals(0,request(post("/api/user/orders/"+orderId+"/mock-pay"),Map.of("idempotencyKey","cancelled-"+Repository.id())).path("code").asInt());
        assertEquals(before,repo.get(CartItem.class,cartId));
    }

    @Test void paymentOnlyRemovesPurchasedRowsAndLeavesOtherSchoolsAndSelections()throws Exception{
        String purchased=add(top150,2),unselected=add(top155,1);
        ok(put("/api/user/cart/"+unselected),Map.of("selected",false));
        String otherSchool=add(sku(product(school(),"top"),"150"),3);
        JsonNode order=order(purchased);String addedLater=add(bottom150,4);
        assertEquals("PAID",pay(order.path("id").asText()).path("status").asText());
        assertNull(repo.get(CartItem.class,purchased));assertEquals(3,cart().size());
        assertFalse(repo.get(CartItem.class,unselected).getSelected());assertEquals(1,repo.get(CartItem.class,unselected).getQuantity());
        assertEquals(3,repo.get(CartItem.class,otherSchool).getQuantity());assertEquals(4,repo.get(CartItem.class,addedLater).getQuantity());
        assertEquals(0,links(order.path("id").asText()).get(0).getRemainingQuantity());
    }

    @Test void duplicatePaymentsNeverConsumeNewlyReaddedItems()throws Exception{
        String cartId=add(top150,1),orderId=order(cartId).path("id").asText();pay(orderId);
        String readded=add(top150,3);assertNotEquals(cartId,readded);
        assertEquals("PAID",pay(orderId).path("status").asText());
        assertEquals(3,repo.get(CartItem.class,readded).getQuantity());assertEquals(1,repo.list(PaymentEvent.class,Map.of("order_id",orderId)).size());
    }

    @Test void increasingQuantityAfterSubmissionRetainsOnlyTheAdditionalUnits()throws Exception{
        String cartId=add(top150,2),orderId=order(cartId).path("id").asText();
        ok(put("/api/user/cart/"+cartId),Map.of("quantity",5));pay(orderId);
        assertEquals(3,repo.get(CartItem.class,cartId).getQuantity());
        assertEquals(2,links(orderId).get(0).getQuantity());assertEquals(0,links(orderId).get(0).getRemainingQuantity());
        assertEquals(2,repo.list(OrderItem.class,Map.of("order_id",orderId)).get(0).getQuantity());
    }

    @Test void decreasingQuantityBeforePaymentDoesNotMakeItNegative()throws Exception{
        String cartId=add(top150,4),orderId=order(cartId).path("id").asText();
        ok(put("/api/user/cart/"+cartId),Map.of("quantity",1));pay(orderId);
        assertNull(repo.get(CartItem.class,cartId));assertEquals(4,repo.list(OrderItem.class,Map.of("order_id",orderId)).get(0).getQuantity());
    }

    @Test void changingSizesOrDeletingAndReaddingNeverDeletesTheReplacement()throws Exception{
        String changed=add(top150,2),firstOrder=order(changed).path("id").asText();
        ok(put("/api/user/cart/"+changed),Map.of("skuId",top155.getId()));pay(firstOrder);
        assertEquals(top155.getId(),repo.get(CartItem.class,changed).getSkuId());assertEquals(2,repo.get(CartItem.class,changed).getQuantity());
        String secondOrder=order(changed).path("id").asText();ok(delete("/api/user/cart/"+changed),null);
        String replacement=add(top155,3);pay(secondOrder);
        assertEquals(3,repo.get(CartItem.class,replacement).getQuantity());
    }

    @Test void bundlePairSizeChangesKeepTheNewSelection()throws Exception{
        Bundle bundle=new Bundle();bundle.setId(Repository.id());bundle.setSchoolId(school.getId());bundle.setName("测试套装");bundle.setTopProductId(top.getId());bundle.setBottomProductId(bottom.getId());bundle.setEnabled(true);repo.insert(bundle);
        String cartId=ok(post("/api/user/cart"),Map.of("skuId",top150.getId(),"bundleId",bundle.getId(),"pairSkuId",bottom150.getId(),"quantity",2)).path("id").asText();
        String orderId=order(cartId).path("id").asText();ok(put("/api/user/cart/"+cartId),Map.of("pairSkuId",bottom155.getId()));pay(orderId);
        assertEquals(bottom155.getId(),repo.get(CartItem.class,cartId).getPairSkuId());assertEquals(2,repo.get(CartItem.class,cartId).getQuantity());
        assertEquals(2,repo.list(OrderItem.class,Map.of("order_id",orderId)).size());
    }

    @Test void equalOverlappingUnpaidOrdersOnlyConsumeOnceAndRetainLaterAdditions()throws Exception{
        String cartId=add(top150,2),first=order(cartId).path("id").asText(),second=order(cartId).path("id").asText();
        ok(put("/api/user/cart/"+cartId),Map.of("quantity",4));pay(first);
        assertEquals(2,repo.get(CartItem.class,cartId).getQuantity());assertEquals(0,links(second).get(0).getRemainingQuantity());
        pay(second);assertEquals(2,repo.get(CartItem.class,cartId).getQuantity());assertEquals("PAID",repo.get(Order.class,second).getStatus());
    }

    @Test void largerOverlappingCheckoutConsumesItsAdditionalSnapshotUnits()throws Exception{
        String cartId=add(top150,2),first=order(cartId).path("id").asText();
        ok(put("/api/user/cart/"+cartId),Map.of("quantity",4));String second=order(cartId).path("id").asText();
        pay(first);assertEquals(2,repo.get(CartItem.class,cartId).getQuantity());assertEquals(2,links(second).get(0).getRemainingQuantity());
        assertEquals(4,links(second).get(0).getQuantity());pay(second);assertNull(repo.get(CartItem.class,cartId));
    }

    @Test void concurrentOverlappingPaymentsPreserveUnorderedExtraUnits()throws Exception{
        String cartId=add(top150,2),first=order(cartId).path("id").asText();
        ok(put("/api/user/cart/"+cartId),Map.of("quantity",4));String second=order(cartId).path("id").asText();
        ok(put("/api/user/cart/"+cartId),Map.of("quantity",6));
        ExecutorService pool=Executors.newFixedThreadPool(2);CountDownLatch start=new CountDownLatch(1);
        try{
            Future<?> a=pool.submit(()->{assertTrue(start.await(5,TimeUnit.SECONDS));return pay(first);});
            Future<?> b=pool.submit(()->{assertTrue(start.await(5,TimeUnit.SECONDS));return pay(second);});
            start.countDown();a.get(10,TimeUnit.SECONDS);b.get(10,TimeUnit.SECONDS);
        }finally{pool.shutdownNow();}
        assertEquals(2,repo.get(CartItem.class,cartId).getQuantity());assertEquals(0,links(first).get(0).getRemainingQuantity());assertEquals(0,links(second).get(0).getRemainingQuantity());
    }

    @Test void payingAnOldOrderWithoutCartLinksDoesNotGuessWhichCartToDelete()throws Exception{
        String cartId=add(top150,2),orderId=order(cartId).path("id").asText();
        for(OrderCartItem link:links(orderId))repo.delete(OrderCartItem.class,link.getId());
        pay(orderId);assertEquals(2,repo.get(CartItem.class,cartId).getQuantity());assertTrue(links(orderId).isEmpty());
    }
}
