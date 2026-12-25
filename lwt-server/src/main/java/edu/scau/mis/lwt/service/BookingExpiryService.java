package edu.scau.mis.lwt.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import edu.scau.mis.lwt.mapper.BookingMapper;
import edu.scau.mis.lwt.pojo.entity.Booking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 预约过期自动结算服务
 * <p>
 * 独立成 Bean，避免原 BookingServiceImpl 内部自调用导致 @Transactional 失效。
 * 规则（与 API 文档一致）：
 * <ul>
 *   <li>confirmed 且已过结束时间 → completed</li>
 *   <li>pending 且已过结束时间 → no_confirm</li>
 *   <li>leave_pending 且已过结束时间 → completed（按产品决策：不退款）</li>
 * </ul>
 * 使用条件 UPDATE 原子迁移，避免与 confirm/reject/cancel/leave 等并发时互相覆盖。
 * 除列表查询时触发外，也由定时任务每分钟兜底（统计/看板因此更准确）。
 */
@Service
public class BookingExpiryService {

    private static final Logger log = LoggerFactory.getLogger(BookingExpiryService.class);

    @Autowired
    private BookingMapper bookingMapper;

    /**
     * 处理所有已过期预约，返回本次流转的总记录数。
     */
    @Transactional
    public int processExpiredBookings() {
        LocalDate today = LocalDate.now();
        LocalTime now = LocalTime.now();

        int completed = updateExpired("confirmed", "completed", today, now);
        int noConfirm = updateExpired("pending", "no_confirm", today, now);
        int leaveCompleted = updateExpired("leave_pending", "completed", today, now);

        int total = completed + noConfirm + leaveCompleted;
        if (total > 0) {
            log.info("Processed expired bookings: {} confirmed→completed, {} pending→no_confirm, {} leave_pending→completed",
                    completed, noConfirm, leaveCompleted);
        }
        return total;
    }

    private int updateExpired(String fromStatus, String toStatus, LocalDate today, LocalTime now) {
        LambdaUpdateWrapper<Booking> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Booking::getStatus, fromStatus)
               .set(Booking::getStatus, toStatus)
               .and(w -> w.lt(Booking::getScheduleDate, today)
                          .or(w2 -> w2.eq(Booking::getScheduleDate, today)
                                      .isNotNull(Booking::getEndTime)
                                      .lt(Booking::getEndTime, now)));
        return bookingMapper.update(null, wrapper);
    }

    /**
     * 每分钟兜底结算一次，避免“没人打开列表就永远不过期”的问题。
     */
    @Scheduled(fixedDelay = 60000, initialDelay = 30000)
    public void scheduledProcess() {
        try {
            processExpiredBookings();
        } catch (Exception e) {
            log.error("Scheduled booking expiry processing failed", e);
        }
    }
}
