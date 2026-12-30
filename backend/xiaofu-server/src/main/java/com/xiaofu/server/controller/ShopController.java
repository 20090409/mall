package com.xiaofu.server.controller;
import com.xiaofu.common.Result;
import com.xiaofu.pojo.Entities.Address;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.server.service.ShopService;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api")
public class ShopController {
    private final ShopService service;public ShopController(ShopService service){this.service=service;}
    @GetMapping("/user/cart") public Result<?> cart(){return Result.ok(service.cart());}
    @PostMapping("/user/cart") public Result<?> addCart(@RequestBody CartEdit b){return Result.ok(service.saveCart(null,b));}
    @PutMapping("/user/cart/{id}") public Result<?> cart(@PathVariable String id,@RequestBody CartEdit b){return Result.ok(service.saveCart(id,b));}
    @DeleteMapping("/user/cart/{id}") public Result<?> deleteCart(@PathVariable String id){service.deleteCart(id);return Result.ok(null);}
    @GetMapping("/user/addresses") public Result<?> addresses(){return Result.ok(service.addresses());}
    @PostMapping("/user/addresses") public Result<?> addAddress(@RequestBody Address b){return Result.ok(service.saveAddress(null,b));}
    @PutMapping("/user/addresses/{id}") public Result<?> address(@PathVariable String id,@RequestBody Address b){return Result.ok(service.saveAddress(id,b));}
    @DeleteMapping("/user/addresses/{id}") public Result<?> deleteAddress(@PathVariable String id){service.deleteAddress(id);return Result.ok(null);}
    @PostMapping("/user/orders") public Result<?> order(@RequestBody CreateOrder b){return Result.ok(service.createOrder(b));}
    @GetMapping("/user/orders") public Result<?> orders(@RequestParam(required=false)String status){return Result.ok(service.orders(null,status,null,false));}
    @GetMapping("/user/orders/{id}") public Result<?> order(@PathVariable String id){return Result.ok(service.order(id,false));}
    @PostMapping("/user/orders/{id}/cancel") public Result<?> cancel(@PathVariable String id){return Result.ok(service.cancel(id,false));}
    @PostMapping("/user/orders/{id}/mock-pay") public Result<?> pay(@PathVariable String id,@RequestBody Payment b){return Result.ok(service.pay(id,b));}
    @PostMapping("/user/orders/{id}/wechat-pay") public Result<?> wechatPay(@PathVariable String id){return Result.ok(service.createWechatPayment(id));}
    @PostMapping("/user/orders/{id}/complete") public Result<?> complete(@PathVariable String id){return Result.ok(service.complete(id));}
    @GetMapping("/admin/orders") public Result<?> adminOrders(@RequestParam(required=false)String schoolId,@RequestParam(required=false)String status,@RequestParam(required=false)String keyword){return Result.ok(service.orders(schoolId,status,keyword,true));}
    @GetMapping("/admin/orders/{id}") public Result<?> adminOrder(@PathVariable String id){return Result.ok(service.order(id,true));}
    @PostMapping("/admin/orders/{id}/cancel") public Result<?> adminCancel(@PathVariable String id){return Result.ok(service.cancel(id,true));}
    @PostMapping("/admin/orders/{id}/ship") public Result<?> ship(@PathVariable String id,@RequestBody Ship b){return Result.ok(service.ship(id,b));}
}
