package com.xiaofu.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.common.CurrentUser;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.server.mapper.Repository;
import com.xiaofu.server.service.CatalogService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** H2 verifies transactional safety. Shared-reader throughput is exercised against MySQL separately. */
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:concurrent_checkout;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "xiaofu.jwt-secret=test-only-concurrency-secret-with-at-least-thirty-two-bytes",
    "xiaofu.admin-password=TestAdmin123!","xiaofu.dev-login-enabled=true","xiaofu.mock-payment-enabled=true",
    "xiaofu.seed-file=classpath:not-present.json","xiaofu.upload-dir=target/test-uploads"
})
@AutoConfigureMockMvc
class ConcurrentCheckoutIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired Repository repo;
    @Autowired CatalogService catalog;
    @Autowired PlatformTransactionManager transactions;

    private JsonNode ok(MockHttpServletRequestBuilder request,String token,Object body)throws Exception{
        if(token!=null)request.header("Authorization","Bearer "+token);
        if(body!=null)request.contentType("application/json").content(json.writeValueAsBytes(body));
        var result=mvc.perform(request).andReturn();
        assertEquals(200,result.getResponse().getStatus(),result.getResponse().getContentAsString());
        JsonNode response=json.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(1,response.path("code").asInt(),response.toString());return response.path("data");
    }
    private record Fixture(String admin,String school,String product,String sku){}
    private Fixture fixture()throws Exception{
        String admin=ok(post("/api/admin/auth/login"),null,Map.of("username","admin","password","TestAdmin123!")).path("token").asText();
        String school=ok(post("/api/admin/schools"),admin,Map.of("name","并发测试学校-"+Repository.id(),"enabled",true)).path("id").asText();
        Map<String,Object> body=new HashMap<>(Map.of("schoolId",school,"name","并发上衣_%","category","上衣","stage","通用","part","top","saleStatus","DRAFT","sizeConfirmed",false,"imageUrls",List.of("/uploads/test.jpg")));
        String product=ok(post("/api/admin/products"),admin,body).path("id").asText();
        JsonNode saved=ok(put("/api/admin/products/"+product+"/skus"),admin,Map.of("sizeConfirmed",true,"skus",List.of(Map.of("size","150","price",80,"stockStatus","库存充足","enabled",true))));
        String sku=saved.path("skus").get(0).path("id").asText();
        body.put("saleStatus","ON_SALE");body.put("sizeConfirmed",true);ok(put("/api/admin/products/"+product),admin,body);
        return new Fixture(admin,school,product,sku);
    }
    private String user()throws Exception{return ok(post("/api/user/auth/dev-login"),null,Map.of("deviceId","concurrency-"+Repository.id(),"nickname","并发测试家长")).path("token").asText();}
    private Map<String,Object> checkout(String cart,String key){return Map.of("cartItemIds",List.of(cart),"deliveryMethod","PICKUP","idempotencyKey",key);}

    @Test void differentBuyersCanPurchaseTheSameSkuWithoutDuplicateOrdersOrStockMutation()throws Exception{
        Fixture f=fixture();int buyers=12;
        List<String> tokens=new ArrayList<>(),carts=new ArrayList<>();
        for(int i=0;i<buyers;i++){
            String token=user();tokens.add(token);
            carts.add(ok(post("/api/user/cart"),token,Map.of("skuId",f.sku(),"quantity",2)).path("id").asText());
        }
        ExecutorService pool=Executors.newFixedThreadPool(buyers);CountDownLatch start=new CountDownLatch(1);
        List<Future<String>> jobs=new ArrayList<>();
        try{
            for(int i=0;i<buyers;i++){
                final int index=i;
                jobs.add(pool.submit(()->{
                    assertTrue(start.await(5,TimeUnit.SECONDS));
                    Map<String,Object> body=checkout(carts.get(index),"parallel-order-"+index);
                    JsonNode order=ok(post("/api/user/orders"),tokens.get(index),body);
                    assertEquals(new BigDecimal("160.00"),order.path("amount").decimalValue().setScale(2));
                    assertEquals(order.path("id").asText(),ok(post("/api/user/orders"),tokens.get(index),body).path("id").asText());
                    return order.path("id").asText();
                }));
            }
            start.countDown();Set<String> ids=new HashSet<>();for(Future<String> job:jobs)ids.add(job.get(30,TimeUnit.SECONDS));
            assertEquals(buyers,ids.size());
            assertEquals(buyers,repo.list(Order.class,Map.of("school_id",f.school())).size());
            assertEquals(buyers,repo.listIn(OrderItem.class,"order_id",ids).size());
            assertEquals("库存充足",repo.get(Sku.class,f.sku()).getStockStatus());
            JsonNode listed=ok(get("/api/admin/orders").param("schoolId",f.school()).param("status","UNPAID"),f.admin(),null);
            assertEquals(buyers,listed.size());for(JsonNode order:listed)assertEquals(1,order.path("items").size());
            String orderNo=listed.get(0).path("orderNo").asText();
            assertEquals(1,ok(get("/api/admin/orders").param("schoolId",f.school()).param("keyword",orderNo),f.admin(),null).size());
            assertEquals(0,ok(get("/api/admin/orders").param("schoolId",f.school()).param("keyword","%"),f.admin(),null).size());
            assertEquals(0,ok(get("/api/user/orders").param("schoolId",f.school()),user(),null).size());
            assertTrue(repo.listIn(OrderItem.class,"order_id",List.of()).isEmpty());
        }finally{pool.shutdownNow();}
    }

    @Test void checkoutWaitsForAnAdministratorSizeEditAndSnapshotsTheCommittedPrice()throws Exception{
        Fixture f=fixture();String token=user();
        String cart=ok(post("/api/user/cart"),token,Map.of("skuId",f.sku(),"quantity",2)).path("id").asText();
        String administrator=repo.list(User.class,Map.of("role","ADMIN")).get(0).getId();
        CountDownLatch locked=new CountDownLatch(1),release=new CountDownLatch(1),buyerStarted=new CountDownLatch(1);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try{
            Future<?> editor=pool.submit(()->{
                CurrentUser.set(administrator,"ADMIN");
                try{
                    new TransactionTemplate(transactions).executeWithoutResult(transaction->{
                        assertNotNull(repo.lock(Product.class,f.product()));locked.countDown();
                        try{assertTrue(release.await(5,TimeUnit.SECONDS));}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException(interrupted);}
                        Sku sku=repo.get(Sku.class,f.sku());sku.setPrice(new BigDecimal("85.00"));
                        SkuEdit edit=new SkuEdit();edit.setSizeConfirmed(true);edit.setSkus(List.of(sku));
                        catalog.saveSkus(f.product(),edit);
                    });
                }finally{CurrentUser.clear();}
            });
            assertTrue(locked.await(5,TimeUnit.SECONDS));
            Future<JsonNode> buyer=pool.submit(()->{buyerStarted.countDown();return ok(post("/api/user/orders"),token,checkout(cart,"admin-edit-order-"+Repository.id()));});
            assertTrue(buyerStarted.await(5,TimeUnit.SECONDS));
            assertThrows(TimeoutException.class,()->buyer.get(250,TimeUnit.MILLISECONDS),"Checkout must wait while the administrator owns the product lock");
            release.countDown();editor.get(10,TimeUnit.SECONDS);
            JsonNode order=buyer.get(10,TimeUnit.SECONDS);
            assertEquals(new BigDecimal("170.00"),order.path("amount").decimalValue().setScale(2));
            assertEquals(new BigDecimal("85.00"),order.path("items").get(0).path("unitPrice").decimalValue().setScale(2));
            assertEquals("库存充足",repo.get(Sku.class,f.sku()).getStockStatus());
        }finally{release.countDown();pool.shutdownNow();}
    }
}
