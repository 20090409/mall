package com.xiaofu.pojo;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Persisted entities. Order and after-sale fields are immutable purchase snapshots. */
public final class Entities {
    @Data public static class School {
        private String id, name, region, note, imageUrl;
        private Integer sortOrder;
        private Boolean enabled, demo;
    }
    @Data public static class Product {
        private String id, schoolId, name, category, stage, part, description, saleStatus;
        @JsonIgnore private String imageUrlsJson;
        private Boolean sizeConfirmed;
        private BigDecimal smallPrice, largePrice;
    }
    @Data public static class Sku {
        private String id, productId, size, stockStatus;
        private BigDecimal price;
        private Boolean enabled;
    }
    @Data public static class Bundle {
        private String id, schoolId, name, topProductId, bottomProductId;
        private Boolean enabled;
    }
    @Data public static class User {
        private String id, username, nickname, role, avatarUrl;
        @JsonIgnore private String passwordHash;
        @JsonIgnore private String openid;
        private LocalDateTime createdAt;
    }
    @Data public static class CartItem {
        private String id, userId, skuId, bundleId, pairSkuId;
        private String schoolId, schoolName, productId, productName, size, imageUrl, pairProductName, pairSize;
        private BigDecimal unitPrice, pairUnitPrice;
        private Integer quantity;
        private Boolean selected;
    }
    @Data public static class Address {
        private String id, userId, recipient, phone, region, detail;
        private Boolean isDefault;
    }
    @Data public static class Order {
        private String id, orderNo, userId, schoolId, schoolName, status, paymentMode;
        private BigDecimal amount, refundAmount;
        private LocalDateTime createdAt, paidAt;
        private String consignee, phone, address, remark, deliveryMethod, trackingNo, shippingNote, idempotencyKey;
    }
    @Data public static class OrderItem {
        private String id, orderId, productId, productName, skuId, size, imageUrl, bundleGroup;
        private Integer quantity;
        private BigDecimal unitPrice;
    }
    /** Internal link: purchase quantity stays immutable; remaining quantity tracks overlapping unpaid checkouts. */
    @Data public static class OrderCartItem {
        private String id, orderId, cartItemId, skuId, bundleId, pairSkuId;
        private Integer quantity, remainingQuantity;
    }
    @Data public static class Aftersale {
        private String id, userId, orderId, orderNo, schoolId, schoolName, orderItemId, productName;
        private String type, status, reason, targetSize, note;
        private BigDecimal amount;
        private LocalDateTime createdAt, updatedAt;
    }
    @Data public static class PaymentEvent {
        private String id, orderId, schoolId, idempotencyKey, paymentMode;
        private BigDecimal amount;
        private LocalDateTime paidAt;
    }
    @Data public static class RefundEvent {
        private String id, orderId, schoolId, aftersaleId;
        private BigDecimal amount;
        private LocalDateTime refundedAt;
    }
    @Data public static class Setting {
        private String id, storeName, notice, deliveryDescription, contactPhone, afterSaleDescription;
        @JsonIgnore private String homeBannersJson;
        private List<String> homeBanners;
    }
    @Data public static class StockChange {
        private String id,productId,skuId,size,oldStatus,newStatus,operatorId;
        private LocalDateTime changedAt;
    }
}
