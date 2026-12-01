-- 2차 가기: 성사된 3교시가 모인 뒤 톡방에서 "2차 갈 사람?" 카드를 연다 (3교시마다 하나).
-- 카드는 톡방 투표(chat_polls)를 그대로 쓰고, 선택지에 장소 위치를 붙인다. "집 갈래요"는 따로 센다.
alter table chat_poll_options add column lat double precision;
alter table chat_poll_options add column lng double precision;

create table after_parties (
    meetup_id         bigint primary key references meetups (id) on delete cascade,
    message_id        bigint not null references chat_polls (message_id) on delete cascade,
    decided_option_id bigint references chat_poll_options (id) on delete set null,
    decided_at        timestamp with time zone
);

create table after_party_passes (
    message_id bigint not null references chat_polls (message_id) on delete cascade,
    member_id  bigint not null references members (id) on delete cascade,
    primary key (message_id, member_id)
);

-- 1차 장소 확정: 연 사람이 톡방(또는 수정)에서 장소를 바꾸면 그 시각. 상세에 "장소 확정"으로 보인다.
-- 톡방에는 "○○님이 장소를 확정했어요: ○○" 안내 줄 (chat_messages.kind = 'PLACE', body = 새 장소)
alter table meetups add column place_confirmed_at timestamp with time zone;
