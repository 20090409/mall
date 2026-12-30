package com.xiaofu.server.service;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.pojo.Views.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.Map;
public interface CatalogService {
    List<School> schools(String keyword,boolean publicOnly);School saveSchool(String id,School body);void deleteSchool(String id);
    List<ProductView> products(String schoolId,String category,String stage,String keyword,boolean publicOnly);ProductView product(String id,String schoolId,boolean publicOnly);
    ProductView saveProduct(String id,ProductEdit body);ProductView saveSkus(String id,SkuEdit body);
    List<Bundle> bundles(String schoolId,boolean publicOnly);Bundle saveBundle(String id,Bundle body);void deleteBundle(String id);
    Map<String,String> upload(MultipartFile file);Map<String,String> uploadAvatar(MultipartFile file);Map<String,Object> settings();Map<String,Object> saveSettings(Setting body);
}
