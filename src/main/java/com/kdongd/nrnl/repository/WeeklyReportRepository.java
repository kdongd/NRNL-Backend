package com.kdongd.nrnl.repository;

import com.kdongd.nrnl.domain.WeeklyReport;
import com.kdongd.nrnl.domain.WeeklyReportStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface WeeklyReportRepository extends JpaRepository<WeeklyReport, Long> {

    Optional<WeeklyReport> findByUserIdAndWeekStart(Long userId, LocalDate weekStart);

    long countByWeekStartAndStatus(LocalDate weekStart, WeeklyReportStatus status);

    // 이어서 처리할 회원: 지정한 상태(DONE)가 "아닌" 행. 회원 id 순서로 돌려준다.
    @Query("select r.userId from WeeklyReport r " +
            "where r.weekStart = :weekStart and r.status <> :status " +
            "order by r.userId")
    List<Long> findUserIdsExcludingStatus(@Param("weekStart") LocalDate weekStart,
                                          @Param("status") WeeklyReportStatus status);

    // 그 주에 운동 기록이 있는 회원 중, 행이 아직 없는 회원만 PENDING으로 만든다.
    // 이미 있는 행(DONE 포함)은 on conflict do nothing으로 그대로 둔다. 몇 번 돌려도 결과가 같다.
    @Transactional
    @Modifying
    @Query(value = """
            insert into weekly_report (user_id, week_start, status, attempts, created_at, updated_at)
            select distinct w.user_id, cast(:weekStart as date), cast('PENDING' as varchar), 0,
                   cast(:now as timestamp), cast(:now as timestamp)
            from workout w
            where w.workout_date_time >= :from and w.workout_date_time < :to
            on conflict (user_id, week_start) do nothing
            """, nativeQuery = true)
    int seedPending(@Param("weekStart") LocalDate weekStart,
                    @Param("from") LocalDateTime from,
                    @Param("to") LocalDateTime to,
                    @Param("now") LocalDateTime now);
}
