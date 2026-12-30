package com.xiaofu.server;

import com.fasterxml.jackson.databind.*;
import com.xiaofu.pojo.Entities.User;
import com.xiaofu.server.mapper.Repository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:device_concurrency;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
    "xiaofu.jwt-secret=only-for-test-secret-over-thirty-two-bytes","xiaofu.admin-password=TestAdmin123!",
    "xiaofu.dev-login-enabled=true","xiaofu.mock-payment-enabled=true","xiaofu.seed-file=classpath:not-present.json","xiaofu.upload-dir=target/test-uploads"
})
@AutoConfigureMockMvc
class ConcurrentDeviceLoginTest {
    @Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired Repository repo;
    JsonNode postJson(String path,Map<String,String> body)throws Exception{
        var response=mvc.perform(post(path).contentType("application/json").content(json.writeValueAsBytes(body))).andReturn().getResponse();
        assertEquals(200,response.getStatus());return json.readTree(response.getContentAsByteArray());
    }
    @Test void simultaneousFirstVisitsConvergeWithoutCreatingAPasswordCredential()throws Exception{
        var barrier=new CyclicBarrier(8);ExecutorService pool=Executors.newFixedThreadPool(8);
        Set<String> ids=new HashSet<>();
        try{
            List<Callable<String>> calls=new ArrayList<>();
            for(int i=0;i<8;i++)calls.add(()->{barrier.await(5,TimeUnit.SECONDS);var response=postJson("/api/user/auth/dev-login",Map.of("deviceId","device-concurrent-same-001","nickname","测试"));assertEquals(1,response.path("code").asInt(),response.toString());return response.path("data").path("user").path("id").asText();});
            for(var future:pool.invokeAll(calls))ids.add(future.get(10,TimeUnit.SECONDS));
        }finally{pool.shutdownNow();}
        assertEquals(1,ids.size());
        User device=repo.get(User.class,ids.iterator().next());assertTrue(device.getPasswordHash().startsWith("!DEV_ONLY!"));
        assertEquals(0,postJson("/api/user/auth/login",Map.of("username",device.getUsername(),"password","arbitrary-test-password")).path("code").asInt());
        assertEquals(1,postJson("/api/user/auth/register",Map.of("username","real_password_user","password","NormalPass123!")).path("code").asInt());
        User real=repo.list(User.class,Map.of("username","real_password_user")).get(0);
        assertTrue(real.getPasswordHash().startsWith("$2a$11$")||real.getPasswordHash().startsWith("$2b$11$"));
        assertEquals(1,postJson("/api/user/auth/login",Map.of("username","real_password_user","password","NormalPass123!")).path("code").asInt());
    }
}
