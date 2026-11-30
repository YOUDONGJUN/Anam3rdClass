-- 아이폰 앱 Apple 로그인: 카카오처럼 회원에 Apple 사용자 번호를 붙인다 (처음이면 학교 이메일 인증을 거친다)
-- apple_refresh_token: 탈퇴할 때 Apple 연결을 풀려고(revoke) 둔다. Apple 개발자 키가 있는 서버만 채운다

alter table members add column apple_sub varchar(255);
alter table members add column apple_refresh_token varchar(512);
create unique index uk_members_apple_sub on members (apple_sub);
