-- 톡방 지도 링크 카드: 메시지에 카카오맵 · 네이버지도 링크가 있으면 이름 · 주소 · 사진을 붙인다 (메시지마다 하나)
create table chat_link_previews (
    message_id  bigint primary key references chat_messages (id) on delete cascade,
    url         varchar(1000) not null,
    site        varchar(10)   not null,
    title       varchar(200),
    description varchar(300),
    image_url   varchar(1000),
    created_at  timestamp with time zone not null
);
