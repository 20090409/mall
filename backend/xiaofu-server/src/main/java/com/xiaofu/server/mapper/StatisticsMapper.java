package com.xiaofu.server.mapper;
import lombok.Data;
import org.apache.ibatis.annotations.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
/** Event-time aggregation remains bounded by the requested date range. */
@Mapper
public interface StatisticsMapper {
    @Data class DailyPayment { private String date; private BigDecimal amount; private Long orderCount; }
    @Data class DailyRefund { private String date; private BigDecimal amount; }
    @Select("<script>SELECT CAST(paid_at AS DATE) AS date, SUM(amount) AS amount, COUNT(DISTINCT order_id) AS order_count FROM payment_event WHERE paid_at &gt;= #{start} AND paid_at &lt; #{end}<if test='schoolId != null and schoolId != &quot;&quot;'> AND school_id = #{schoolId}</if> GROUP BY CAST(paid_at AS DATE) ORDER BY date</script>")
    List<DailyPayment> payments(@Param("schoolId")String schoolId,@Param("start")LocalDateTime start,@Param("end")LocalDateTime end);
    @Select("<script>SELECT CAST(refunded_at AS DATE) AS date, SUM(amount) AS amount FROM refund_event WHERE refunded_at &gt;= #{start} AND refunded_at &lt; #{end}<if test='schoolId != null and schoolId != &quot;&quot;'> AND school_id = #{schoolId}</if> GROUP BY CAST(refunded_at AS DATE) ORDER BY date</script>")
    List<DailyRefund> refunds(@Param("schoolId")String schoolId,@Param("start")LocalDateTime start,@Param("end")LocalDateTime end);
}
