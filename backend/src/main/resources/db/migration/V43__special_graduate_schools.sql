-- 특수대학원으로 넓힌다 (지금은 고려대 · 연세대 · 성균관대 · 서강대 · 한양대, 다른 학교는 차례로)
-- 1) 학과마다 최신 기수를 따로 둘 수 있게 한다 — 한 학교에 특수대학원이 여럿이라 기수가 대학원마다 다르다 (비우면 학교의 최신 기수)
-- 2) 우리 기수만 3교시는 같은 대학원 같은 기수끼리 — 열 때의 개설자 대학원을 남긴다 (예전 3교시는 개설자의 지금 대학원으로 채운다)
-- 3) 학교마다 특수대학원을 학과 목록에 넣는다. 대학원 하나에 한 줄(학과 이름 = 대학원 이름)이고, 전공은 대학원장이 관리 화면에서 더한다.
--    이미 전공이 있는 학교의 대학원(고려대 SW·AI융합대학원 …)에도 같은 줄을 넣어 그 외 전공 원우가 고를 수 있게 한다.
--    목록은 학교 홈페이지의 특수대학원 안내(2026-12 확인)에서 서울 캠퍼스만 넣었다 (세종 · 원주 · ERICA · 수원 캠퍼스 대학원은 뺐다).
--    새 대학원의 최신 기수 99 는 임시값이다. 대학원장이 관리 화면에서 고친다.
--    관리 화면에서 같은 이름의 학과를 이미 넣었으면 건너뛴다.

-- ---------------- 1. 학과별 최신 기수 ----------------

alter table departments add column latest_cohort integer;

-- ---------------- 2. 우리 기수만 3교시의 대학원 ----------------

alter table meetups add column only_graduate_school varchar(40);

update meetups set only_graduate_school = (
    select coalesce(d.graduate_school, s.graduate_school)
    from members h join schools s on s.id = h.school_id left join departments d on d.id = h.department_id
    where h.id = meetups.host_id)
where only_cohort is not null;

-- ---------------- 3. 특수대학원 ----------------

-- 학교의 대학원(이미 전공이 있다): 그 외 전공 원우가 고르는 줄
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, s.graduate_school, 'SW·AI', null, null, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and s.graduate_school is not null
  and not exists (select 1 from departments d where d.school_id = s.id and d.name = s.graduate_school);
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, s.graduate_school, 'AI융합', null, null, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and s.graduate_school is not null
  and not exists (select 1 from departments d where d.school_id = s.id and d.name = s.graduate_school);
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, s.graduate_school, '정통', null, null, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and s.graduate_school is not null
  and not exists (select 1 from departments d where d.school_id = s.id and d.name = s.graduate_school);
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, s.graduate_school, 'AI·SW', null, null, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SOGANG' and s.graduate_school is not null
  and not exists (select 1 from departments d where d.school_id = s.id and d.name = s.graduate_school);
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, s.graduate_school, 'AI융합', null, null, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and s.graduate_school is not null
  and not exists (select 1 from departments d where d.school_id = s.id and d.name = s.graduate_school);

-- KU
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '개인정보보호대학원', '개인정보', '개인정보보호대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '개인정보보호대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '공학대학원', '공학', '공학대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '공학대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '교육대학원', '교육', '교육대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '교육대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '노동대학원', '노동', '노동대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '노동대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '미디어대학원', '미디어', '미디어대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '미디어대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '법무대학원', '법무', '법무대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '법무대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '보건대학원', '보건', '보건대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '보건대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '생명환경과학대학원', '생명환경', '생명환경과학대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '생명환경과학대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '심리융합과학대학원', '심리', '심리융합과학대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '심리융합과학대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '융합데이터과학대학원', '데이터', '융합데이터과학대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '융합데이터과학대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '임상간호대학원', '임상간호', '임상간호대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '임상간호대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '임상치의학대학원', '임상치의', '임상치의학대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '임상치의학대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '정책대학원', '정책', '정책대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'KU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '정책대학원');

-- YONSEI
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '공학대학원', '공학', '공학대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '공학대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '경제대학원', '경제', '경제대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '경제대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '교육대학원', '교육', '교육대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '교육대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '법무대학원', '법무', '법무대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '법무대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '보건대학원', '보건', '보건대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '보건대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '생활환경대학원', '생활환경', '생활환경대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '생활환경대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '심리과학이노베이션대학원', '심리과학', '심리과학이노베이션대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '심리과학이노베이션대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '언론홍보대학원', '언론홍보', '언론홍보대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '언론홍보대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '행정대학원', '행정', '행정대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'YONSEI' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '행정대학원');

-- SKKU
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '경영대학원', '경영', '경영대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '경영대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '교육대학원', '교육', '교육대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '교육대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '국가전략대학원', '국가전략', '국가전략대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '국가전략대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '미디어문화융합대학원', '미디어', '미디어문화융합대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '미디어문화융합대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '사회복지대학원', '사회복지', '사회복지대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '사회복지대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '언어·AI대학원', '언어·AI', '언어·AI대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '언어·AI대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '유학대학원', '유학', '유학대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '유학대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '임상간호대학원', '임상간호', '임상간호대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '임상간호대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '첨단국방대학원', '국방', '첨단국방대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SKKU' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '첨단국방대학원');

-- SOGANG
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '경제대학원', '경제', '경제대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SOGANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '경제대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '공공정책대학원', '공공정책', '공공정책대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SOGANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '공공정책대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '교육대학원', '교육', '교육대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SOGANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '교육대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '미디어커뮤니케이션대학원', '미디어', '미디어커뮤니케이션대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'SOGANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '미디어커뮤니케이션대학원');

-- HANYANG
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '공공정책대학원', '공공정책', '공공정책대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '공공정책대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '공학대학원', '공학', '공학대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '공학대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '교육대학원', '교육', '교육대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '교육대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '국제관광대학원', '국제관광', '국제관광대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '국제관광대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '보건대학원', '보건', '보건대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '보건대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '부동산융합대학원', '부동산', '부동산융합대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '부동산융합대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '상담심리대학원', '상담심리', '상담심리대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '상담심리대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '언론정보대학원', '언론정보', '언론정보대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '언론정보대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '임상간호대학원', '임상간호', '임상간호대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '임상간호대학원');
insert into departments (school_id, name, short_name, graduate_school, latest_cohort, sort_order, active, created_at)
select s.id, '창업대학원', '창업', '창업대학원', 99, (select coalesce(max(d.sort_order), 0) + 1 from departments d where d.school_id = s.id), true, current_timestamp
from schools s
where s.code = 'HANYANG' and not exists (select 1 from departments d where d.school_id = s.id and d.name = '창업대학원');
