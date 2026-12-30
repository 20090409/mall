package com.xiaofu.server.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class PublicCatalogCacheTest {
    private static final TypeReference<List<Map<String,String>>> TYPE=new TypeReference<>(){};
    private final ObjectMapper json=new ObjectMapper();

    private static List<Map<String,String>> value(String name){return new ArrayList<>(List.of(new java.util.HashMap<>(Map.of("name",name))));}
    private static void await(CountDownLatch latch){try{assertTrue(latch.await(5,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}}

    @Test void concurrentMissesUseOneLoaderAndReturnIndependentSnapshots()throws Exception{
        PublicCatalogCache cache=new PublicCatalogCache(json);
        AtomicInteger calls=new AtomicInteger();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        ExecutorService workers=Executors.newFixedThreadPool(24);
        try{
            List<Future<List<Map<String,String>>>> jobs=new ArrayList<>();
            for(int i=0;i<24;i++)jobs.add(workers.submit(()->cache.get("school:s1",TYPE,()->{calls.incrementAndGet();entered.countDown();await(release);return value("original");})));
            await(entered);release.countDown();
            List<Map<String,String>> first=jobs.get(0).get(5,TimeUnit.SECONDS);first.get(0).put("name","changed");
            for(int i=1;i<jobs.size();i++)assertEquals("original",jobs.get(i).get(5,TimeUnit.SECONDS).get(0).get("name"));
            assertEquals("original",cache.get("school:s1",TYPE,()->value("unexpected")).get(0).get("name"));
            assertEquals(1,calls.get());
        }finally{release.countDown();workers.shutdownNow();}
    }

    @Test void invalidationDuringLoadCannotRepublishOldData()throws Exception{
        PublicCatalogCache cache=new PublicCatalogCache(json);AtomicInteger calls=new AtomicInteger();
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        ExecutorService worker=Executors.newSingleThreadExecutor();
        try{
            Future<List<Map<String,String>>> oldRead=worker.submit(()->cache.get("products:s1",TYPE,()->{
                if(calls.incrementAndGet()==1){entered.countDown();await(release);return value("old");}
                return value("new");
            }));
            await(entered);cache.invalidateAfterCommit();
            assertEquals("new",cache.get("products:s1",TYPE,()->{calls.incrementAndGet();return value("new");}).get(0).get("name"));
            release.countDown();assertEquals("new",oldRead.get(5,TimeUnit.SECONDS).get(0).get("name"));
            assertEquals("new",cache.get("products:s1",TYPE,()->value("wrong")).get(0).get("name"));
            assertEquals(2,calls.get());
        }finally{release.countDown();worker.shutdownNow();}
    }

    @Test void onlyCommittedWritesInvalidateAndTransactionalReadsAreNeverCached(){
        PublicCatalogCache cache=new PublicCatalogCache(json);AtomicInteger calls=new AtomicInteger();
        TransactionTemplate tx=new TransactionTemplate(new DataSourceTransactionManager(new DriverManagerDataSource("jdbc:h2:mem:catalog_cache_tx","sa","")));
        cache.get("settings",TYPE,()->{calls.incrementAndGet();return value("committed");});
        tx.execute(status->{
            cache.invalidateAfterCommit();
            assertEquals("uncommitted",cache.get("settings",TYPE,()->value("uncommitted")).get(0).get("name"));
            status.setRollbackOnly();return null;
        });
        assertEquals("committed",cache.get("settings",TYPE,()->{calls.incrementAndGet();return value("wrong");}).get(0).get("name"));
        assertEquals(1,calls.get());
        tx.execute(status->{cache.invalidateAfterCommit();return null;});
        assertEquals("updated",cache.get("settings",TYPE,()->{calls.incrementAndGet();return value("updated");}).get(0).get("name"));
        assertEquals(2,calls.get());
        tx.execute(status->{cache.get("new-uncommitted-key",TYPE,()->value("not committed"));status.setRollbackOnly();return null;});
        assertEquals("actual database",cache.get("new-uncommitted-key",TYPE,()->value("actual database")).get(0).get("name"));
    }

    @Test void entryCountByteBudgetAndTtlAreBounded(){
        AtomicLong time=new AtomicLong();AtomicInteger loads=new AtomicInteger();
        PublicCatalogCache cache=new PublicCatalogCache(json,Duration.ofNanos(10),2,150,time::get);
        cache.get("a",TYPE,()->value("a"));cache.get("b",TYPE,()->value("b"));cache.get("c",TYPE,()->value("c"));
        cache.get("a",TYPE,()->{loads.incrementAndGet();return value("a reloaded");});assertEquals(1,loads.get());
        time.set(11);cache.get("a",TYPE,()->{loads.incrementAndGet();return value("expired");});assertEquals(2,loads.get());
        String large="x".repeat(200);
        cache.get("large",TYPE,()->{loads.incrementAndGet();return value(large);});
        cache.get("large",TYPE,()->{loads.incrementAndGet();return value(large);});assertEquals(4,loads.get());
        PublicCatalogCache bytes=new PublicCatalogCache(json,Duration.ofSeconds(1),10,45,time::get);
        bytes.get("a",TYPE,()->value("abcdefghij"));bytes.get("b",TYPE,()->value("abcdefghij"));
        bytes.get("a",TYPE,()->{loads.incrementAndGet();return value("reloaded");});assertEquals(5,loads.get());
    }

    @Test void failedLoadDoesNotPoisonFutureReads(){
        PublicCatalogCache cache=new PublicCatalogCache(json);
        assertThrows(IllegalArgumentException.class,()->cache.get("school",TYPE,()->{throw new IllegalArgumentException("invalid school");}));
        assertEquals("valid",cache.get("school",TYPE,()->value("valid")).get(0).get("name"));
    }
}
