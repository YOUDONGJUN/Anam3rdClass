package com.anam3.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;

import org.junit.jupiter.api.Test;

import com.anam3.chat.LinkPreviews.LinkPreview;
import com.anam3.chat.LinkPreviews.Site;

class LinkPreviewsTest {

    @Test
    void 글_속_첫_지도_링크만_찾는다() {
        assertThat(LinkPreviews.findMapUrl("여기요 https://place.map.kakao.com/27531028 !"))
                .isEqualTo("https://place.map.kakao.com/27531028");
        assertThat(LinkPreviews.findMapUrl("설문 https://forms.gle/x 그리고 https://naver.me/abc."))
                .isEqualTo("https://naver.me/abc");
        assertThat(LinkPreviews.findMapUrl("https://evil.example.com/map.kakao.com")).isNull();
        assertThat(LinkPreviews.findMapUrl(null)).isNull();
    }

    @Test
    void 카카오_좌표_링크와_네이버는_밖을_읽지_않고_카드를_만든다() {
        LinkPreview kakao = LinkPreviews.quick(
                "https://map.kakao.com/link/map/%EC%95%88%EC%95%94%EC%97%AD%202%EB%B2%88%20%EC%B6%9C%EA%B5%AC,37.586,127.029");
        assertThat(kakao.site()).isEqualTo(Site.KAKAO);
        assertThat(kakao.title()).isEqualTo("안암역 2번 출구");
        assertThat(kakao.imageUrl()).isNull();

        LinkPreview naver = LinkPreviews.quick("https://naver.me/abc");
        assertThat(naver.site()).isEqualTo(Site.NAVER);
        assertThat(naver.title()).isEqualTo("네이버지도");

        assertThat(LinkPreviews.quick("https://place.map.kakao.com/27531028")).isNull(); // 읽어야 한다
    }

    @Test
    void og_태그로_카드를_만들고_카카오_이미지_서버_사진만_쓴다() {
        String html = """
                <meta property="og:title" content="중앙해장">
                <meta content="서울 강남구 &amp; 1층" property="og:description">
                <meta property="og:image" content="//img1.kakaocdn.net/cthumb/a.jpg">
                """;
        LinkPreview p = LinkPreviews.fromOg("https://place.map.kakao.com/1", html);
        assertThat(p.title()).isEqualTo("중앙해장");
        assertThat(p.description()).isEqualTo("서울 강남구 & 1층");
        assertThat(p.imageUrl()).isEqualTo("https://img1.kakaocdn.net/cthumb/a.jpg");

        LinkPreview other = LinkPreviews.fromOg("https://place.map.kakao.com/1",
                "<meta property=\"og:title\" content=\"x\"><meta property=\"og:image\" content=\"https://evil.com/a.png\">");
        assertThat(other.imageUrl()).isNull();
    }

    @Test
    void 허용하지_않은_주소는_읽지_않는다() {
        LinkPreviews previews = new LinkPreviews(null, null, Clock.systemUTC());
        assertThat(previews.fetch("https://evil.example.com/")).isNull();
        assertThat(previews.fetch("https://127.0.0.1/")).isNull();
    }
}
