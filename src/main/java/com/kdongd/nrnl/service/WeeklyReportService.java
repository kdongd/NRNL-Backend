package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.WeeklyReportStatus;
import com.kdongd.nrnl.dto.WeeklyReportRunResult;
import com.kdongd.nrnl.repository.WeeklyReportRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

// 주간 리포트를 회원별로 만든다. 몇 번을 돌려도, 중간에 멈췄다 다시 돌려도 결과가 같다.
//   1) 그 주에 운동한 회원의 행을 PENDING으로 만든다. (이미 있는 행은 그대로)
//   2) DONE이 아닌 행만 한 명씩 처리한다. 한 명이 실패해도 나머지는 계속한다.
//
// 일부러 @Transactional을 붙이지 않았다. 전체를 한 트랜잭션으로 묶으면
// 한 명이 실패할 때 앞사람 결과까지 모두 되돌아간다. 트랜잭션은 회원 단위로 WeeklyReportWorker가 연다.
@Slf4j
@Service
public class WeeklyReportService {

    private final WeeklyReportRepository reportRepository;
    private final WeeklyReportWorker worker;
    private final Clock clock;

    public WeeklyReportService(WeeklyReportRepository reportRepository,
                               WeeklyReportWorker worker,
                               Clock clock) {
        this.reportRepository = reportRepository;
        this.worker = worker;
        this.clock = clock;
    }

    // 가장 최근에 끝난 주(지난주 월~일)의 리포트를 만든다.
    public WeeklyReportRunResult generateForLastWeek() {
        return generate(lastCompletedWeekStart(LocalDate.now(clock)));
    }

    public WeeklyReportRunResult generate(LocalDate weekStart) {
        LocalDateTime from = weekStart.atStartOfDay();
        LocalDateTime to = weekStart.plusWeeks(1).atStartOfDay();

        reportRepository.seedPending(weekStart, from, to, LocalDateTime.now(clock));

        long alreadyDone = reportRepository.countByWeekStartAndStatus(weekStart, WeeklyReportStatus.DONE);
        List<Long> targets = reportRepository.findUserIdsExcludingStatus(weekStart, WeeklyReportStatus.DONE);

        int succeeded = 0;
        int failed = 0;
        for (Long userId : targets) {
            try {
                worker.generateOne(userId, weekStart);
                succeeded++;
            } catch (RuntimeException e) {
                // 한 명의 실패가 전체를 멈추지 않게 한다. 실패한 행은 FAILED로 남아 다음 실행에서 다시 시도한다.
                failed++;
                log.warn("주간 리포트 생성 실패 (userId={}, weekStart={}): {}", userId, weekStart, e.toString());
                recordFailure(userId, weekStart, e);
            }
        }

        return new WeeklyReportRunResult(weekStart, alreadyDone, succeeded, failed);
    }

    private void recordFailure(Long userId, LocalDate weekStart, RuntimeException cause) {
        try {
            worker.markFailed(userId, weekStart, cause.getClass().getSimpleName() + ": " + cause.getMessage());
        } catch (RuntimeException e) {
            // 실패 기록마저 못 남겨도 루프는 계속한다. 행은 PENDING으로 남아 다음 실행 때 다시 처리된다.
            log.error("주간 리포트 실패 기록 저장 실패 (userId={}, weekStart={})", userId, weekStart, e);
        }
    }

    // 오늘 기준 "가장 최근에 끝난 주"의 월요일. 월요일이면 바로 지난주 월요일이다.
    static LocalDate lastCompletedWeekStart(LocalDate today) {
        return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
    }
}
