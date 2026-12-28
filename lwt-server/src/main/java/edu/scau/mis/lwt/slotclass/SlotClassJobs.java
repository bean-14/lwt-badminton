package edu.scau.mis.lwt.slotclass;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 时段班课定时任务：
 * <ul>
 *   <li>每分钟结算一次已到报名截止时间的 OPEN 时段（生成临时班/作废未达下限报名）；</li>
 *   <li>每小时滚动展开未来 14 天的每周模板实例（启动 20 秒后先跑一次；创建/修改模板时也会立即展开）。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SlotClassJobs {

    private final SlotClassService service;

    @Scheduled(fixedDelayString = "${app.slotclass.settlement-interval-ms:60000}",
            initialDelayString = "${app.slotclass.settlement-initial-delay-ms:30000}")
    public void settleDue() {
        try {
            int settled = service.settleDue();
            if (settled > 0) {
                log.info("时段班课结算完成：{} 个时段实例", settled);
            }
        } catch (Exception e) {
            log.error("时段班课结算任务失败", e);
        }
    }

    @Scheduled(fixedDelayString = "${app.slotclass.expansion-interval-ms:3600000}",
            initialDelayString = "${app.slotclass.expansion-initial-delay-ms:20000}")
    public void expandWeekly() {
        try {
            int created = service.expandWeekly();
            if (created > 0) {
                log.info("时段班课模板展开完成：新增 {} 个时段实例", created);
            }
        } catch (Exception e) {
            log.error("时段班课模板展开任务失败", e);
        }
    }
}
