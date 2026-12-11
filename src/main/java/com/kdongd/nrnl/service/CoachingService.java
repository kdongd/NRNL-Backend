package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.CoachingAdvice;
import com.kdongd.nrnl.domain.CoachingAssessment;
import com.kdongd.nrnl.domain.CoachingContext;
import com.kdongd.nrnl.domain.CoachingLevel;
import com.kdongd.nrnl.domain.CoachingResult;
import com.kdongd.nrnl.domain.CoachingStatus;
import com.kdongd.nrnl.exception.LlmUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Slf4j
@Service
public class CoachingService {

    private final CoachingDataReader dataReader;
    private final CoachingPromptBuilder promptBuilder;
    private final LlmCoachingClient llmClient;
    private final CoachingCacheStore cacheStore;

    // 같은 회원·같은 마지막 컨디션 id의 코칭 요청이 동시에 들어오면 모델 호출은 한 번만 한다.
    // 서버 인스턴스 안에서만 동작한다. (인스턴스가 여러 대가 되면 별도 방법이 필요)
    private final SingleFlight<FlightKey, CoachingAdvice> singleFlight = new SingleFlight<>();

    private record FlightKey(Long userId, Long lastConditionId) {}

    public CoachingService(
            CoachingDataReader dataReader,
            CoachingPromptBuilder promptBuilder,
            LlmCoachingClient llmClient,
            CoachingCacheStore cacheStore
    ) {
        this.dataReader = dataReader;
        this.promptBuilder = promptBuilder;
        this.llmClient = llmClient;
        this.cacheStore = cacheStore;
    }

    // 룰 기반 운동 상태 판정
    public CoachingAssessment assess(Long userId) {
        return dataReader.assess(userId);
    }

    // AI 코칭 생성 또는 기존 캐시 재사용
    public CoachingResult coach(Long userId) {

        // DB 조회 트랜잭션은 별도 빈에서 종료
        CoachingContext context = dataReader.readContext(userId);
        CoachingAssessment assessment = context.assessment();

        // 운동 기록이 부족하면 LLM을 호출하지 않는다.
        if (assessment.level() == CoachingLevel.INSUFFICIENT_DATA) {
            return new CoachingResult(
                    assessment,
                    null,
                    CoachingStatus.SKIPPED_INSUFFICIENT_DATA
            );
        }

        // 마지막 컨디션 ID 조회
        Long lastConditionId = cacheStore.findLastConditionId(userId)
                .orElse(null);

        // 유효한 캐시가 있다면 AI를 호출하지 않고 반환
        if (lastConditionId != null) {
            Optional<CoachingAdvice> cached =
                    cacheStore.find(userId, lastConditionId);

            if (cached.isPresent()) {
                return new CoachingResult(
                        assessment,
                        cached.get(),
                        CoachingStatus.GENERATED
                );
            }
        }

        // 캐시가 없을 때만 LLM 호출.
        // 같은 키로 동시에 들어온 요청은 한 명만 호출하고, 나머지는 그 결과를 기다려 받는다.
        CoachingAdvice advice;

        try {
            advice = singleFlight.run(
                    new FlightKey(userId, lastConditionId),
                    () -> generateAndCache(userId, lastConditionId, context)
            );
        } catch (LlmUnavailableException e) {

            log.warn(
                    "AI 코칭 생성 실패, 룰 판정만 반환합니다: {}",
                    e.getMessage()
            );

            return new CoachingResult(
                    assessment,
                    null,
                    CoachingStatus.UNAVAILABLE
            );
        }

        return new CoachingResult(
                assessment,
                advice,
                CoachingStatus.GENERATED
        );
    }

    // 추가: 기존 AI 코칭 조회
    // LLM 호출 없이 DB에 저장된 결과만 가져온다.
    public Optional<CoachingResult> getLatestCoaching(Long userId) {

        // 현재 운동 상태 판정
        CoachingAssessment assessment = dataReader.assess(userId);

        // 판정에 필요한 데이터가 부족하면 기존 코칭을 표시하지 않는다.
        if (assessment.level() == CoachingLevel.INSUFFICIENT_DATA) {
            return Optional.empty();
        }

        // 현재 사용자의 마지막 컨디션 ID 조회
        Optional<Long> lastConditionId =
                cacheStore.findLastConditionId(userId);

        if (lastConditionId.isEmpty()) {
            return Optional.empty();
        }

        // 마지막 컨디션 ID가 일치하는 코칭 캐시 조회
        return cacheStore.find(userId, lastConditionId.get())
                .map(advice -> new CoachingResult(
                        assessment,
                        advice,
                        CoachingStatus.GENERATED
                ));
    }

    // single-flight 안에서 실행되는 작업: 모델 호출 + 캐시 저장.
    // 저장이 끝난 뒤에 줄이 풀리므로, 풀린 직후 들어온 요청은 캐시에서 바로 읽는다.
    private CoachingAdvice generateAndCache(
            Long userId,
            Long lastConditionId,
            CoachingContext context
    ) {
        // 기다리는 사이에 다른 요청이 이미 저장했을 수 있으니 한 번 더 확인
        if (lastConditionId != null) {
            Optional<CoachingAdvice> cached =
                    cacheStore.find(userId, lastConditionId);

            if (cached.isPresent()) {
                return cached.get();
            }
        }

        CoachingAdvice advice = llmClient.generate(
                promptBuilder.build(context)
        );

        // 생성한 코칭을 DB에 저장
        if (lastConditionId != null) {
            saveCache(userId, lastConditionId, advice);
        }

        return advice;
    }

    // 캐시 저장 실패가 코칭 응답 실패로 이어지지 않도록 처리
    private void saveCache(
            Long userId,
            Long lastConditionId,
            CoachingAdvice advice
    ) {
        try {
            cacheStore.save(userId, lastConditionId, advice);
        } catch (DataAccessException e) {
            log.warn(
                    "코칭 캐시 저장 실패 (userId={}): {}",
                    userId,
                    e.getClass().getSimpleName()
            );
        }
    }
}
