package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.WeeklyReport;
import com.kdongd.nrnl.domain.WeeklyReportStatus;
import com.kdongd.nrnl.dto.WeeklyWorkoutStats;
import com.kdongd.nrnl.repository.WeeklyReportRepository;
import com.kdongd.nrnl.repository.WeeklyWorkoutStatsRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

// 회원 한 명의 주간 리포트를 만드는 일꾼.
// 회원마다 트랜잭션을 따로 열고 닫는다. 그래서 한 명이 실패해도 앞에서 끝낸 회원의 결과는 그대로 남는다.
// (트랜잭션 경계가 눈에 보이도록 @Transactional 대신 TransactionTemplate을 쓴다.)
@Component
public class WeeklyReportWorker {

    private final WeeklyReportRepository reportRepository;
    private final WeeklyWorkoutStatsRepository statsRepository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public WeeklyReportWorker(WeeklyReportRepository reportRepository,
                              WeeklyWorkoutStatsRepository statsRepository,
                              PlatformTransactionManager transactionManager,
                              Clock clock) {
        this.reportRepository = reportRepository;
        this.statsRepository = statsRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    // 집계하고 DONE으로 저장한다. 집계와 저장은 한 트랜잭션이라, 중간에 실패하면 이 회원 것만 되돌아간다.
    public void generateOne(Long userId, LocalDate weekStart) {
        transactionTemplate.executeWithoutResult(status -> {
            WeeklyReport report = findReport(userId, weekStart);

            // 이미 끝난 행은 건너뛴다. (서버 2대가 같은 일을 해도 결과가 같게)
            if (report.getStatus() == WeeklyReportStatus.DONE) {
                return;
            }

            WeeklyWorkoutStats stats = statsRepository.aggregate(
                    userId,
                    weekStart.atStartOfDay(),
                    weekStart.plusWeeks(1).atStartOfDay()
            );
            report.markDone(stats, LocalDateTime.now(clock));
        });
    }

    // 실패한 기록을 남긴다. generateOne의 트랜잭션은 이미 되돌려졌으므로 새 트랜잭션에서 저장한다.
    public void markFailed(Long userId, LocalDate weekStart, String error) {
        transactionTemplate.executeWithoutResult(status ->
                findReport(userId, weekStart).markFailed(error));
    }

    private WeeklyReport findReport(Long userId, LocalDate weekStart) {
        return reportRepository.findByUserIdAndWeekStart(userId, weekStart)
                .orElseThrow(() -> new IllegalStateException(
                        "주간 리포트 행이 없습니다 (userId=" + userId + ", weekStart=" + weekStart + ")"));
    }
}
