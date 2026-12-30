package com.xiaofu.server.controller;
import com.xiaofu.common.Result;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.server.service.BusinessService;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api")
public class BusinessController {
    private final BusinessService service;public BusinessController(BusinessService service){this.service=service;}
    @GetMapping("/user/aftersales") public Result<?> user(){return Result.ok(service.aftersales(null,null,false));}
    @PostMapping("/user/aftersales") public Result<?> request(@RequestBody AfterRequest b){return Result.ok(service.request(b));}
    @GetMapping("/admin/aftersales") public Result<?> admin(@RequestParam(required=false)String schoolId,@RequestParam(required=false)String status){return Result.ok(service.aftersales(schoolId,status,true));}
    @PutMapping("/admin/aftersales/{id}/process") public Result<?> process(@PathVariable String id,@RequestBody AfterProcess b){return Result.ok(service.process(id,b));}
    @GetMapping("/admin/statistics/summary") public Result<?> summary(@RequestParam(required=false)String schoolId){return Result.ok(service.summary(schoolId));}
    @GetMapping("/admin/statistics/trend") public Result<?> trend(@RequestParam(required=false)String schoolId,@RequestParam(defaultValue="7")String range){return Result.ok(service.trend(schoolId,range));}
}
