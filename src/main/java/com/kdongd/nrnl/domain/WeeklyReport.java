package com.kdongd.nrnl.domain;

import com.kdongd.nrnl.dto.WeeklyWorkoutStats;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDate;
import java.time.LocalDateTime;

// 회원 1명의 한 주(월~일) 운동 리포트. (user_id, week_start)가 유일하다.
// 행은 PENDING으로 먼저 만들어 두고, 집계가 끝나면 DONE으로 바꾼다.
@Entity
@Table(name = "weekly_report")
@Getter
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeeklyReport {

    private static final int MAX_ERROR_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    // 그 주의 월요일 (Asia/Seoul 기준)
    @Column(name = "week_start", nullable = false)
    private LocalDate weekStart;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeeklyReportStatus status;

    @Column(name = "workout_count")
    private Integer workoutCount;

    @Column(name = "total_duration_minutes")
    private Long totalDurationMinutes;

    @Column(name = "total_distance_km")
    private Double totalDistanceKm;

    @Column(name = "active_days")
    private Integer activeDays;

    @Column(name = "running_count")
    private Integer runningCount;

    @Column(name = "boxing_count")
    private Integer boxingCount;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error", length = MAX_ERROR_LENGTH)
    private String lastError;

    @Column(name = "generated_at")
    private LocalDateTime generatedAt;

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public void markDone(WeeklyWorkoutStats stats, LocalDateTime now) {
        this.workoutCount = Math.toIntExact(stats.getWorkoutCount());
        this.totalDurationMinutes = stats.getTotalDurationMinutes();
        this.totalDistanceKm = stats.getTotalDistanceKm();
        this.activeDays = Math.toIntExact(stats.getActiveDays());
        this.runningCount = Math.toIntExact(stats.getRunningCount());
        this.boxingCount = Math.toIntExact(stats.getBoxingCount());
        this.status = WeeklyReportStatus.DONE;
        this.lastError = null;
        this.generatedAt = now;
        this.attempts++;
    }

    public void markFailed(String error) {
        this.status = WeeklyReportStatus.FAILED;
        this.lastError = truncate(error);
        this.attempts++;
    }

    private static String truncate(String text) {
        if (text == null || text.length() <= MAX_ERROR_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_ERROR_LENGTH);
    }
}
