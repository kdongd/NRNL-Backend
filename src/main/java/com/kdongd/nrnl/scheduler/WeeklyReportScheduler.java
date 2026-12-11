package com.kdongd.nrnl.scheduler;

import com.kdongd.nrnl.dto.WeeklyReportRunResult;
import com.kdongd.nrnl.service.WeeklyReportService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 지난주 운동 리포트를 만든다.
// 매일 돌리지만 이미 DONE인 회원은 건너뛰므로, 월요일에 실패하거나 놓친 회원은 다음 날 자동으로 이어서 처리된다.
@Slf4j
@Component
public class WeeklyReportScheduler {

    private final WeeklyReportService weeklyReportService;

    public WeeklyReportScheduler(WeeklyReportService weeklyReportService) {
        this.weeklyReportService = weeklyReportService;
    }

    // 트래픽이 적은 새벽 3시(서울 시간)
    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Seoul")
    public void generateLastWeekReports() {
        WeeklyReportRunResult result = weeklyReportService.generateForLastWeek();
        log.info("주간 리포트 생성 완료: 주={}, 이미 완료={}, 이번 성공={}, 이번 실패={}",
                result.weekStart(), result.alreadyDone(), result.succeeded(), result.failed());
    }
}
