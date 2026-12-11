package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.BoxingWorkout;
import com.kdongd.nrnl.domain.RunningWorkout;
import com.kdongd.nrnl.domain.TechniqueType;
import com.kdongd.nrnl.domain.User;
import com.kdongd.nrnl.domain.WeeklyReport;
import com.kdongd.nrnl.domain.WeeklyReportStatus;
import com.kdongd.nrnl.dto.WeeklyReportRunResult;
import com.kdongd.nrnl.repository.JpaWorkoutRepository;
import com.kdongd.nrnl.repository.UserRepository;
import com.kdongd.nrnl.repository.WeeklyReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// 이 테스트는 일부러 @Transactional을 붙이지 않았다.
// 회원마다 트랜잭션이 따로 커밋되는 실제 동작을 확인해야 하기 때문이다.
@Testcontainers
@SpringBootTest
class WeeklyReportServiceIntegrationTest {

    // 2026-11-30은 월요일이다. 이 주: 11/30(월) 00:00 ~ 12/7(월) 00:00 (끝 제외)
    private static final LocalDate WEEK = LocalDate.of(2026, 11, 30);

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private WeeklyReportService reportService;

    @Autowired
    private WeeklyReportRepository reportRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JpaWorkoutRepository workoutRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // 실제 동작은 그대로 두고, 특정 회원에서만 일부러 실패시키기 위해 감싼다.
    @MockitoSpyBean
    private WeeklyReportWorker worker;

    // 서버가 갑자기 죽는 상황을 흉내 낸다. (RuntimeException이 아니라서 서비스의 실패 처리에 잡히지 않는다.)
    private static class SimulatedCrash extends Error {
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from weekly_report");
        jdbcTemplate.update("delete from workout");
    }

    @Test
    @DisplayName("한 명이 실패해도 나머지는 만들어지고, 다시 돌리면 실패한 한 명만 처리한다")
    void failureOfOne_doesNotStopOthers_andRerunProcessesOnlyTheFailed() {
        List<User> users = usersWithOneWorkoutEach(10);
        Long failingUserId = users.get(6).getId();   // 7번째 회원

        // 첫 호출만 실패하고, 이후는 진짜 동작
        doThrow(new IllegalStateException("집계 중 오류"))
                .doCallRealMethod()
                .when(worker).generateOne(eq(failingUserId), any(LocalDate.class));

        // 1차 실행: 9명 성공, 1명 실패
        WeeklyReportRunResult first = reportService.generate(WEEK);

        assertThat(first.alreadyDone()).isEqualTo(0);
        assertThat(first.succeeded()).isEqualTo(9);
        assertThat(first.failed()).isEqualTo(1);
        assertThat(countByStatus(WeeklyReportStatus.DONE)).isEqualTo(9);
        assertThat(countByStatus(WeeklyReportStatus.FAILED)).isEqualTo(1);

        WeeklyReport failed = reportOf(failingUserId);
        assertThat(failed.getStatus()).isEqualTo(WeeklyReportStatus.FAILED);
        assertThat(failed.getLastError()).contains("집계 중 오류");
        assertThat(failed.getAttempts()).isEqualTo(1);

        // 2차 실행: 이미 끝난 9명은 건너뛰고 실패한 1명만 처리
        WeeklyReportRunResult second = reportService.generate(WEEK);

        assertThat(second.alreadyDone()).isEqualTo(9);
        assertThat(second.succeeded()).isEqualTo(1);
        assertThat(second.failed()).isEqualTo(0);
        assertThat(countByStatus(WeeklyReportStatus.DONE)).isEqualTo(10);

        WeeklyReport recovered = reportOf(failingUserId);
        assertThat(recovered.getStatus()).isEqualTo(WeeklyReportStatus.DONE);
        assertThat(recovered.getLastError()).isNull();
        assertThat(recovered.getAttempts()).isEqualTo(2);

        // 처리 횟수: 10 + 1 = 11번. (처음부터 다시 했다면 10 + 10 = 20번)
        verify(worker, times(11)).generateOne(anyLong(), any(LocalDate.class));
    }

    @Test
    @DisplayName("작업 중간에 서버가 죽어도, 다시 돌리면 끝나지 않은 회원부터 이어서 처리한다")
    void crashInTheMiddle_rerunResumesFromUnfinished() {
        List<User> users = usersWithOneWorkoutEach(10);
        Long crashUserId = users.get(6).getId();   // 7번째 회원에서 서버가 죽는다

        doThrow(new SimulatedCrash())
                .doCallRealMethod()
                .when(worker).generateOne(eq(crashUserId), any(LocalDate.class));

        // 1차 실행: 7번째에서 멈춤 (앞의 6명만 완료)
        assertThatThrownBy(() -> reportService.generate(WEEK))
                .isInstanceOf(SimulatedCrash.class);

        assertThat(countByStatus(WeeklyReportStatus.DONE)).isEqualTo(6);
        assertThat(countByStatus(WeeklyReportStatus.PENDING)).isEqualTo(4);

        // 2차 실행: 앞의 6명은 건너뛰고 나머지 4명만 처리
        WeeklyReportRunResult second = reportService.generate(WEEK);

        assertThat(second.alreadyDone()).isEqualTo(6);
        assertThat(second.succeeded()).isEqualTo(4);
        assertThat(second.failed()).isEqualTo(0);
        assertThat(countByStatus(WeeklyReportStatus.DONE)).isEqualTo(10);

        // 앞의 6명은 다시 계산하지 않았다. (시도 1번)
        for (User user : users.subList(0, 6)) {
            assertThat(reportOf(user.getId()).getAttempts()).isEqualTo(1);
        }

        // 처리 횟수: 7 + 4 = 11번. (처음부터 다시 했다면 7 + 10 = 17번)
        verify(worker, times(11)).generateOne(anyLong(), any(LocalDate.class));
    }

