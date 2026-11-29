-- 웹 푸시 (브라우저 · 홈 화면에 추가한 웹). 앱 기기와 같은 표에 platform = 'web' 으로 둔다.
-- token 에는 브라우저가 준 푸시 주소(endpoint)를 넣는다 — 앱 토큰보다 길 수 있어 늘린다
alter table push_devices alter column token set data type varchar(1024);
-- 브라우저 공개 키(p256dh)와 인증 비밀(auth): 알림 내용을 그 브라우저만 풀 수 있게 암호화하는 데 쓴다
alter table push_devices add column p256dh varchar(200);
alter table push_devices add column auth_secret varchar(100);

-- 서버가 스스로 만들어 두는 비밀 값 (웹 푸시 서명 키 등). 화면·API 로는 절대 내보내지 않는다
create table app_secrets (
    name         varchar(50) primary key,
    secret_value varchar(2000) not null,
    created_at   timestamp with time zone not null
);
