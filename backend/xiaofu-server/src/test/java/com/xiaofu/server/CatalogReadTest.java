package com.xiaofu.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.common.BusinessException;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.pojo.Views.ProductView;
import com.xiaofu.server.cache.PublicCatalogCache;
import com.xiaofu.server.config.AppProperties;
import com.xiaofu.server.mapper.Repository;
import com.xiaofu.server.service.impl.CatalogServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogReadTest {
    Repository repo;PublicCatalogCache cache;CatalogServiceImpl service;
    @BeforeEach void setup(){
        repo=mock(Repository.class);ObjectMapper json=new ObjectMapper();cache=new PublicCatalogCache(json);
        service=new CatalogServiceImpl(repo,json,new AppProperties(),Clock.systemUTC(),cache);
    }
    private School school(String id){School s=new School();s.setId(id);s.setName(id);s.setEnabled(true);s.setSortOrder(1);return s;}
    private Product product(String id,String schoolId,String name){Product p=new Product();p.setId(id);p.setSchoolId(schoolId);p.setName(name);p.setCategory("上衣");p.setStage("小学");p.setSaleStatus("ON_SALE");p.setSizeConfirmed(true);p.setImageUrlsJson("[\"/uploads/test.jpg\"]");return p;}
    private Sku sku(String productId,String size){Sku s=new Sku();s.setId(productId+"-"+size);s.setProductId(productId);s.setSize(size);s.setPrice(new BigDecimal("80.00"));s.setEnabled(true);s.setStockStatus("库存充足");return s;}

    @Test void publicListLoadsSchoolOnceAndSkusInOneBatchThenFiltersCachedCopies(){
        School school=school("s1");Product first=product("p1","s1","小学秋季上衣"),second=product("p2","s1","夏季上衣"),draft=product("p3","s1","草稿");draft.setSaleStatus("DRAFT");second.setCategory("裤装");
        when(repo.get(School.class,"s1")).thenReturn(school);
        when(repo.list(Product.class,Map.of("school_id","s1"))).thenReturn(List.of(first,second,draft));
        when(repo.listIn(Sku.class,"product_id",List.of("p1","p2"))).thenReturn(List.of(sku("p1","155"),sku("p1","150"),sku("p2","150")));
        List<ProductView> all=service.products("s1",null,null,null,true);assertEquals(List.of("p1","p2"),all.stream().map(Product::getId).toList());assertEquals(List.of("150","155"),all.get(0).getSkus().stream().map(Sku::getSize).toList());
        all.get(0).setName("changed");all.get(0).getSkus().get(0).setPrice(BigDecimal.ONE);
        List<ProductView> filtered=service.products("s1","上衣","小学","秋季",true);assertEquals(1,filtered.size());assertEquals("小学秋季上衣",filtered.get(0).getName());assertEquals(new BigDecimal("80.00"),filtered.get(0).getSkus().get(0).getPrice());
        verify(repo,times(1)).get(School.class,"s1");verify(repo,times(1)).list(Product.class,Map.of("school_id","s1"));verify(repo,times(1)).listIn(Sku.class,"product_id",List.of("p1","p2"));verify(repo,never()).list(eq(Sku.class),anyMap());
    }

    @Test void adminListUsesBatchSkusAndPublicCacheNeverChangesLiveAvailability(){
        School school=school("s1");Product p=product("p1","s1","上衣");
        when(repo.get(School.class,"s1")).thenReturn(school);when(repo.list(Product.class,Map.of("school_id","s1"))).thenReturn(List.of(p));when(repo.listIn(Sku.class,"product_id",List.of("p1"))).thenReturn(List.of(sku("p1","150")));
        assertEquals(1,service.products("s1",null,null,null,false).size());assertEquals(1,service.products("s1",null,null,null,true).size());
        school.setEnabled(false);assertFalse(service.available(p));
        cache.invalidateAfterCommit();assertTrue(service.products("s1",null,null,null,true).isEmpty());
        verify(repo,times(2)).listIn(Sku.class,"product_id",List.of("p1"));
    }

    @Test void detailCacheKeepsSchoolBoundaryAndInvalidatesAfterCatalogChange(){
        School s1=school("s1");Product p=product("p1","s1","上衣");
        when(repo.get(Product.class,"p1")).thenReturn(p);when(repo.get(School.class,"s1")).thenReturn(s1);when(repo.list(Sku.class,Map.of("product_id","p1"))).thenReturn(List.of(sku("p1","150")));
        assertEquals("p1",service.product("p1","s1",true).getId());assertThrows(BusinessException.class,()->service.product("p1","s2",true));assertThrows(BusinessException.class,()->service.product("p1",null,true));
        p.setSaleStatus("OFF_SALE");assertFalse(service.available(p));cache.invalidateAfterCommit();assertThrows(BusinessException.class,()->service.product("p1","s1",true));
    }

    @Test void bundleCatalogLoadsProductsOnceWithoutPerBundleProductQueries(){
        when(repo.get(School.class,"s1")).thenReturn(school("s1"));when(repo.list(Product.class,Map.of("school_id","s1"))).thenReturn(List.of(product("top","s1","上衣"),product("bottom","s1","裤子")));
        Bundle good=new Bundle();good.setId("b1");good.setSchoolId("s1");good.setTopProductId("top");good.setBottomProductId("bottom");good.setEnabled(true);
        Bundle crossSchool=new Bundle();crossSchool.setId("b2");crossSchool.setSchoolId("s1");crossSchool.setTopProductId("top");crossSchool.setBottomProductId("another-school-bottom");crossSchool.setEnabled(true);
        when(repo.list(Bundle.class,Map.of("school_id","s1"))).thenReturn(List.of(good,crossSchool));
        assertEquals(List.of("b1"),service.bundles("s1",true).stream().map(Bundle::getId).toList());assertEquals(1,service.bundles("s1",true).size());
        verify(repo,times(1)).list(Product.class,Map.of("school_id","s1"));verify(repo,never()).get(eq(Product.class),anyString());
    }

    @Test void schoolAndSettingsSnapshotsCannotBeModifiedByCallers(){
        when(repo.list(School.class)).thenReturn(List.of(school("s1")));when(repo.get(Setting.class,"main")).thenReturn(null);
        service.schools(null,true).get(0).setName("changed");assertEquals("s1",service.schools("s1",true).get(0).getName());
        Map<String,Object> settings=service.settings();settings.put("storeName","changed");assertEquals("校服商城",service.settings().get("storeName"));
        verify(repo,times(1)).list(School.class);verify(repo,times(1)).get(Setting.class,"main");
    }
}
