package com.xiaofu.pojo;
import lombok.Data;
import java.math.BigDecimal;
import java.util.List;
public final class Views {
    @Data public static class ProductView extends Entities.Product { private List<String> imageUrls; private List<Entities.Sku> skus; }
    @Data public static class OrderView extends Entities.Order { private List<Entities.OrderItem> items; }
    @Data public static class CartView {
        private String id, schoolId, schoolName, productId, productName, imageUrl, skuId, size, stockStatus, mode, bundleId, pairSkuId, pairProductName, pairSize;
        private BigDecimal unitPrice, pairUnitPrice, lineTotal;
        private Integer quantity;
        private Boolean enabled, selected;
    }
}
