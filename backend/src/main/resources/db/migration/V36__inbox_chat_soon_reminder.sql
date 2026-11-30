-- 알림함에 톡도 담는다: 톡방마다 한 줄로 묶어 "새 메시지 N개"를 센다 (읽은 뒤 새로 오면 1부터)
alter table notifications add column merged_count integer not null default 1;

-- 모임 10분 전 알림 (1시간 전 알림과 따로, 서버가 둘이어도 한 번만 보낸다)
alter table meetups add column soon_reminded_at timestamp with time zone;
