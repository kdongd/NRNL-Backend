package com.kdongd.nrnl.controller;

import com.kdongd.nrnl.domain.CoachingAdvice;
import com.kdongd.nrnl.domain.RunningWorkout;
import com.kdongd.nrnl.domain.User;
import com.kdongd.nrnl.domain.Workout;
import com.kdongd.nrnl.dto.WorkoutConditionRequest;
import com.kdongd.nrnl.repository.JpaWorkoutRepository;
import com.kdongd.nrnl.repository.UserRepository;
import com.kdongd.nrnl.security.JwtTokenProvider;
import com.kdongd.nrnl.service.LlmCoachingClient;
import com.kdongd.nrnl.service.WorkoutConditionService;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// AI 코칭이 느릴 때, 같은 서버의 운동 저장·조회 API가 영향을 받는지 측정한다.
// 진짜 서버(Tomcat)를 띄우고 HTTP로 호출한다. DB 커넥션 풀 크기는 운영(application.yml)과 같은 5개.
@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.maximum-pool-size=5"
)
class CoachingIsolationIntegrationTest {

    // 동시에 코칭을 요청하는 회원 수 (DB 커넥션 풀 5개의 2배)
    private static final int COACHING_USERS = 10;

    // 가짜 AI 응답 시간. 실제로는 최대 약 21초까지 걸릴 수 있다.
    private static final long LLM_DELAY_MS = 3_000;

    // 기준 측정 횟수 (코칭 없음, 한 번에 하나씩)
    private static final int BASELINE_PROBES = 20;

    // 코칭 진행 중 측정 횟수. 0.1초마다 하나씩 보내므로 2초 동안 보낸다.
    // 모델 응답 시간(3초)보다 짧아서, 모든 요청이 코칭이 진행 중인 동안 들어간다.
    private static final int LOADED_PROBES = 20;
    private static final long PROBE_INTERVAL_MS = 100;

    // 코칭이 진행 중일 때 운동 API p95가 넘으면 안 되는 한계(ms)
    private static final long LIMIT_MS = 500;

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17");

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JpaWorkoutRepository jpaWorkoutRepository;

