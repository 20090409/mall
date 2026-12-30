package com.xiaofu.server.controller;
import com.xiaofu.common.Result;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.server.service.CatalogService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
@RestController @RequestMapping("/api")
public class CatalogController {
    private final CatalogService service;public CatalogController(CatalogService service){this.service=service;}
    @GetMapping("/public/schools") public Result<?> schools(@RequestParam(required=false)String keyword){return Result.ok(service.schools(keyword,true));}
    @GetMapping("/admin/schools") public Result<?> adminSchools(@RequestParam(required=false)String keyword){return Result.ok(service.schools(keyword,false));}
    @PostMapping("/admin/schools") public Result<?> addSchool(@RequestBody School b){return Result.ok(service.saveSchool(null,b));}
    @PutMapping("/admin/schools/{id}") public Result<?> editSchool(@PathVariable String id,@RequestBody School b){return Result.ok(service.saveSchool(id,b));}
    @DeleteMapping("/admin/schools/{id}") public Result<?> deleteSchool(@PathVariable String id){service.deleteSchool(id);return Result.ok(null);}
    @GetMapping("/public/products") public Result<?> products(@RequestParam String schoolId,@RequestParam(required=false)String category,@RequestParam(required=false)String stage,@RequestParam(required=false)String keyword){return Result.ok(service.products(schoolId,category,stage,keyword,true));}
    @GetMapping("/public/products/{id}") public Result<?> product(@PathVariable String id,@RequestParam(required=false)String schoolId){return Result.ok(service.product(id,schoolId,true));}
    @GetMapping("/admin/products") public Result<?> adminProducts(@RequestParam(required=false)String schoolId,@RequestParam(required=false)String keyword){return Result.ok(service.products(schoolId,null,null,keyword,false));}
    @PostMapping("/admin/products") public Result<?> addProduct(@RequestBody ProductEdit b){return Result.ok(service.saveProduct(null,b));}
    @PutMapping("/admin/products/{id}") public Result<?> editProduct(@PathVariable String id,@RequestBody ProductEdit b){return Result.ok(service.saveProduct(id,b));}
    @PutMapping("/admin/products/{id}/skus") public Result<?> skus(@PathVariable String id,@RequestBody SkuEdit b){return Result.ok(service.saveSkus(id,b));}
    @GetMapping("/public/bundles") public Result<?> bundles(@RequestParam String schoolId){return Result.ok(service.bundles(schoolId,true));}
    @GetMapping("/admin/bundles") public Result<?> adminBundles(@RequestParam(required=false)String schoolId){return Result.ok(service.bundles(schoolId,false));}
    @PostMapping("/admin/bundles") public Result<?> addBundle(@RequestBody Bundle b){return Result.ok(service.saveBundle(null,b));}
    @PutMapping("/admin/bundles/{id}") public Result<?> editBundle(@PathVariable String id,@RequestBody Bundle b){return Result.ok(service.saveBundle(id,b));}
    @DeleteMapping("/admin/bundles/{id}") public Result<?> deleteBundle(@PathVariable String id){service.deleteBundle(id);return Result.ok(null);}
    @PostMapping("/admin/uploads") public Result<?> upload(@RequestPart("file")MultipartFile file){return Result.ok(service.upload(file));}
    @PostMapping("/user/uploads") public Result<?> userUpload(@RequestPart("file")MultipartFile file){return Result.ok(service.uploadAvatar(file));}
    @GetMapping({"/public/settings","/admin/settings"}) public Result<?> settings(){return Result.ok(service.settings());}
    @PutMapping("/admin/settings") public Result<?> settings(@RequestBody Setting b){return Result.ok(service.saveSettings(b));}
}
