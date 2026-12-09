-- 원하는 3교시만 알림 (docs/planning/2026-12-09-meetup-alert-filter.md)
-- 새 3교시 알림(우리 학교 · 연합)을 요일 · 시간대 · 지역으로 거른다. 줄이 없거나 칸이 비어 있으면 모두 받는다
create table meetup_alert_filters (
    member_id  bigint primary key references members (id) on delete cascade,
    -- MONDAY,FRIDAY (모이는 날. 새벽 0~6시는 전날 밤으로 친다)
    days       varchar(80),
    -- DAY(6~17시) · EVENING(17~21시) · NIGHT(21~6시)
    times      varchar(30),
    -- 시·구 (서울 성북구), 줄바꿈으로 나눈다. 지역을 모르는 3교시는 골랐어도 받는다
    regions    varchar(500),
    updated_at timestamp with time zone not null
);