    @Test
    @DisplayName("모두 끝난 뒤에 다시 돌려도 아무것도 처리하지 않는다")
    void rerunAfterAllDone_doesNothing() {
        usersWithOneWorkoutEach(3);

        reportService.generate(WEEK);
        WeeklyReportRunResult second = reportService.generate(WEEK);

        assertThat(second.alreadyDone()).isEqualTo(3);
        assertThat(second.succeeded()).isEqualTo(0);
        assertThat(second.failed()).isEqualTo(0);
        verify(worker, times(3)).generateOne(anyLong(), any(LocalDate.class));
    }

    @Test
    @DisplayName("주의 경계: 월요일 00:00은 포함하고, 다음 월요일 00:00과 직전 일요일 23:59:59는 제외한다")
    void weekBoundary_startInclusive_endExclusive() {
        User user = newUser();

        // 포함: 월요일 00:00 러닝 (30분, 5km)
        workoutRepository.save(RunningWorkout.create(
                user, 30, null, WEEK.atStartOfDay(), 5.0, "한강", 300));
        // 포함: 목요일 20:00 복싱 (60분)
        workoutRepository.save(BoxingWorkout.create(
                user, 60, null, WEEK.plusDays(3).atTime(20, 0), 3, "파트너", TechniqueType.SPARRING));
        // 제외: 다음 주 월요일 00:00 (끝 제외)
        workoutRepository.save(RunningWorkout.create(
                user, 45, null, WEEK.plusWeeks(1).atStartOfDay(), 8.0, "한강", 400));
        // 제외: 직전 일요일 23:59:59
        workoutRepository.save(RunningWorkout.create(
                user, 45, null, WEEK.atStartOfDay().minusSeconds(1), 8.0, "한강", 400));

        reportService.generate(WEEK);

        WeeklyReport report = reportOf(user.getId());
        assertThat(report.getStatus()).isEqualTo(WeeklyReportStatus.DONE);
        assertThat(report.getWorkoutCount()).isEqualTo(2);
        assertThat(report.getTotalDurationMinutes()).isEqualTo(90L);
        assertThat(report.getTotalDistanceKm()).isEqualTo(5.0);
        assertThat(report.getActiveDays()).isEqualTo(2);
        assertThat(report.getRunningCount()).isEqualTo(1);
        assertThat(report.getBoxingCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("오늘 기준 가장 최근에 끝난 주의 월요일을 구한다")
    void lastCompletedWeekStart() {
        // 월요일: 바로 지난주 월요일
        assertThat(WeeklyReportService.lastCompletedWeekStart(LocalDate.of(2026, 12, 7)))
                .isEqualTo(LocalDate.of(2026, 11, 30));
        // 수요일, 금요일, 일요일: 이번 주가 끝나기 전이라 같은 지난주
        assertThat(WeeklyReportService.lastCompletedWeekStart(LocalDate.of(2026, 12, 9)))
                .isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(WeeklyReportService.lastCompletedWeekStart(LocalDate.of(2026, 12, 11)))
                .isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(WeeklyReportService.lastCompletedWeekStart(LocalDate.of(2026, 12, 13)))
                .isEqualTo(LocalDate.of(2026, 11, 30));
        // 다음 월요일이 되면 새로 끝난 주로 넘어간다.
        assertThat(WeeklyReportService.lastCompletedWeekStart(LocalDate.of(2026, 12, 14)))
                .isEqualTo(LocalDate.of(2026, 12, 7));
    }

    // ---------- 데이터 준비 ----------

    private User newUser() {
        return userRepository.save(
                User.create("weekly-" + UUID.randomUUID() + "@test.com", "encoded-password")
        );
    }

    // 회원 count명을 만들고, 각자 이번 주(WEEK) 화요일에 러닝 1번(30분, 5km)씩 저장한다.
    // 회원 id가 오름차순이라 리포트도 이 순서대로 처리된다.
    private List<User> usersWithOneWorkoutEach(int count) {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            User user = newUser();
            workoutRepository.save(RunningWorkout.create(
                    user, 30, null, WEEK.plusDays(1).atTime(9, 0), 5.0, "한강", 300));
            users.add(user);
        }
        return users;
    }

    private long countByStatus(WeeklyReportStatus status) {
        return reportRepository.countByWeekStartAndStatus(WEEK, status);
    }

    private WeeklyReport reportOf(Long userId) {
        return reportRepository.findByUserIdAndWeekStart(userId, WEEK).orElseThrow();
    }
}
