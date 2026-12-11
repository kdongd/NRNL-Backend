package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.CoachingAdvice;
import com.kdongd.nrnl.domain.CoachingAssessment;
import com.kdongd.nrnl.domain.CoachingContext;
import com.kdongd.nrnl.domain.CoachingLevel;
import com.kdongd.nrnl.domain.CoachingResult;
import com.kdongd.nrnl.domain.CoachingStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;

class CoachingServiceConcurrencyTest {

    private static final int REQUESTS = 20;
    private static final long USER_ID = 1L;
    private static final long LAST_CONDITION_ID = 10L;

    private CoachingContext context(CoachingLevel level) {
        CoachingAssessment assessment = new CoachingAssessment(
                level, List.of(), LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 12));
        return new CoachingContext(assessment, null, List.of(), List.of(), List.of());
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("같은 운동 기록으로 코칭을 20번 동시에 요청해도 모델 호출은 1번만 일어난다")
    void concurrentRequests_callModelOnce() throws Exception {
        CoachingDataReader dataReader = mock(CoachingDataReader.class);
        CoachingPromptBuilder promptBuilder = mock(CoachingPromptBuilder.class);
        CoachingCacheStore cacheStore = mock(CoachingCacheStore.class);

        CoachingContext context = context(CoachingLevel.REST);
        LlmPrompt prompt = new LlmPrompt("system", "user");
        CoachingAdvice advice = new CoachingAdvice(
                "오늘은 쉬어요", "최근 통증이 이어졌어요", List.of("스트레칭 10분"), "");

        given(dataReader.readContext(USER_ID)).willReturn(context);
        given(promptBuilder.build(context)).willReturn(prompt);
        given(cacheStore.findLastConditionId(USER_ID)).willReturn(Optional.of(LAST_CONDITION_ID));

        // DB 대신 메모리에 저장해서, 저장된 뒤에는 캐시 적중이 되도록 실제 캐시처럼 동작시킨다.
        Map<Long, CoachingAdvice> cache = new ConcurrentHashMap<>();
        given(cacheStore.find(anyLong(), anyLong()))
                .willAnswer(inv -> Optional.ofNullable(cache.get(inv.getArgument(0, Long.class))));
        willAnswer(inv -> {
            cache.put(inv.getArgument(0, Long.class), inv.getArgument(2, CoachingAdvice.class));
            return null;
        }).given(cacheStore).save(anyLong(), anyLong(), any());

        // 느린 모델: 호출 횟수를 세고 300ms 걸린다.
        AtomicInteger modelCalls = new AtomicInteger();
        LlmCoachingClient slowLlm = p -> {
            modelCalls.incrementAndGet();
            sleep(300);
            return advice;
        };

        CoachingService service = new CoachingService(dataReader, promptBuilder, slowLlm, cacheStore);

        ExecutorService pool = Executors.newFixedThreadPool(REQUESTS);
        try {
            CountDownLatch ready = new CountDownLatch(REQUESTS);
            CountDownLatch start = new CountDownLatch(1);

            List<Future<CoachingResult>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();          // 20개가 모두 준비되면 동시에 출발
                    return service.coach(USER_ID);
                }));
            }
            ready.await();
            start.countDown();

            List<CoachingResult> results = new ArrayList<>();
            for (Future<CoachingResult> future : futures) {
                results.add(future.get(10, TimeUnit.SECONDS));
            }

            assertThat(results).hasSize(REQUESTS);
            assertThat(results).allSatisfy(result -> {
                assertThat(result.status()).isEqualTo(CoachingStatus.GENERATED);
                assertThat(result.advice()).isEqualTo(advice);
            });
        } finally {
            pool.shutdownNow();
        }

        assertThat(modelCalls.get())
                .as("모델 호출 횟수 (동시 요청 %d개)", REQUESTS)
                .isEqualTo(1);
    }
}
