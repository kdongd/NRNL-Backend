package com.kdongd.nrnl.dto;

import java.time.LocalDate;

// 주간 리포트 생성 1회 실행의 결과 요약
public record WeeklyReportRunResult(
        LocalDate weekStart,
        // 이번 실행 전에 이미 DONE이라 건너뛴 수
        long alreadyDone,
        // 이번 실행에서 새로 DONE이 된 수
        int succeeded,
        // 이번 실행에서 실패한 수 (FAILED로 남고 다음 실행에서 다시 시도)
        int failed
) {
}
