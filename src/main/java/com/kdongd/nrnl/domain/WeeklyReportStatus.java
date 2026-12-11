package com.kdongd.nrnl.domain;

public enum WeeklyReportStatus {
    // 아직 만들지 않았거나, 만들다가 멈춘 상태
    PENDING,
    // 만들기 완료. 다시 돌려도 건너뛴다.
    DONE,
    // 만들다가 오류가 난 상태. 다음 실행에서 다시 시도한다.
    FAILED
}
