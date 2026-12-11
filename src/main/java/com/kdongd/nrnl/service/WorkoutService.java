package com.kdongd.nrnl.service;

import com.kdongd.nrnl.domain.BoxingWorkout;
import com.kdongd.nrnl.domain.RunningWorkout;
import com.kdongd.nrnl.domain.User;
import com.kdongd.nrnl.domain.Workout;
import com.kdongd.nrnl.domain.WorkoutDetail;
import com.kdongd.nrnl.domain.WorkoutType;
import com.kdongd.nrnl.dto.WorkoutDetailForm;
import com.kdongd.nrnl.dto.WorkoutForm;
import com.kdongd.nrnl.dto.WorkoutMonthlyStat;
import com.kdongd.nrnl.dto.WorkoutStatByType;
import com.kdongd.nrnl.exception.AuthenticatedUserNotFoundException;
import com.kdongd.nrnl.exception.InvalidSortPropertyException;
import com.kdongd.nrnl.exception.WorkoutNotFoundException;
import com.kdongd.nrnl.exception.WorkoutTypeMismatchException;
import com.kdongd.nrnl.repository.CoachingCacheRepository;
import com.kdongd.nrnl.repository.UserRepository;
import com.kdongd.nrnl.repository.WorkoutQueryRepository;
import com.kdongd.nrnl.repository.WorkoutRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;


@Service
@Transactional(readOnly = true)
public class WorkoutService {

    private static final Set<String> ALLOWED_SORT_PROPERTIES =
            Set.of("workoutDateTime", "durationMinutes", "type", "distanceKm");

    private final WorkoutRepository repository;
    private final WorkoutQueryRepository queryRepository;
    private final UserRepository userRepository;
    private final CoachingCacheRepository coachingCacheRepository;

    public WorkoutService(WorkoutRepository repository, WorkoutQueryRepository queryRepository,
                          UserRepository userRepository, CoachingCacheRepository coachingCacheRepository) {
        this.repository = repository;
        this.queryRepository = queryRepository;
        this.userRepository = userRepository;
        this.coachingCacheRepository = coachingCacheRepository;
    }

    @Transactional
    public Workout save(WorkoutForm form, Long userId) {
        // 코칭 입력(최근 운동 목록)이 바뀌므로 캐시를 지운다.
        // deleteByUserId는 영속성 컨텍스트를 비우므로(clearAutomatically) 반드시 엔티티를 읽기 전에 호출한다.
        coachingCacheRepository.deleteByUserId(userId);

        User owner = resolveOwner(userId);

        Workout workout = switch (form.type()) {
            case RUNNING -> RunningWorkout.create(
                    owner, form.durationMinutes(), form.memo(), form.workoutDateTime(),
                    form.distanceKm(), form.place(), form.caloriesBurned());
            case BOXING -> BoxingWorkout.create(
                    owner, form.durationMinutes(), form.memo(), form.workoutDateTime(),
                    form.rounds(), form.sparringPartner(), form.techniqueType());
        };

        if (form.details() != null) {
            for (WorkoutDetailForm detailForm : form.details()) {
                WorkoutDetail detail = WorkoutDetail.create(workout, detailForm.sequence(), detailForm.label(), detailForm.durationSeconds(), detailForm.note());
                workout.addDetail(detail);
            }
        }

        return repository.save(workout);
    }

    public Workout findById(Long id, Long userId) {
        Workout workout = repository.findById(id).orElseThrow(() -> new WorkoutNotFoundException(id));
        validateOwner(workout, userId);
        return workout;
    }

    @Transactional
    public void delete(Long id, Long userId) {
        // 코칭 입력이 바뀌므로 캐시를 지운다. 엔티티를 읽기 전에 호출해야 한다. (save 참고)
        coachingCacheRepository.deleteByUserId(userId);

        Workout workout = repository.findById(id).orElseThrow(() -> new WorkoutNotFoundException(id));
        validateOwner(workout, userId);
        repository.delete(workout);
    }

    @Transactional
    public Workout update(Long id, WorkoutForm form, Long userId) {
        // 코칭 입력이 바뀌므로 캐시를 지운다.
        // 엔티티를 읽은 뒤에 부르면 영속성 컨텍스트가 비워져 아래 수정 내용이 저장되지 않는다.
        coachingCacheRepository.deleteByUserId(userId);

        Workout workout = repository.findById(id).orElseThrow(() -> new WorkoutNotFoundException(id));
        validateOwner(workout, userId);

        if (workout.getType() != form.type()) {
            throw new WorkoutTypeMismatchException(workout.getType(), form.type());
        }

        if (workout instanceof RunningWorkout running) {
            running.update(form.durationMinutes(), form.memo(), form.workoutDateTime(),
                    form.distanceKm(), form.place(), form.caloriesBurned());
        } else if (workout instanceof BoxingWorkout boxing) {
            boxing.update(form.durationMinutes(), form.memo(), form.workoutDateTime(),
                    form.rounds(), form.sparringPartner(), form.techniqueType());
        }

        workout.clearDetails();
        if (form.details() != null) {
            for (WorkoutDetailForm detailForm : form.details()) {
                WorkoutDetail detail = WorkoutDetail.create(workout, detailForm.sequence(), detailForm.label(), detailForm.durationSeconds(), detailForm.note());
                workout.addDetail(detail);
            }
        }

        return workout;
    }

    public Page<Workout> search(WorkoutType type, LocalDateTime from, LocalDateTime to, Pageable pageable, Long userId) {
        validateSort(pageable.getSort());
        validateUserExists(userId);
        return queryRepository.search(userId, type, from, to, pageable);
    }

    private void validateSort(Sort sort) {
        sort.forEach(order -> {
            if (!ALLOWED_SORT_PROPERTIES.contains(order.getProperty())) {
                throw new InvalidSortPropertyException(order.getProperty(), ALLOWED_SORT_PROPERTIES);
            }
        });
    }

    public List<WorkoutStatByType> statsByType(LocalDateTime from, LocalDateTime to, Long userId) {
        validateUserExists(userId);
        return queryRepository.statsByType(userId, from, to);
    }

    public List<WorkoutMonthlyStat> statsByMonth(LocalDateTime from, LocalDateTime to, Long userId) {
        validateUserExists(userId);
        return queryRepository.statsByMonth(userId, from, to);
    }

    private User resolveOwner(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new AuthenticatedUserNotFoundException(userId));
    }

    private void validateUserExists(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new AuthenticatedUserNotFoundException(userId);
        }
    }

    private void validateOwner(Workout workout, Long userId) {
        if (!workout.getOwner().getId().equals(userId)) {
            throw new WorkoutNotFoundException(workout.getId());
        }
    }
}
