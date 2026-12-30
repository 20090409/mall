package com.xiaofu.server.config;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.server.mapper.Repository;
import com.xiaofu.server.service.impl.AuthServiceImpl;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
@Component
public class DataInitializer implements ApplicationRunner {
    private final Repository repo;private final ObjectMapper json;private final AppProperties props;private final AuthServiceImpl auth;private final ResourceLoader loader;
    public DataInitializer(Repository repo,ObjectMapper json,AppProperties props,AuthServiceImpl auth,ResourceLoader loader){this.repo=repo;this.json=json;this.props=props;this.auth=auth;this.loader=loader;}
    @Override @Transactional public void run(ApplicationArguments args)throws Exception{
        if(repo.list(User.class,Map.of("username","admin")).isEmpty()){
            if(props.getAdminPassword()==null||props.getAdminPassword().length()<8||props.getAdminPassword().getBytes(StandardCharsets.UTF_8).length>72)throw new IllegalStateException("Set xiaofu.admin-password / XA_ADMIN_PASSWORD to 8 or more characters (max 72 bytes)");
            auth.create("admin",props.getAdminPassword(),"管理员","ADMIN");
        }
        if(!repo.list(School.class).isEmpty())return;
        var resource=loader.getResource(props.getSeedFile());if(!resource.exists())return;
        try(InputStream in=resource.getInputStream()){
            JsonNode root=json.readTree(in);
            for(JsonNode node:root.path("schools")){School s=json.treeToValue(node,School.class);if(s.getSortOrder()==null)s.setSortOrder(0);if(s.getEnabled()==null)s.setEnabled(true);if(s.getDemo()==null)s.setDemo(false);repo.insert(s);}
            for(JsonNode node:root.path("products")){
                Product p=new Product();p.setId(node.path("id").asText());p.setSchoolId(node.path("schoolId").asText());p.setName(node.path("name").asText());p.setCategory(node.path("category").asText());p.setStage(node.path("stage").asText("待确认"));p.setPart(node.path("part").asText());p.setDescription(node.path("description").asText(""));p.setImageUrlsJson(json.writeValueAsString(node.path("imageUrls")));p.setSaleStatus("DRAFT");p.setSizeConfirmed(false);p.setSmallPrice(node.path("smallPrice").decimalValue());p.setLargePrice(node.path("largePrice").decimalValue());repo.insert(p);
                for(JsonNode skuNode:node.path("skus")){Sku sku=json.treeToValue(skuNode,Sku.class);if(sku.getId()==null||sku.getId().isBlank())sku.setId(Repository.id());sku.setProductId(p.getId());sku.setEnabled(false);sku.setStockStatus("缺货");repo.insert(sku);}
            }
            for(JsonNode node:root.path("bundles")){Bundle b=json.treeToValue(node,Bundle.class);if(b.getEnabled()==null)b.setEnabled(false);repo.insert(b);}
        }
    }
}