    @Autowired
    private WorkoutConditionService conditionService;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    // 실제 OpenAI 대신 일부러 느린 가짜 모델
    @MockitoBean
    private LlmCoachingClient llmClient;

    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        given(llmClient.generate(any())).willAnswer(invocation -> {
            Thread.sleep(LLM_DELAY_MS);
            return new CoachingAdvice(
                    "좋은 페이스예요",
                    "컨디션이 안정적이에요",
                    List.of("지금처럼 유지"),
                    ""
            );
        });
    }

    @Test
    @DisplayName("AI 코칭이 느려도 운동 저장·조회 API는 느려지지 않는다")
    void slowCoaching_doesNotSlowWorkoutApis() throws Exception {

        // 코칭을 요청할 회원들: 서로 다른 회원이라 single-flight로 합쳐지지 않는다.
        List<String> coachingTokens = new ArrayList<>();
        for (int i = 0; i < COACHING_USERS; i++) {
            User user = newUser("coaching");
            seedConditions(user);
            coachingTokens.add(tokenOf(user));
        }

        // 운동 API만 쓰는 회원
        String apiToken = tokenOf(newUser("api"));

        // 워밍업 (첫 호출이 느린 영향을 빼기 위해)
        for (int i = 0; i < 3; i++) {
            elapsedMs(getWorkouts(apiToken));
            elapsedMs(postWorkout(apiToken));
        }

        // 1. 기준: 코칭이 없을 때 (한 번에 하나씩)
        List<Long> baseGet = new ArrayList<>();
        List<Long> basePost = new ArrayList<>();
        for (int i = 0; i < BASELINE_PROBES; i++) {
            baseGet.add(elapsedMs(getWorkouts(apiToken)));
            basePost.add(elapsedMs(postWorkout(apiToken)));
        }

        // 2. 부하: 코칭 요청 10개를 동시에 출발
        ExecutorService coachingPool = Executors.newFixedThreadPool(COACHING_USERS);
        List<Future<Long>> coaching = new ArrayList<>();
        for (String token : coachingTokens) {
            coaching.add(coachingPool.submit(() -> elapsedMs(postCoaching(token))));
        }

        // 요청들이 AI를 기다리는 단계에 들어갈 시간을 준다.
        Thread.sleep(500);

        // 3. 코칭이 진행 중인 동안, 응답을 기다리지 않고 0.1초마다 운동 API 요청을 보낸다.
        //    (실제 사용자는 앞 요청이 끝나길 기다려주지 않고 각자 요청하기 때문)
        ExecutorService probePool = Executors.newCachedThreadPool();
        List<Future<Long>> loadedGetFutures = new ArrayList<>();
        List<Future<Long>> loadedPostFutures = new ArrayList<>();
        for (int i = 0; i < LOADED_PROBES; i++) {
            loadedGetFutures.add(probePool.submit(() -> elapsedMs(getWorkouts(apiToken))));
            loadedPostFutures.add(probePool.submit(() -> elapsedMs(postWorkout(apiToken))));
            Thread.sleep(PROBE_INTERVAL_MS);
        }

        List<Long> loadedGet = collect(loadedGetFutures);
        List<Long> loadedPost = collect(loadedPostFutures);
        List<Long> coachingMs = collect(coaching);
        probePool.shutdown();
        coachingPool.shutdown();

        System.out.printf("[측정] GET  /workouts  코칭 없음 p50=%dms p95=%dms | 코칭 %d개 진행 중 p50=%dms p95=%dms max=%dms%n",
                p50(baseGet), p95(baseGet), COACHING_USERS, p50(loadedGet), p95(loadedGet), max(loadedGet));
        System.out.printf("[측정] POST /workouts  코칭 없음 p50=%dms p95=%dms | 코칭 %d개 진행 중 p50=%dms p95=%dms max=%dms%n",
                p50(basePost), p95(basePost), COACHING_USERS, p50(loadedPost), p95(loadedPost), max(loadedPost));
        System.out.printf("[측정] POST /coaching  응답시간 min=%dms max=%dms (가짜 모델 %dms)%n",
                coachingMs.stream().min(Long::compare).orElse(0L), max(coachingMs), LLM_DELAY_MS);

        // 코칭 10개가 모두 실제로 모델까지 갔는지 확인 (엉뚱한 이유로 통과하는 것을 막는다)
        verify(llmClient, times(COACHING_USERS)).generate(any());

        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(p95(loadedGet))
                    .as("코칭 %d개가 진행 중일 때 GET /workouts p95 (코칭 없을 때 %dms)", COACHING_USERS, p95(baseGet))
                    .isLessThan(LIMIT_MS);
            softly.assertThat(p95(loadedPost))
                    .as("코칭 %d개가 진행 중일 때 POST /workouts p95 (코칭 없을 때 %dms)", COACHING_USERS, p95(basePost))
                    .isLessThan(LIMIT_MS);
        });
    }

    // ---------- 데이터 준비 ----------

    private User newUser(String prefix) {
        return userRepository.save(
                User.create(prefix + "-" + UUID.randomUUID() + "@test.com", "encoded-password")
        );
    }

    // 코칭이 모델까지 가려면 서로 다른 3일의 컨디션 기록이 필요하다.
    private void seedConditions(User user) {
        for (int daysAgo : new int[]{3, 2, 1}) {
            Workout workout = jpaWorkoutRepository.save(
                    RunningWorkout.create(
                            user,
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
                    user.getId()
            );
        }
    }

    private String tokenOf(User user) {
        return jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
    }

    // ---------- 요청 만들기 ----------

    private HttpRequest getWorkouts(String token) {
        return request("/workouts", token).GET().build();
    }

    private HttpRequest postWorkout(String token) {
        String body = """
                {"type":"RUNNING","durationMinutes":30,"memo":"측정용",
                 "workoutDateTime":"%s","distanceKm":5.0,"place":"한강","caloriesBurned":300}
                """.formatted(LocalDateTime.now().minusMinutes(5).withNano(0));
        return request("/workouts", token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private HttpRequest postCoaching(String token) {
        return request("/coaching", token)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
    }

    private HttpRequest.Builder request(String path, String token) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + token)
                .timeout(Duration.ofSeconds(120));
    }

    // ---------- 측정 ----------

    // 요청을 보내고 걸린 시간(ms)을 돌려준다. 성공(2xx)이 아니면 테스트를 실패시킨다.
    private long elapsedMs(HttpRequest request) throws Exception {
        long start = System.nanoTime();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        long ms = (System.nanoTime() - start) / 1_000_000;

        assertThat(response.statusCode())
                .as("%s %s 응답: %s", request.method(), request.uri().getPath(), response.body())
                .isBetween(200, 299);
        return ms;
    }

    private static List<Long> collect(List<Future<Long>> futures) throws Exception {
        List<Long> values = new ArrayList<>();
        for (Future<Long> future : futures) {
            values.add(future.get(120, TimeUnit.SECONDS));
        }
        return values;
    }

    private static long p50(List<Long> values) {
        return percentile(values, 0.50);
    }

    private static long p95(List<Long> values) {
        return percentile(values, 0.95);
    }

    private static long max(List<Long> values) {
        return values.stream().max(Long::compare).orElse(0L);
    }

    private static long percentile(List<Long> values, double ratio) {
        List<Long> sorted = values.stream().sorted().toList();
        int index = (int) Math.ceil(sorted.size() * ratio) - 1;
        return sorted.get(Math.max(index, 0));
    }
}
