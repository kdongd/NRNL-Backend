-- 운동 목록·코칭 조회용: 회원별 최신순 인덱스 --
create index idx_workout_user_date on workout (user_id, workout_date_time desc);

-- 코칭 캐시 키(마지막 컨디션 id) 조회용: 컨디션에 소유자 칸 추가 --
alter table workout_condition add column user_id bigint;

-- 기존 컨디션의 소유자를 운동 기록에서 복사 --
update workout_condition c
set user_id = w.user_id
from workout w
where w.id = c.workout_id;

alter table workout_condition alter column user_id set not null;

create index idx_workout_condition_user_id_id on workout_condition (user_id, id desc);
