package com.kdongd.nrnl.dto;

// 한 회원의 한 주 운동 집계 (SQL 한 번으로 계산한 결과)
public interface WeeklyWorkoutStats {

    Long getWorkoutCount();

    Long getTotalDurationMinutes();

    Double getTotalDistanceKm();

    // 운동한 날짜 수 (같은 날 여러 번 해도 1일)
    Long getActiveDays();

    Long getRunningCount();

    Long getBoxingCount();
}
