package com.xiaofu.server.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import java.io.IOException;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class CapacityProtectionTest {
    @Test void overloadIsBoundedAndCapacityIsReleasedAfterFailures()throws Exception{
        AppProperties p=new AppProperties();p.setMaxConcurrentRequests(1);
        var filter=new RequestCapacityFilter(p,new ObjectMapper());
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try{
            Future<?> first=executor.submit(()->{
                try{filter.doFilter(new MockHttpServletRequest("GET","/api/public/schools"),new MockHttpServletResponse(),(req,res)->{entered.countDown();try{release.await(3,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}});}catch(Exception e){throw new RuntimeException(e);}
            });
            assertTrue(entered.await(3,TimeUnit.SECONDS));
            var rejected=new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("GET","/api/public/schools"),rejected,(req,res)->fail("Excess request reached the database path"));
            assertEquals(503,rejected.getStatus());assertEquals("1",rejected.getHeader("Retry-After"));
            var health=new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("GET","/api/health"),health,(req,res)->res.getWriter().write("UP"));
            assertEquals("UP",health.getContentAsString());
            release.countDown();first.get(3,TimeUnit.SECONDS);
            assertThrows(IOException.class,()->filter.doFilter(new MockHttpServletRequest("GET","/api/public/schools"),new MockHttpServletResponse(),(req,res)->{throw new IOException("test");}));
            var next=new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("GET","/api/public/schools"),next,(req,res)->res.getWriter().write("OK"));
            assertEquals("OK",next.getContentAsString());
        }finally{release.countDown();executor.shutdownNow();}
    }
    @Test void passwordWorkHasABoundedQueueAndReleasesItsSlot()throws Exception{
        AppProperties p=new AppProperties();p.setPasswordWorkers(1);p.setPasswordWaitMillis(10);
        var limiter=new PasswordWorkLimiter(p);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        try{
            Future<?> first=executor.submit(()->limiter.execute(()->{entered.countDown();try{release.await(3,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}return true;}));
            assertTrue(entered.await(3,TimeUnit.SECONDS));
            assertThrows(ServiceBusyException.class,()->limiter.execute(()->true));
            release.countDown();first.get(3,TimeUnit.SECONDS);
            assertThrows(IllegalStateException.class,()->limiter.execute(()->{throw new IllegalStateException("test");}));
            assertEquals("available",limiter.execute(()->"available"));
        }finally{release.countDown();executor.shutdownNow();}
    }
}
