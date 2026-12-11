package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.CoachingAdvice;
import com.kdongd.nrnl.domain.RunningWorkout;
import com.kdongd.nrnl.domain.User;
import com.kdongd.nrnl.domain.Workout;
import com.kdongd.nrnl.domain.WorkoutType;
import com.kdongd.nrnl.dto.WorkoutConditionRequest;
import com.kdongd.nrnl.dto.WorkoutForm;
import com.kdongd.nrnl.repository.JpaWorkoutRepository;
import com.kdongd.nrnl.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// 코칭 입력(컨디션, 최근 운동 목록)이 바뀌었는데 옛 코칭이 캐시에서 나가는 문제를 재현한다.
@Testcontainers
@SpringBootTest
@Transactional
class CoachingCacheFreshnessIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private CoachingService coachingService;

    @Autowired
    private WorkoutConditionService conditionService;

    @Autowired
    private WorkoutService workoutService;

    @Autowired
    private JpaWorkoutRepository jpaWorkoutRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager em;

    // 실제 OpenAI API를 호출하지 않고 호출 횟수만 센다.
    @MockitoBean
    private LlmCoachingClient llmClient;

    private User owner;

    @BeforeEach
    void setUp() {
        owner = userRepository.save(
                User.create("freshness-owner@test.com", "encoded-password")
        );

        given(llmClient.generate(any()))
                .willReturn(new CoachingAdvice(
                        "좋은 페이스예요",
                        "컨디션이 안정적이에요",
                        List.of("지금처럼 유지"),
                        ""
                ));
    }

    // daysAgo일 전 09:00 러닝(30분, 5km)과 컨디션을 저장하고, 운동 기록 id를 돌려준다.
    private Long recordCondition(int daysAgo) {
        Workout workout = jpaWorkoutRepository.save(
                RunningWorkout.create(
                        owner,
                        30,
                        null,
                        LocalDate.now().minusDays(daysAgo).atTime(9, 0),
                        5.0,
                        "한강",
                        300
                )
        );

        conditionService.upsert(
                workout.getId(),
                new WorkoutConditionRequest(3, 4, List.of(), null),
                owner.getId()
        );

        return workout.getId();
    }

    private WorkoutForm runningForm(LocalDateTime dateTime, int durationMinutes, double distanceKm) {
        return new WorkoutForm(
                WorkoutType.RUNNING, durationMinutes, null, dateTime, null,
                distanceKm, "한강", 300,
                null, null, null
        );
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    @Test
    @DisplayName("운동 기록을 수정하면 코칭 캐시가 무효화되어 모델을 다시 호출한다")
    void updateWorkout_invalidatesCoachingCache() {

        // 마지막 컨디션은 오늘 것. 수정할 기록(2일 전)은 마지막 컨디션이 아니다.
        recordCondition(6);
        recordCondition(4);
        Long editedId = recordCondition(2);
        recordCondition(0);
        flushAndClear();

        coachingService.coach(owner.getId());
        flushAndClear();

        // 시간 30분 → 90분, 거리 5km → 15km (코칭 입력이 바뀐다. 컨디션은 그대로)
        workoutService.update(
                editedId,
                runningForm(LocalDate.now().minusDays(2).atTime(9, 0), 90, 15.0),
                owner.getId()
        );
        flushAndClear();

        coachingService.coach(owner.getId());

        // 최초 1회 + 수정 후 1회 = 2회여야 한다.
        verify(llmClient, times(2)).generate(any());
    }

    @Test
    @DisplayName("마지막이 아닌 운동 기록을 삭제하면 코칭 캐시가 무효화되어 모델을 다시 호출한다")
    void deleteWorkout_invalidatesCoachingCache() {

        // 삭제 후에도 입력일이 3개 남도록 4개를 만든다.
        Long deletedId = recordCondition(6);
        recordCondition(4);
        recordCondition(2);
        recordCondition(0);
        flushAndClear();

        coachingService.coach(owner.getId());
        flushAndClear();

        // 가장 오래된 기록 삭제 (마지막 컨디션 id는 그대로)
        workoutService.delete(deletedId, owner.getId());
        flushAndClear();

        coachingService.coach(owner.getId());

        verify(llmClient, times(2)).generate(any());
    }

    @Test
    @DisplayName("컨디션 없이 운동 기록만 새로 저장해도 코칭 캐시가 무효화되어 모델을 다시 호출한다")
    void saveWorkout_invalidatesCoachingCache() {

        recordCondition(4);
        recordCondition(2);
        recordCondition(0);
        flushAndClear();

        coachingService.coach(owner.getId());
        flushAndClear();

        // 어제 운동 기록만 저장 (컨디션 없음 → 마지막 컨디션 id 그대로)
        workoutService.save(
                runningForm(LocalDate.now().minusDays(1).atTime(8, 0), 40, 8.0),
                owner.getId()
        );
        flushAndClear();

        coachingService.coach(owner.getId());

        verify(llmClient, times(2)).generate(any());
    }
}
