package com.anam3.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.anam3.push.PushMessage;
import com.anam3.push.PushType;
import com.anam3.support.ApiTestSupport;

/** 톡방 @멘션 · 투표 */
class ChatPollMentionApiTest extends ApiTestSupport {

    private String host;
    private String anam;
    private String horang;
    private long meetupId;

    /** 김고대가 연 3교시(최소 3명)에 이안암 · 박호랑이 참여 → 성사 (서로 실명) */
    private void room() throws Exception {
        host = signup("godae", "김고대", 61);
        anam = signup("anam", "이안암", 61);
        horang = signup("horang", "박호랑", 61);
        registerDevice(host, "host-phone");
        registerDevice(anam, "anam-phone");
        registerDevice(horang, "horang-phone");
        meetupId = createMeetup(host, 3, null, Duration.ofHours(5), Duration.ofHours(3), null);
        post("/api/meetups/" + meetupId + "/join", anam, null).andExpect(status().isOk());
        post("/api/meetups/" + meetupId + "/join", horang, null).andExpect(status().isOk());
        pushes.clear();
    }

    private String url() {
        return "/api/meetups/" + meetupId + "/chat";
    }

    private List<PushMessage> chats(String device) {
        return pushes.to(device).stream().filter(p -> p.type() == PushType.CHAT).toList();
    }

    /** 참여자 ref (이름으로) */
    private long refOf(String name) throws Exception {
        List<String> names = read(get("/api/meetups/" + meetupId, host), "$.participants[*].name");
        List<Number> refs = read(get("/api/meetups/" + meetupId, host), "$.participants[*].ref");
        return refs.get(names.indexOf(name)).longValue();
    }

    @Test
    void 부른_원우에게_알리고_조용히_해_둔_톡방이면_알림함에만_담는다() throws Exception {
        room();
        post(url(), host, "{\"body\":\"7시까지 와요\",\"mentions\":[" + refOf("이안암") + "]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.mentions", contains("이안암")));

        assertThat(chats("anam-phone")).extracting(PushMessage::body).containsExactly("김고대님이 나를 불렀어요: 7시까지 와요");
        assertThat(chats("horang-phone")).extracting(PushMessage::body).containsExactly("김고대: 7시까지 와요");

        get(url(), anam).andExpect(jsonPath("$.messages[-1].mentionsMe").value(true));
        get(url(), horang).andExpect(jsonPath("$.messages[-1].mentionsMe").value(false));

        // 톡방 알림을 꺼 두었으면 폰은 울리지 않고 알림함에만 (부르기로 끈 알림을 뚫지 못하게)
        put(url() + "/mute", horang, "{\"muted\":true}").andExpect(status().isNoContent());
        post(url(), host, "{\"body\":\"호랑 어디?\",\"mentions\":[" + refOf("박호랑") + "]}").andExpect(status().isOk());
        assertThat(chats("horang-phone")).extracting(PushMessage::body).containsExactly("김고대: 7시까지 와요");
        assertThat(jdbc.queryForObject("select count(*) from notifications where body = ?", Integer.class,
                "김고대님이 나를 불렀어요: 호랑 어디?")).isEqualTo(1);

        // 톡방에 없는 사람은 부를 수 없다
        post(url(), host, "{\"body\":\"누구?\",\"mentions\":[99999]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MENTION"));
    }

    @Test
    void 투표를_만들고_고르고_마감한다() throws Exception {
        room();
        long id = ((Number) read(post(url() + "/polls", anam,
                "{\"question\":\"2차 어디?\",\"options\":[\"호프\",\"노래방\",\"호프\"],\"multiple\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("📊 투표: 2차 어디?"))
                .andExpect(jsonPath("$.poll.options", hasSize(2))) // 같은 선택지는 하나로
                .andExpect(jsonPath("$.canClosePoll").value(true)), "$.id")).longValue();
        assertThat(chats("host-phone")).extracting(PushMessage::body).containsExactly("이안암: 📊 투표: 2차 어디?");

        List<Number> options = read(get(url(), host), "$.messages[-1].poll.options[*].id");
        long hof = options.get(0).longValue();
        long sing = options.get(1).longValue();
        put(url() + "/" + id + "/vote", host, "{\"optionIds\":[" + hof + "]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.poll.options[0].count").value(1))
                .andExpect(jsonPath("$.poll.options[0].mine").value(true))
                .andExpect(jsonPath("$.poll.voted").value(true))
                .andExpect(jsonPath("$.canClosePoll").value(true)); // 연 사람
        put(url() + "/" + id + "/vote", horang, "{\"optionIds\":[" + hof + "," + sing + "]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("POLL_SINGLE"));
        put(url() + "/" + id + "/vote", horang, "{\"optionIds\":[" + sing + "]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.poll.voters").value(2))
                .andExpect(jsonPath("$.poll.options[0].mine").value(false))
                .andExpect(jsonPath("$.canClosePoll").value(false));
        // 바꾸기 · 취소
        put(url() + "/" + id + "/vote", horang, "{\"optionIds\":[]}").andExpect(jsonPath("$.poll.voters").value(1));

        post(url() + "/" + id + "/close-poll", horang, null).andExpect(status().isForbidden());
        post(url() + "/" + id + "/close-poll", anam, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.poll.closed").value(true));
        put(url() + "/" + id + "/vote", horang, "{\"optionIds\":[" + sing + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("POLL_CLOSED"));

        // 선택지가 모자라면 만들 수 없다, 다른 톡방 선택지는 고를 수 없다
        post(url() + "/polls", anam, "{\"question\":\"?\",\"options\":[\"하나\"]}").andExpect(status().isBadRequest());
        long text = ((Number) read(post(url(), anam, "{\"body\":\"그냥 글\"}"), "$.id")).longValue();
        put(url() + "/" + text + "/vote", anam, "{\"optionIds\":[" + hof + "]}").andExpect(status().isBadRequest());
    }

    @Test
    void 여러_개_고르기() throws Exception {
        room();
        long id = ((Number) read(post(url() + "/polls", host,
                "{\"question\":\"되는 날\",\"options\":[\"월\",\"화\",\"수\"],\"multiple\":true}"), "$.id")).longValue();
        List<Number> options = read(get(url(), anam), "$.messages[-1].poll.options[*].id");
        put(url() + "/" + id + "/vote", anam, "{\"optionIds\":[" + options.get(0) + "," + options.get(2) + "]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.poll.voters").value(1))
                .andExpect(jsonPath("$.poll.options[0].count").value(1))
                .andExpect(jsonPath("$.poll.options[1].count").value(0))
                .andExpect(jsonPath("$.poll.options[2].count").value(1));
    }
}
