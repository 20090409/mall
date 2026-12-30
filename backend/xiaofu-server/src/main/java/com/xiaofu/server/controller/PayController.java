package com.xiaofu.server.controller;

import com.xiaofu.server.pay.WechatPayService;
import com.xiaofu.server.service.ShopService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 微信支付回调入口。公开接口，由微信服务器异步调用。 */
@RestController
@RequestMapping("/api")
public class PayController {
    private final WechatPayService wechatPay;
    private final ShopService shop;

    public PayController(WechatPayService wechatPay, ShopService shop) {
        this.wechatPay = wechatPay;
        this.shop = shop;
    }

    @PostMapping("/public/pay/notify")
    public Map<String, String> notify(@RequestBody String body,
                                      @RequestHeader(value = "Wechatpay-Signature", required = false) String signature,
                                      @RequestHeader(value = "Wechatpay-Timestamp", required = false) String timestamp,
                                      @RequestHeader(value = "Wechatpay-Nonce", required = false) String nonce,
                                      @RequestHeader(value = "Wechatpay-Serial", required = false) String serial) {
        try {
            // 先验签（用微信支付平台证书校验请求签名），再解密并更新订单。
            wechatPay.verifyNotifySignature(body, timestamp, nonce, signature);
            Map<String, Object> tx = wechatPay.decryptNotify(body);
            if ("SUCCESS".equals(tx.get("trade_state"))) {
                shop.handlePaidNotify(String.valueOf(tx.get("out_trade_no")));
            }
            return Map.of("code", "SUCCESS", "message", "成功");
        } catch (Exception e) {
            // 返回 FAIL 会让微信按策略重试。
            return Map.of("code", "FAIL", "message", e.getMessage());
        }
    }
}
