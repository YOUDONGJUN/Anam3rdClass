-- 사진 올릴 주소를 받아 간 기록. 받은 사람만 그 사진을 보낼 수 있고,
-- 주소만 받고 보내지 않은 사진(하루 지남)은 저장소에서 지운다 — 추억(memories/) 아래에 주인 없는 파일이 쌓이지 않게
create table photo_uploads (
    storage_key varchar(200) primary key,
    member_id   bigint not null references members (id) on delete cascade,
    created_at  timestamp with time zone not null,
    -- 톡·추억으로 보낸 때 (보내기 전에는 null)
    used_at     timestamp with time zone
);
create index idx_photo_uploads_member on photo_uploads (member_id, created_at);
create index idx_photo_uploads_unused on photo_uploads (used_at, created_at);
