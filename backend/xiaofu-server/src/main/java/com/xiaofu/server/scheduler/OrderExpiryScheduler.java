package com.xiaofu.server.scheduler;

import com.xiaofu.pojo.Entities.Order;
import com.xiaofu.server.mapper.Repository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Cancels unpaid orders once they exceed the payment window. */
@Component
public class OrderExpiryScheduler {
    /** 待付款订单超时时长：下单 15 分钟后仍未付款自动取消。前端倒计时需与此保持一致。 */
    public static final Duration UNPAID_TTL = Duration.ofMinutes(15);

    private final Repository repo;
    private final Clock clock;

    public OrderExpiryScheduler(Repository repo, Clock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 30_000)
    @Transactional
    public void cancelExpiredUnpaidOrders() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minus(UNPAID_TTL);
        List<Order> unpaid = repo.list(Order.class, Map.of("status", "UNPAID"));
        for (Order order : unpaid) {
            if (order.getCreatedAt() == null || !order.getCreatedAt().isBefore(cutoff)) {
                continue;
            }
            // 行锁重新校验，避免与用户手动付款/取消并发冲突。
            Order locked = repo.lock(Order.class, order.getId());
            if (locked != null && "UNPAID".equals(locked.getStatus())
                    && locked.getCreatedAt() != null && locked.getCreatedAt().isBefore(cutoff)) {
                locked.setStatus("CANCELLED");
                repo.update(locked);
            }
        }
    }
}
