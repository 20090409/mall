package com.xiaofu.server.pay;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.server.config.AppProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

/** 微信支付 APIv3 封装：JSAPI 下单、前端调起参数签名、回调 AES-GCM 解密、退款。 */
@Component
public class WechatPayService {
    private static final String PAY_BASE = "https://api.mch.weixin.qq.com/v3";

    private final AppProperties props;
    private final ObjectMapper json;
    private final Clock clock;
    private final HttpClient http;

    public WechatPayService(AppProperties props, ObjectMapper json, Clock clock) {
        this.props = props;
        this.json = json;
        this.clock = clock;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    /** 是否已配置商户号等必要参数。未配置则继续走 MOCK 支付。 */
    public boolean configured() {
        return notBlank(props.getWechatMchId()) && notBlank(props.getWechatMchSerialNo())
                && notBlank(props.getWechatPrivateKeyPath()) && notBlank(props.getWechatApiV3Key());
    }

    /** JSAPI 下单，返回 prepay_id。amount 单位为分。 */
    public String createJsapiOrder(String orderNo, String description, int totalFen, String openid) {
        try {
            String body = json.writeValueAsString(Map.of(
                    "appid", props.getWechatAppId(),
                    "mchid", props.getWechatMchId(),
                    "description", description,
                    "out_trade_no", orderNo,
                    "notify_url", props.getWechatNotifyUrl(),
                    "amount", Map.of("total", totalFen, "currency", "CNY"),
                    "payer", Map.of("openid", openid)));
            String path = "/v3/pay/transactions/jsapi";
            JsonNode node = send("POST", path, body);
            return node.path("prepay_id").asText();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("微信支付下单失败：" + e.getMessage(), e);
        }
    }

    /** 生成前端 wx.requestPayment 所需参数。 */
    public Map<String, String> buildPaymentParams(String prepayId) {
        String timeStamp = String.valueOf(clock.instant().getEpochSecond());
        String nonceStr = UUID.randomUUID().toString().replace("-", "");
        String pkg = "prepay_id=" + prepayId;
        String message = props.getWechatAppId() + "\n" + timeStamp + "\n" + nonceStr + "\n" + pkg + "\n";
        String paySign = sign(message);
        return Map.of("timeStamp", timeStamp, "nonceStr", nonceStr, "package", pkg, "signType", "RSA", "paySign", paySign);
    }

    /** 校验回调签名（防伪造）。用微信支付平台证书公钥验证 SHA256withRSA 签名。 */
    public void verifyNotifySignature(String body, String timestamp, String nonce, String signature) {
        if (notBlank(timestamp) && notBlank(nonce) && notBlank(signature)) {
            try {
                String cert = Files.readString(Path.of(props.getWechatPlatformCertPath()));
                cert = cert.replace("-----BEGIN CERTIFICATE-----", "").replace("-----END CERTIFICATE-----", "").replaceAll("\\s", "");
                X509Certificate x509 = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new java.io.ByteArrayInputStream(Base64.getDecoder().decode(cert)));
                Signature sig = Signature.getInstance("SHA256withRSA");
                sig.initVerify(x509.getPublicKey());
                sig.update((timestamp + "\n" + nonce + "\n" + body + "\n").getBytes(StandardCharsets.UTF_8));
                if (sig.verify(Base64.getDecoder().decode(signature))) {
                    return;
                }
                throw new RuntimeException("签名不一致");
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException("微信支付回调验签失败：" + e.getMessage(), e);
            }
        }
        throw new RuntimeException("缺少微信支付回调签名头");
    }

    /** 解密支付回调 body，返回交易信息（out_trade_no、transaction_id、trade_state 等）。 */
    public Map<String, Object> decryptNotify(String body) {
        try {
            JsonNode node = json.readTree(body);
            JsonNode resource = node.path("resource");
            String plain = decrypt(resource.path("ciphertext").asText(),
                    resource.path("nonce").asText(), resource.path("associated_data").asText());
            return json.readValue(plain, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            throw new RuntimeException("支付回调解析失败：" + e.getMessage(), e);
        }
    }

    /** 发起退款。金额单位为分。返回微信退款单号。 */
    public String refund(String outTradeNo, String outRefundNo, int refundFen, int totalFen) {
        try {
            String body = json.writeValueAsString(Map.of(
                    "out_trade_no", outTradeNo,
                    "out_refund_no", outRefundNo,
                    "amount", Map.of("refund", refundFen, "total", totalFen, "currency", "CNY")));
            String path = "/v3/refund/domestic/refunds";
            JsonNode node = send("POST", path, body);
            return node.path("refund_id").asText();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("微信退款失败：" + e.getMessage(), e);
        }
    }

    private JsonNode send(String method, String path, String body) throws Exception {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(PAY_BASE + path))
                .header("Authorization", authorization(method, path, body))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json");
        if ("POST".equals(method)) {
            req.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            req.GET();
        }
        HttpResponse<String> resp = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
        JsonNode node = json.readTree(resp.body());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new RuntimeException(node.path("message").asText(node.path("code").asText("")));
        }
        return node;
    }

    private String authorization(String method, String path, String body) {
        String timestamp = String.valueOf(clock.instant().getEpochSecond());
        String nonceStr = UUID.randomUUID().toString().replace("-", "");
        String message = method + "\n" + path + "\n" + timestamp + "\n" + nonceStr + "\n" + body + "\n";
        String signature = sign(message);
        return "WECHATPAY2-SHA256-RSA2048 mchid=\"" + props.getWechatMchId() + "\",nonce_str=\"" + nonceStr
                + "\",signature=\"" + signature + "\",timestamp=\"" + timestamp + "\",serial_no=\""
                + props.getWechatMchSerialNo() + "\"";
    }

    /** 用商户私钥对消息做 SHA256withRSA 签名（PKCS8 PEM）。 */
    private String sign(String message) {
        try {
            String key = Files.readString(Path.of(props.getWechatPrivateKeyPath()));
            key = key.replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "").replaceAll("\\s", "");
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(Base64.getDecoder().decode(key));
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(KeyFactory.getInstance("RSA").generatePrivate(spec));
            sig.update(message.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(sig.sign());
        } catch (Exception e) {
            throw new RuntimeException("微信支付签名失败：" + e.getMessage(), e);
        }
    }

    /** 用 APIv3 密钥对回调 resource 做 AES-256-GCM 解密。 */
    private String decrypt(String ciphertext, String nonce, String associatedData) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,
                    new SecretKeySpec(props.getWechatApiV3Key().getBytes(StandardCharsets.UTF_8), "AES"),
                    new GCMParameterSpec(128, nonce.getBytes(StandardCharsets.UTF_8)));
            cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(Base64.getDecoder().decode(ciphertext)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("微信支付回调解密失败：" + e.getMessage(), e);
        }
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
