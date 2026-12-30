package com.xiaofu.pojo;
import lombok.Data;
import java.math.BigDecimal;
import java.util.List;
/** Request DTOs keep client supplied data separate from persisted snapshots. */
public final class Requests {
    @Data public static class Login { private String username, password, nickname, deviceId, code; }
    @Data public static class Profile { private String nickname, avatarUrl; }
    @Data public static class ProductEdit {
        private String schoolId, name, category, stage, part, description, saleStatus;
        private List<String> imageUrls;
        private Boolean sizeConfirmed;
        private BigDecimal smallPrice, largePrice;
        private List<Entities.Sku> skus;
    }
    @Data public static class SkuEdit { private Boolean sizeConfirmed; private List<Entities.Sku> skus; }
    @Data public static class CartEdit { private String skuId, bundleId, pairSkuId; private Integer quantity; private Boolean selected; }
    @Data public static class CreateOrder { private List<String> cartItemIds; private String addressId, remark, idempotencyKey, deliveryMethod; }
    @Data public static class Payment { private String idempotencyKey; }
    @Data public static class Ship { private String trackingNo, note; }
    @Data public static class AfterRequest { private String orderId, orderItemId, type, reason, targetSize; private BigDecimal amount; }
    @Data public static class AfterProcess { private String status, note; private BigDecimal refundAmount; }
}
