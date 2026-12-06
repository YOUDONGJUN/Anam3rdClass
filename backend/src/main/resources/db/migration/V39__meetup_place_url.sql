-- 장소의 지도 링크 (카카오맵 · 네이버지도). 상세의 [지도 보기]가 이 링크를 바로 연다. 없으면 null
alter table meetups add column place_url varchar(300);

-- 장소 칸에 지도 링크를 그대로 써 넣은 3교시: 그 링크를 지도 링크로도 둔다 (가게 이름은 알 수 없어 장소는 그대로)
update meetups set place_url = place
where place like 'https://naver.me/%'
   or place like 'https://map.naver.com/%'
   or place like 'https://m.map.naver.com/%'
   or place like 'https://m.place.naver.com/%'
   or place like 'https://pcmap.place.naver.com/%'
   or place like 'https://kko.to/%'
   or place like 'https://place.map.kakao.com/%'
   or place like 'https://map.kakao.com/%'
   or place like 'https://m.map.kakao.com/%';
