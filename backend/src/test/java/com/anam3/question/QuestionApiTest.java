package com.anam3.question;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.anam3.push.PushMessage;
import com.anam3.push.PushType;
import com.anam3.support.ApiTestSupport;

/** 참여 전 질문: 묻고 답하기 · 이름은 가린다 · 볼 수 있는 사람만 · 지우기 */
class QuestionApiTest extends ApiTestSupport {

    private String q(long id) {
        return "/api/meetups/" + id + "/questions";
    }

    @Test
    void 참여_전에_묻고_연_사람이_답한다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        String horang = signup("horang", "박호랑", 61);
        registerDevice(host, "host-phone");
        registerDevice(anam, "anam-phone");
        long id = createMeetup(host, 3, null, Duration.ofHours(5), Duration.ofHours(3), null);

        get(q(id), anam).andExpect(jsonPath("$.canAsk").value(true)).andExpect(jsonPath("$.canAnswer").value(false));
        post(q(id), anam, "{\"body\":\"늦게 가도 돼요?\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].asker.name").value("이안암")) // 나에게는 그대로
                .andExpect(jsonPath("$.items[0].mine").value(true));
        assertThat(pushes.to("host-phone")).extracting(PushMessage::type).containsExactly(PushType.QUESTION);

        // 다른 원우에게는 가려서
        get(q(id), horang).andExpect(jsonPath("$.items[0].asker.name").value("이*암"))
                .andExpect(jsonPath("$.items[0].asker.masked").value(true))
                .andExpect(jsonPath("$.items[0].canDelete").value(false));

        long qid = ((Number) read(get(q(id), host), "$.items[0].id")).longValue();
        get(q(id), host).andExpect(jsonPath("$.canAnswer").value(true)).andExpect(jsonPath("$.canAsk").value(false));
        put(q(id) + "/" + qid + "/answer", anam, "{\"answer\":\"제가 답할게요\"}").andExpect(status().isForbidden());
        put(q(id) + "/" + qid + "/answer", host, "{\"answer\":\"8시까지는 괜찮아요\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].answer").value("8시까지는 괜찮아요"));
        assertThat(pushes.to("anam-phone").getLast().body()).isEqualTo("연 사람이 답했어요: 8시까지는 괜찮아요");

        // 연 사람은 묻지 않는다, 빈 질문 · 욕설은 막는다
        post(q(id), host, "{\"body\":\"제가 연 거예요\"}").andExpect(status().isBadRequest());
        post(q(id), horang, "{\"body\":\"  \"}").andExpect(status().isBadRequest());
        post(q(id), horang, "{\"body\":\"병신같이 놀자\"}").andExpect(status().isBadRequest());
    }

    @Test
    void 볼_수_없는_3교시에는_못_묻고_지운_질문은_사라진다() throws Exception {
        String host = signup("godae", "김고대", 61);
        String anam = signup("anam", "이안암", 60);
        String sinchon = signup("sinchon@yonsei.ac.kr", "최신촌", 30);
        long id = createMeetup(host, 3, null, Duration.ofHours(5), Duration.ofHours(3), null);
        post(q(id), sinchon, "{\"body\":\"저도 돼요?\"}").andExpect(status().isForbidden());
        get(q(id), sinchon).andExpect(status().isForbidden());

        post(q(id), anam, "{\"body\":\"주차 돼요?\"}").andExpect(status().isOk());
        long qid = ((Number) read(get(q(id), anam), "$.items[0].id")).longValue();
        // 연 사람도 지울 수 있다
        delete(q(id) + "/" + qid, host).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0)));

        // 한 사람이 답을 기다리는 질문은 3개까지
        for (int i = 0; i < 3; i++) {
            post(q(id), anam, "{\"body\":\"질문 " + i + "\"}").andExpect(status().isOk());
        }
        post(q(id), anam, "{\"body\":\"하나 더\"}").andExpect(status().isBadRequest());

        // 모임이 지나면 묻지 못한다
        clock.advance(Duration.ofHours(6));
        get(q(id), anam).andExpect(jsonPath("$.canAsk").value(false));
        post(q(id), anam, "{\"body\":\"끝났나요?\"}").andExpect(status().isBadRequest());
    }
}
