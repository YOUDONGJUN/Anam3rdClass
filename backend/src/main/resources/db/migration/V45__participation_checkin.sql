-- 현장 체크인: 모임 자리에서 연 사람 폰의 QR(30초마다 바뀜) · 4자리 숫자로 왔다고 남긴다 (docs/planning/2026-12-15-checkin.md)
-- 체크인을 쓴 3교시는 후기의 "안 온 원우"에 체크인하지 않은 원우를 미리 골라 둔다
alter table participations add column checked_in_at timestamp with time zone;
