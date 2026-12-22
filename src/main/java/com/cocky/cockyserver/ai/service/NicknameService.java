package com.cocky.cockyserver.ai.service;

import com.cocky.cockyserver.ai.client.OpenAiClient;
import com.cocky.cockyserver.ai.config.AiProperties;
import com.cocky.cockyserver.ai.port.NicknameGenerator;
import com.cocky.cockyserver.ai.prompt.PromptTemplates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/**
 * 익명 닉네임 생성. OpenAI 사용. 형식을 어기면 다시 생성하고, 계속 실패하면 내장 예시로 폴백(플로우 유지).
 */
public class NicknameService implements NicknameGenerator {

    private static final Logger log = LoggerFactory.getLogger(NicknameService.class);

    /** "닉네임:", "Nickname :" 같은 머리말. */
    private static final Pattern LABEL_PREFIX =
            Pattern.compile("^\\s*(닉네임|nickname)\\s*[:：]\\s*", Pattern.CASE_INSENSITIVE);
    /** 앞뒤의 따옴표·마침표·공백. */
    private static final Pattern EDGE_NOISE =
            Pattern.compile("^[\\s\"'`“”‘’「」『』.。]+|[\\s\"'`“”‘’「」『』.。]+$");
    /** 한글·영문·숫자·공백만, 2~20자. */
    private static final Pattern VALID = Pattern.compile("^[가-힣a-zA-Z0-9 ]{2,20}$");

    private final OpenAiClient openAi;
    private final AiProperties props;

    public NicknameService(OpenAiClient openAi, AiProperties props) {
        this.openAi = openAi;
        this.props = props;
    }

    @Override
    public String generate() {
        int maxAttempts = props.generation().maxAttempts();
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                String raw = openAi.chatText(props.models().instantFeedback(),
                        PromptTemplates.NICKNAME_SYSTEM,
                        "새 익명 닉네임 하나 생성.");
                String nickname = normalize(raw);
                if (nickname != null) {
                    return nickname;
                }
                log.warn("닉네임 형식 위반, 재생성({}/{})", attempt, maxAttempts);
            } catch (RuntimeException e) {
                log.warn("닉네임 실호출 실패({}/{}): {}", attempt, maxAttempts, e.getMessage());
            }
        }
        log.warn("닉네임 생성이 계속 실패해 내장 예시를 사용합니다.");
        return fallback();
    }

    /**
     * AI 응답을 닉네임으로 다듬는다. 첫 줄만 쓰고, "닉네임:" 머리말과 앞뒤 따옴표·마침표를 떼어낸 뒤
     * 한글·영문·숫자·공백 2~20자인지 확인한다. 어기면 {@code null}.
     */
    static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String s = firstLine(raw.strip());
        s = LABEL_PREFIX.matcher(s).replaceFirst("");
        s = EDGE_NOISE.matcher(s).replaceAll("").strip();
        return VALID.matcher(s).matches() ? s : null;
    }

    private static String firstLine(String s) {
        int nl = s.indexOf('\n');
        return (nl >= 0 ? s.substring(0, nl) : s).strip();
    }

    private String fallback() {
        var examples = PromptTemplates.NICKNAME_EXAMPLES;
        return examples.get(ThreadLocalRandom.current().nextInt(examples.size()));
    }
}
