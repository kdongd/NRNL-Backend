package com.kdongd.nrnl.repository;

import com.kdongd.nrnl.domain.Workout;
import com.kdongd.nrnl.dto.WeeklyWorkoutStats;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface WeeklyWorkoutStatsRepository extends Repository<Workout, Long> {

    // 한 회원의 [from, to) 구간 운동을 SQL 한 번으로 집계한다. (from 포함, to 제외)
    // idx_workout_user_date(user_id, workout_date_time) 인덱스를 탄다.
    // 별칭을 큰따옴표로 감싼 이유: PostgreSQL은 따옴표가 없으면 소문자로 바꿔서 projection 이름과 안 맞는다.
    @Query(value = """
            select count(*) as "workoutCount",
                   coalesce(sum(duration_minutes), 0) as "totalDurationMinutes",
                   coalesce(sum(distance_km), 0) as "totalDistanceKm",
                   count(distinct cast(workout_date_time as date)) as "activeDays",
                   count(*) filter (where type = 'RUNNING') as "runningCount",
                   count(*) filter (where type = 'BOXING') as "boxingCount"
            from workout
            where user_id = :userId
              and workout_date_time >= :from
              and workout_date_time < :to
            """, nativeQuery = true)
    WeeklyWorkoutStats aggregate(@Param("userId") Long userId,
                                 @Param("from") LocalDateTime from,
                                 @Param("to") LocalDateTime to);
}
