package com.cocky.cockyserver.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cocky.cockyserver.ai.client.OpenAiClient;
import com.cocky.cockyserver.ai.config.AiProperties;
import com.cocky.cockyserver.ai.prompt.PromptTemplates;
import org.junit.jupiter.api.Test;

class NicknameServiceTest {

    private final OpenAiClient openAi = mock(OpenAiClient.class);
    private final AiProperties props = new AiProperties(
            new AiProperties.OpenAi("k", "https://api.openai.com/v1", 1000),
            new AiProperties.Models("m", "m", "m", "m", "m"),
            "local",
            new AiProperties.Exec(5000),
            new AiProperties.Generation(3, 0.8),
            new AiProperties.InstantFeedback(1000, 1));
    private final NicknameService service = new NicknameService(openAi, props);

    private void aiReturns(String first, String... rest) {
        when(openAi.chatText(anyString(), anyString(), anyString())).thenReturn(first, rest);
    }

    @Test
    void 앞뒤_따옴표와_마침표를_제거한다() {
        aiReturns("\"파란 재귀함수\".");
        assertThat(service.generate()).isEqualTo("파란 재귀함수");
    }

    @Test
    void 닉네임_머리말을_제거한다() {
        aiReturns("닉네임: 조용한 힙정렬");
        assertThat(service.generate()).isEqualTo("조용한 힙정렬");
    }

    @Test
    void 여러_줄이면_첫_줄만_쓴다() {
        aiReturns("느긋한 이진탐색\n설명: 느긋함을 뜻함");
        assertThat(service.generate()).isEqualTo("느긋한 이진탐색");
    }

    @Test
    void 형식을_어기면_다시_생성한다() {
        aiReturns("a", "이것은 스무 글자를 훌쩍 넘어가는 아주 긴 설명 문장입니다 정말로", "성실한 스택");
        assertThat(service.generate()).isEqualTo("성실한 스택");
        verify(openAi, times(3)).chatText(anyString(), anyString(), anyString());
    }

    @Test
    void 특수문자가_들어가면_거부한다() {
        assertThat(NicknameService.normalize("파란<b>함수")).isNull();
        assertThat(NicknameService.normalize("")).isNull();
        assertThat(NicknameService.normalize(null)).isNull();
    }

    @Test
    void 계속_실패하면_내장_예시를_쓴다() {
        aiReturns("???");
        assertThat(PromptTemplates.NICKNAME_EXAMPLES).contains(service.generate());
        verify(openAi, times(3)).chatText(anyString(), anyString(), anyString());
    }

    @Test
    void 호출이_예외여도_내장_예시로_폴백한다() {
        when(openAi.chatText(anyString(), anyString(), anyString())).thenThrow(new RuntimeException("boom"));
        assertThat(PromptTemplates.NICKNAME_EXAMPLES).contains(service.generate());
    }
}
